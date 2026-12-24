package com.yu1745.chemicaladdon.reactor;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * Non-streamed looping sound that smoothly fades in and out instead of clicking at start, stop,
 * or voice eviction. Stops itself only after its volume fades down to silence.
 */
final class LoopingMachineSound extends AbstractTickableSoundInstance {

	private static final float FADE_IN_STEP = 0.055f;
	private static final float FADE_OUT_STEP = 0.050f;
	private static final float SILENCE = 0.004f;

	private float targetVolume;
	private float targetPitch;
	private boolean fadingOut;

	LoopingMachineSound(SoundEvent event, Vec3 at, float initialTargetVolume, float initialPitch) {
		super(event, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
		this.x = at.x;
		this.y = at.y;
		this.z = at.z;
		this.looping = true;
		this.delay = 0;
		this.attenuation = Attenuation.LINEAR;
		// Start just above zero so SoundEngine accepts the instance, then ramp smoothly up.
		this.volume = 0.01f;
		this.pitch = initialPitch;
		this.targetVolume = initialTargetVolume;
		this.targetPitch = initialPitch;
	}

	void setTarget(Vec3 at, float volume, float pitch) {
		this.x = at.x;
		this.y = at.y;
		this.z = at.z;
		this.targetVolume = volume;
		this.targetPitch = pitch;
		this.fadingOut = false;
	}

	void fadeOut() {
		this.fadingOut = true;
		this.targetVolume = 0f;
	}

	boolean isFadingOut() {
		return fadingOut;
	}

	@Override
	public void tick() {
		float step = targetVolume >= volume ? FADE_IN_STEP : FADE_OUT_STEP;
		volume = MachineSoundMath.fadeStep(volume, targetVolume, step);
		pitch = MachineSoundMath.fadeStep(pitch, targetPitch, 0.04f);
		if (fadingOut && volume <= SILENCE) {
			stop();
		}
	}
}
