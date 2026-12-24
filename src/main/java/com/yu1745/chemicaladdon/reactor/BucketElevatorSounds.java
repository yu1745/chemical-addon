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

/** Client-only sounds for the bucket elevator: sprocket-paced chain loop and tip-out clatter. */
final class BucketElevatorSounds {

	private static final int MAX_VOICES = 3;
	private static final long MIN_DUMP_GAP_NS = 120_000_000L;

	private record Candidate(BucketElevatorBlockEntity be, Vec3 nearest, double sortDist) {}

	private static final class State {
		final MachineSounds.LoopSlot chain = new MachineSounds.LoopSlot();
		long lastDumpNano = Long.MIN_VALUE;
	}

	private static final List<Candidate> CANDIDATES = new ArrayList<>();
	private static final Map<BlockPos, State> ACTIVE = new HashMap<>();

	private BucketElevatorSounds() {}

	static void reset() {
		CANDIDATES.clear();
		ACTIVE.values().forEach(s -> s.chain.fadeOut());
		ACTIVE.clear();
	}

	static void hear(BucketElevatorBlockEntity be) {
		Minecraft mc = Minecraft.getInstance();
		if (!be.isHead() || be.getLength() < 2 || be.getLevel() != mc.level || mc.isPaused()) return;
		if (be.getSpeed() == 0) return;
		Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
		Vec3 nearest = BucketElevatorRenderer.nearestPoint(be, cam);
		double dist = nearest.distanceTo(cam);
		if (ACTIVE.containsKey(be.getBlockPos())) dist -= MachineSounds.KEEP;
		if (dist < MachineSounds.RANGE) {
			CANDIDATES.add(new Candidate(be, nearest, dist));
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
			entry.getValue().chain.fadeOut();
			return true;
		});

		chosen.forEach((pos, c) -> {
			State state = ACTIVE.computeIfAbsent(pos, p -> new State());
			BucketElevatorBlockEntity be = c.be;
			float absRpm = Math.abs(be.getSpeed());
			float phase = BucketElevatorRenderer.chainPhase(be);
			float chainVol = MachineSoundMath.elevatorChainGain(absRpm, phase);
			float chainPitch = MachineSoundMath.elevatorChainPitch(absRpm);
			state.chain.update(engine, AllSoundEvents.BUCKET_ELEVATOR_CHAIN.get(), c.nearest, chainVol, chainPitch, ticks);

			// Soft bucket tip-out clatter only when a loaded bucket is actually clearing the top wheel.
			if (be.isBlocked() || be.getParcels().isEmpty()) return;
			double travel = be.travel();
			if (travel < 1e-6) return;
			double dumpAt = be.getLength() - 0.75; // midway over the top sprocket
			double bestDtS = Double.POSITIVE_INFINITY;
			long bestNano = 0;
			int bestCount = 1;
			for (var parcel : be.getParcels()) {
				if (parcel.stack.isEmpty() || parcel.at > dumpAt + 0.35) continue;
				double dtS = (dumpAt - parcel.at) / travel * 0.05;
				if (dtS >= -MachineSounds.LATE_GRACE_S && dtS <= MachineSounds.TRIGGER_WINDOW_S && dtS < bestDtS) {
					bestDtS = dtS;
					bestNano = nowNano + (long) (dtS * 1e9);
					bestCount = parcel.stack.getCount();
				}
			}
			if (!Double.isFinite(bestDtS)) return;
			if (state.lastDumpNano != Long.MIN_VALUE && bestNano < state.lastDumpNano - 500_000_000L) {
				state.lastDumpNano = Long.MIN_VALUE;
			}
			long minGap = Math.max(MIN_DUMP_GAP_NS, (long) (0.25 / travel * 5e7));
			if (state.lastDumpNano == Long.MIN_VALUE || bestNano - state.lastDumpNano >= minGap) {
				float jitter = (MachineSounds.RNG.nextFloat() * 2f - 1f) * 0.05f;
				float vol = MachineSoundMath.elevatorDumpGain(absRpm, bestCount);
				float pitch = MachineSoundMath.elevatorDumpPitch(absRpm, jitter);
				engine.play(new ScheduledOneShotSound(AllSoundEvents.BUCKET_ELEVATOR_DUMP.get(), be.outlet(), vol, pitch, bestNano,
					"elev_dump@" + String.format("%.0frpm", absRpm)));
				state.lastDumpNano = bestNano;
			}
		});
	}
}
