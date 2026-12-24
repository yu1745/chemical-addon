package com.yu1745.chemicaladdon.reactor;

import java.lang.reflect.Field;

import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;

import com.mojang.blaze3d.audio.Channel;
import com.yu1745.chemicaladdon.ChemicalAddon;

import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

/**
 * Non-streamed static one-shot sound with sub-millisecond onset alignment via OpenAL AL_SEC_OFFSET.
 * Each asset carries LEAD_S seconds of leading silence so playback can be dispatched on a 50 ms tick
 * slightly before the visual event and seeked to strike at the exact targetNano.
 */
final class ScheduledOneShotSound extends AbstractSoundInstance {

	private static final Field SOURCE_FIELD = findSourceField();

	final long targetNano;
	private final String tag;

	ScheduledOneShotSound(SoundEvent event, Vec3 at, float volume, float pitch, long targetNano, String tag) {
		super(event, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
		this.x = at.x;
		this.y = at.y;
		this.z = at.z;
		this.volume = volume;
		this.pitch = pitch;
		this.looping = false;
		this.delay = 0;
		this.attenuation = Attenuation.LINEAR;
		this.targetNano = targetNano;
		this.tag = tag;
	}

	private static Field findSourceField() {
		try {
			return ObfuscationReflectionHelper.findField(Channel.class, "f_83642_");
		} catch (Exception e) {
			ChemicalAddon.LOGGER.warn("Could not access OpenAL source field; falling back to tick timing", e);
			return null;
		}
	}

	void align(Channel channel, boolean log) {
		if (SOURCE_FIELD == null) return;
		int source;
		try {
			source = SOURCE_FIELD.getInt(channel);
		} catch (Exception e) {
			return;
		}
		if (source == 0) return;
		int state = AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE);
		if (state != AL10.AL_PLAYING && state != AL10.AL_INITIAL) return;
		double remaining = (targetNano - System.nanoTime()) / 1e9;
		float offset = MachineSoundMath.seekOffsetSeconds(remaining, pitch);
		AL11.alSourcef(source, AL11.AL_SEC_OFFSET, offset);
		if (log) {
			ChemicalAddon.LOGGER.info("machine sound {}: rem={}ms offset={}ms vol={} pitch={}",
				tag, String.format("%.2f", remaining * 1000.0), String.format("%.2f", offset * 1000.0),
				String.format("%.2f", volume), String.format("%.2f", pitch));
		}
	}
}
