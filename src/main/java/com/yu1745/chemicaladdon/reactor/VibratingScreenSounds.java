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

/** Client-only sounds for the vibrating screen: chassis shake locked to oscillation plus load-scaled grains. */
final class VibratingScreenSounds {

	private static final int MAX_VOICES = 3;

	private record Candidate(VibratingScreenBlockEntity be, Vec3 nearest, double sortDist) {}

	private static final class State {
		final MachineSounds.LoopSlot shake = new MachineSounds.LoopSlot();
		final MachineSounds.LoopSlot grains = new MachineSounds.LoopSlot();
	}

	private static final List<Candidate> CANDIDATES = new ArrayList<>();
	private static final Map<BlockPos, State> ACTIVE = new HashMap<>();

	private VibratingScreenSounds() {}

	static void reset() {
		CANDIDATES.clear();
		ACTIVE.values().forEach(s -> {
			s.shake.fadeOut();
			s.grains.fadeOut();
		});
		ACTIVE.clear();
	}

	static void hear(VibratingScreenBlockEntity be) {
		Minecraft mc = Minecraft.getInstance();
		if (!be.isHead() || be.getLength() < 2 || be.getLevel() != mc.level || mc.isPaused()) return;
		if (be.getSpeed() == 0) return;
		Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
		Vec3 nearest = VibratingScreenRenderer.nearestPoint(be, cam);
		double dist = nearest.distanceTo(cam);
		if (ACTIVE.containsKey(be.getBlockPos())) dist -= MachineSounds.KEEP;
		if (dist < MachineSounds.RANGE) {
			CANDIDATES.add(new Candidate(be, nearest, dist));
		}
	}

	static void tick(SoundManager engine, int ticks) {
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
			s.shake.fadeOut();
			s.grains.fadeOut();
			return true;
		});

		chosen.forEach((pos, c) -> {
			State state = ACTIVE.computeIfAbsent(pos, p -> new State());
			VibratingScreenBlockEntity be = c.be;
			float pace = VibratingScreenRenderer.pace(be);
			float beat = VibratingScreenRenderer.beat(be);

			float shakeVol = MachineSoundMath.screenShakeGain(pace, beat);
			float shakePitch = MachineSoundMath.screenShakePitch(pace);
			state.shake.update(engine, AllSoundEvents.VIBRATING_SCREEN_SHAKE.get(), c.nearest, shakeVol, shakePitch, ticks);

			int totalItems = 0;
			for (var parcel : be.getParcels()) {
				if (!parcel.stack.isEmpty()) totalItems += parcel.stack.getCount();
			}
			float grainVol = MachineSoundMath.screenGrainGain(totalItems, pace, beat);
			if (grainVol > 0f) {
				state.grains.update(engine, AllSoundEvents.VIBRATING_SCREEN_GRAINS.get(), c.nearest, grainVol,
					MachineSoundMath.screenGrainPitch(pace), ticks);
			} else {
				state.grains.fadeOut();
			}
		});
	}
}
