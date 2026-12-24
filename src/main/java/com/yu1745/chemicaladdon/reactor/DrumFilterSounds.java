package com.yu1745.chemicaladdon.reactor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.yu1745.chemicaladdon.registry.AllSoundEvents;

import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * Client-only sounds for the rotary drum filter: slow gear/drum rumble, quiet vacuum & liquid
 * trickle only while RUNNING, and dry cake scrape as coated strips hit the doctor blade.
 */
final class DrumFilterSounds {

	private static final int MAX_VOICES = 3;
	private static final long MIN_SCRAPE_GAP_NS = 160_000_000L;

	private record Candidate(DrumFilterBlockEntity be, Vec3 drum, double sortDist) {}

	private static final class State {
		final MachineSounds.LoopSlot rumble = new MachineSounds.LoopSlot();
		final MachineSounds.LoopSlot flow = new MachineSounds.LoopSlot();
		long lastScrapeNano = Long.MIN_VALUE;
	}

	private static final List<Candidate> CANDIDATES = new ArrayList<>();
	private static final Map<BlockPos, State> ACTIVE = new HashMap<>();

	private DrumFilterSounds() {}

	static void reset() {
		CANDIDATES.clear();
		ACTIVE.values().forEach(s -> {
			s.rumble.fadeOut();
			s.flow.fadeOut();
		});
		ACTIVE.clear();
	}

	static void hear(DrumFilterBlockEntity be) {
		Minecraft mc = Minecraft.getInstance();
		if (be.getLevel() != mc.level || mc.isPaused() || be.getSpeed() == 0) return;
		Vec3 drum = DrumFilterRenderer.drumPoint(be);
		double dist = drum.distanceTo(mc.gameRenderer.getMainCamera().getPosition());
		if (ACTIVE.containsKey(be.getBlockPos())) dist -= MachineSounds.KEEP;
		if (dist < MachineSounds.RANGE) {
			CANDIDATES.add(new Candidate(be, drum, dist));
		}
	}

	static void tick(SoundManager engine, long nowNano, int ticks) {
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
			State s = entry.getValue();
			s.rumble.fadeOut();
			s.flow.fadeOut();
			return true;
		});

		chosen.forEach((pos, c) -> {
			State state = ACTIVE.computeIfAbsent(pos, p -> new State());
			DrumFilterBlockEntity be = c.be;
			float absRpm = Math.abs(be.getSpeed());
			float turnDeg = DrumFilterRenderer.turnDeg(be, 1f);

			float rumbleVol = MachineSoundMath.filterRumbleGain(absRpm, turnDeg);
			float rumblePitch = MachineSoundMath.filterRumblePitch(absRpm);
			state.rumble.update(engine, AllSoundEvents.DRUM_FILTER_RUMBLE.get(), c.drum, rumbleVol, rumblePitch, ticks);

			boolean running = be.getStatus() == DrumFilterBlockEntity.Status.RUNNING;
			if (running) {
				state.flow.update(engine, AllSoundEvents.DRUM_FILTER_FLOW.get(), c.drum,
					MachineSoundMath.filterFlowGain(absRpm), MachineSoundMath.filterFlowPitch(absRpm), ticks);
			} else {
				state.flow.fadeOut();
			}

			// Dry cake scrape as each coated strip meets the doctor blade (BLADE - 5 deg).
			float stepDeg = absRpm * 0.3f / DrumFilterBlockEntity.GEARING;
			if (stepDeg <= 1e-4f) return;
			float targetDeg = DrumFilterBlockEntity.BLADE - 5f;
			double bestDtS = Double.POSITIVE_INFINITY;
			long bestNano = 0;
			float bestCake = 0f;
			for (int i = 0; i < DrumFilterBlockEntity.SEGMENTS; i++) {
				float cake = be.cake[i];
				if (cake < 0.08f) continue;
				float curDeg = DrumFilterBlockEntity.place(i, be.turn);
				double distDeg = MachineSoundMath.posMod(targetDeg - curDeg, 360.0);
				double dtS = distDeg / stepDeg * 0.05;
				if (dtS >= -MachineSounds.LATE_GRACE_S && dtS <= MachineSounds.TRIGGER_WINDOW_S && dtS < bestDtS) {
					bestDtS = dtS;
					bestNano = nowNano + (long) (dtS * 1e9);
					bestCake = cake;
				}
			}
			if (!Double.isFinite(bestDtS)) return;
			if (state.lastScrapeNano != Long.MIN_VALUE && bestNano < state.lastScrapeNano - 500_000_000L) {
				state.lastScrapeNano = Long.MIN_VALUE;
			}
			if (state.lastScrapeNano == Long.MIN_VALUE || bestNano - state.lastScrapeNano >= MIN_SCRAPE_GAP_NS) {
				float jitter = (MachineSounds.RNG.nextFloat() * 2f - 1f) * 0.05f;
				float vol = MachineSoundMath.filterScrapeGain(absRpm, bestCake);
				float pitch = MachineSoundMath.filterScrapePitch(absRpm, jitter);
				engine.play(new ScheduledOneShotSound(AllSoundEvents.DRUM_FILTER_SCRAPE.get(),
					DrumFilterRenderer.bladePoint(be), vol, pitch, bestNano,
					"filter_scrape@" + String.format("%.0frpm", absRpm)));
				state.lastScrapeNano = bestNano;
			}
		});
	}
}
