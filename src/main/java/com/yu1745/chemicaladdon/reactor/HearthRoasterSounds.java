package com.yu1745.chemicaladdon.reactor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.yu1745.chemicaladdon.registry.AllSoundEvents;

import net.createmod.catnip.animation.AnimationTickHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Client-only sounds for the multiple hearth roaster: muffled enclosed fire growing above 300 °C,
 * rabble-arm scrape in time with the drawn arms while ore is inside, and rare shaft grate.
 */
final class HearthRoasterSounds {

	private static final int MAX_VOICES = 2;
	private static final long MIN_SCRAPE_GAP_NS = 240_000_000L;
	private static final long MIN_GRATE_GAP_NS = 10_000_000_000L;
	private static final float GRATE_CHANCE = 0.20f;

	private record Candidate(HearthRoasterBlockEntity be, Vec3 nearest, double sortDist) {}

	private static final class State {
		final MachineSounds.LoopSlot fire = new MachineSounds.LoopSlot();
		long lastScrapeNano = Long.MIN_VALUE;
		long lastGrateNano = Long.MIN_VALUE;
		long lastGrateCheckNano = Long.MIN_VALUE;
	}

	private static final List<Candidate> CANDIDATES = new ArrayList<>();
	private static final Map<BlockPos, State> ACTIVE = new HashMap<>();

	private HearthRoasterSounds() {}

	static void reset() {
		CANDIDATES.clear();
		ACTIVE.values().forEach(s -> s.fire.fadeOut());
		ACTIVE.clear();
	}

	static void hear(HearthRoasterBlockEntity be) {
		Minecraft mc = Minecraft.getInstance();
		if (be.getLevel() != mc.level || mc.isPaused()) return;
		boolean turning = be.getSpeed() != 0;
		boolean hot = be.getTemperature() > MachineSoundMath.KILN_FIRE_MIN_C;
		if (!turning && !hot) return;
		Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
		Vec3 nearest = HearthRoasterRenderer.nearestPoint(be, cam);
		double dist = nearest.distanceTo(cam);
		if (ACTIVE.containsKey(be.getBlockPos())) dist -= MachineSounds.KEEP;
		if (dist < MachineSounds.RANGE) {
			CANDIDATES.add(new Candidate(be, nearest, dist));
		}
	}

	static void tick(SoundManager engine, long nowNano, double nowTick, int ticks) {
		CANDIDATES.sort(Comparator.comparingDouble(Candidate::sortDist));
		Map<BlockPos, Candidate> chosen = new HashMap<>();
		int limit = Math.min(MAX_VOICES, CANDIDATES.size());
		for (int i = 0; i < limit; i++) {
			Candidate c = CANDIDATES.get(i);
			chosen.put(c.be.getBlockPos(), c);
		}
		CANDIDATES.clear();

		ACTIVE.entrySet().removeIf(entry -> {
			if (chosen.containsKey(entry.getKey())) return false;
			entry.getValue().fire.fadeOut();
			return true;
		});

		chosen.forEach((pos, c) -> {
			State state = ACTIVE.computeIfAbsent(pos, p -> new State());
			HearthRoasterBlockEntity be = c.be;
			float speed = be.getSpeed();
			float absRpm = Math.abs(speed);
			int temp = be.getTemperature();

			// 1. Muffled enclosed furnace fire (continues even when stopped while hot).
			float fireVol = MachineSoundMath.roasterFireGain(temp);
			if (fireVol > 0f) {
				state.fire.update(engine, AllSoundEvents.HEARTH_ROASTER_FIRE.get(), c.nearest,
					fireVol, MachineSoundMath.roasterFirePitch(temp), ticks);
			} else {
				state.fire.fadeOut();
			}

			if (absRpm <= 0f) return;
			double renderTick = AnimationTickHolder.getRenderTime(be.getLevel());
			float turn = HearthRoasterRenderer.turn(be);
			double omega = MachineSoundMath.roasterOmegaRadPerTick(speed);

			// 2. Slow rabble-arm scrape across hearths that currently hold ore.
			int[] countByHearth = new int[HearthRoasterBlockEntity.HEARTHS];
			for (var lump : be.getLumps()) {
				if (!lump.stack.isEmpty()) {
					int h = Mth.clamp((int) lump.at, 0, HearthRoasterBlockEntity.HEARTHS - 1);
					countByHearth[h]++;
				}
			}
			double bestDtS = Double.POSITIVE_INFINITY;
			long bestNano = 0;
			int bestCount = 0;
			for (int h = 0; h < HearthRoasterBlockEntity.HEARTHS; h++) {
				if (countByHearth[h] == 0) continue;
				// Arms on each hearth are 180° (pi) apart, staggered by h * pi/4 (matches HearthRoasterRenderer).
				double armAngle = turn + h * Mth.HALF_PI / 2.0;
				double ticksToSweep = MachineSoundMath.ticksToNextAngleStep(armAngle, omega, Math.PI);
				if (!Double.isFinite(ticksToSweep)) continue;
				long sweepNano = nowNano + (long) ((renderTick + ticksToSweep - nowTick) * 5e7);
				double dtS = (sweepNano - nowNano) / 1e9;
				if (dtS >= -MachineSounds.LATE_GRACE_S && dtS <= MachineSounds.TRIGGER_WINDOW_S && dtS < bestDtS) {
					bestDtS = dtS;
					bestNano = sweepNano;
					bestCount = countByHearth[h];
				}
			}
			if (Double.isFinite(bestDtS)) {
				if (state.lastScrapeNano != Long.MIN_VALUE && bestNano < state.lastScrapeNano - 500_000_000L) {
					state.lastScrapeNano = Long.MIN_VALUE;
				}
				if (state.lastScrapeNano == Long.MIN_VALUE || bestNano - state.lastScrapeNano >= MIN_SCRAPE_GAP_NS) {
					float jitter = (MachineSounds.RNG.nextFloat() * 2f - 1f) * 0.05f;
					float vol = MachineSoundMath.roasterScrapeGain(absRpm, bestCount);
					float pitch = MachineSoundMath.roasterScrapePitch(absRpm, jitter);
					engine.play(new ScheduledOneShotSound(AllSoundEvents.HEARTH_ROASTER_SCRAPE.get(), c.nearest, vol, pitch, bestNano,
						"roaster_scrape@" + String.format("%.0frpm", absRpm)));
					state.lastScrapeNano = bestNano;
				}
			}

			// 3. Rare dull shaft grate once in a while at a consistent shaft angle.
			double ticksToRev = MachineSoundMath.ticksToNextAngleStep(turn, omega, MachineSoundMath.TWO_PI);
			if (!Double.isFinite(ticksToRev)) return;
			long revNano = nowNano + (long) ((renderTick + ticksToRev - nowTick) * 5e7);
			double revDtS = (revNano - nowNano) / 1e9;
			if (revDtS >= -MachineSounds.LATE_GRACE_S && revDtS <= MachineSounds.TRIGGER_WINDOW_S
				&& (state.lastGrateCheckNano == Long.MIN_VALUE || Math.abs(revNano - state.lastGrateCheckNano) > 1_000_000_000L)) {
				state.lastGrateCheckNano = revNano;
				if ((state.lastGrateNano == Long.MIN_VALUE || revNano - state.lastGrateNano >= MIN_GRATE_GAP_NS)
					&& MachineSounds.RNG.nextFloat() < GRATE_CHANCE) {
					float vol = MachineSoundMath.roasterGrateGain(absRpm);
					float pitch = 0.90f + MachineSounds.RNG.nextFloat() * 0.16f;
					engine.play(new ScheduledOneShotSound(AllSoundEvents.HEARTH_ROASTER_GRATE.get(), c.nearest, vol, pitch, revNano,
						"roaster_grate@" + String.format("%.0frpm", absRpm)));
					state.lastGrateNano = revNano;
				}
			}
		});
	}
}
