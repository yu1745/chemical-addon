package com.yu1745.chemicaladdon.reactor;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

import javax.sound.sampled.AudioFormat;

import org.lwjgl.BufferUtils;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.SOFTSourceLatency;

import com.mojang.blaze3d.audio.Channel;
import com.mojang.blaze3d.audio.OggAudioStream;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.registry.AllSoundEvents;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

/**
 * One mill turning at one speed, as a single stream mixed while it plays. The sound engine takes the
 * stream a few buffers ahead, so each buffer is mixed for the moment it will be heard: the picture's
 * clock run on by what the sound card still has to play. Everything from getStream on runs on the
 * sound engine's thread.
 */
final class MillVoice extends AbstractSoundInstance implements AudioStream {

	private static final AudioFormat FORMAT = new AudioFormat(MillMixer.RATE, 16, 1, true, false);
	/** samples in a buffer; the engine keeps four, enough to ride out a hitch of three tenths of a second */
	private static final int BUFFER = MillMixer.RATE / 10;
	/** seconds off the picture from which to jump instead of catching up */
	private static final double JUMP = .04;
	private static final Map<ResourceLocation, float[]> GRAINS = new ConcurrentHashMap<>();
	/** seconds from mixing the first buffer to hearing it, as last measured */
	private static volatile double startDelay = .05;

	final float speed;
	private final boolean fine;
	private final MillCharge charge;
	private MillMixer mixer;
	private final float[] mix = new float[BUFFER];
	private int buffers;
	private long began;
	/** OpenAL source once it plays, else 0 */
	private int source;
	private volatile double off, latency;

	MillVoice(boolean fine, float speed, Vec3 at) {
		super((fine ? AllSoundEvents.BALL_MILL : AllSoundEvents.ROD_MILL).get(), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
		this.fine = fine;
		this.speed = speed;
		charge = MillCharge.at(fine, speed);
		x = at.x;
		y = at.y;
		z = at.z;
	}

	/** Seconds the sound was ahead of the picture when last measured, and impacts struck, for the log. */
	double off() {
		return off;
	}

	/** Seconds the sound card says it is behind what it has been given. */
	double latency() {
		return latency;
	}

	int struck() {
		return mixer == null ? 0 : mixer.struck();
	}

	@Override
	public CompletableFuture<AudioStream> getStream(SoundBufferLibrary buffers, Sound sound, boolean looping) {
		return CompletableFuture.supplyAsync(() -> {
			float[] grains = GRAINS.computeIfAbsent(sound.getPath(), MillVoice::decode);
			mixer = new MillMixer(charge.hits(), grains, fine, charge.framesPerSecond(speed), charge.pace(speed));
			return this;
		}, net.minecraft.Util.backgroundExecutor());
	}

	private static float[] decode(ResourceLocation file) {
		try (var in = new OggAudioStream(Minecraft.getInstance().getResourceManager().open(file))) {
			var samples = in.readAll().asShortBuffer();
			float[] out = new float[samples.remaining()];
			for (int i = 0; i < out.length; i++) out[i] = samples.get(i) / 32768f;
			return out;
		} catch (IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	/** The engine began to play it on this channel. */
	void playing(Channel channel) {
		Integer id = ObfuscationReflectionHelper.getPrivateValue(Channel.class, channel, "f_83642_");
		source = id == null ? 0 : id;
	}

	@Override
	public AudioFormat getFormat() {
		return FORMAT;
	}

	@Override
	public ByteBuffer read(int size) {
		long now = System.nanoTime();
		if (buffers == 0) began = now;
		boolean measured = source != 0 && AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE) == AL10.AL_PLAYING;
		double ahead = measured ? queued() : startDelay + buffers * (double) BUFFER / MillMixer.RATE - (now - began) / 1e9;
		double at = charge.at(MillSounds.ticksAt(now) + ahead * 20, speed), perSecond = charge.framesPerSecond(speed);
		int frames = charge.hits().frames();
		double late = (Mth.positiveModulo(at - mixer.at() + frames / 2., frames) - frames / 2.) / perSecond, stretch = 0;
		if (buffers == 0 || MillSounds.steady() && Math.abs(late) > JUMP) mixer.jump(at);
		else if (MillSounds.steady()) stretch = Mth.clamp(late * .4, -.03, .03);
		if (measured) {
			if (off == 0) startDelay = Mth.clamp((now - began) / 1e9 + ahead - buffers * (double) BUFFER / MillMixer.RATE, 0, .4);
			off = -late;
		}
		mixer.mix(mix, stretch);
		buffers++;
		ByteBuffer out = BufferUtils.createByteBuffer(BUFFER * 2).order(ByteOrder.nativeOrder());
		for (float sample : mix) out.putShort((short) (sample * 32767));
		return out.flip();
	}

	/** Seconds until a buffer added now would be heard. */
	private double queued() {
		double left = AL10.alGetSourcei(source, AL10.AL_BUFFERS_QUEUED) * (double) BUFFER / MillMixer.RATE;
		if (!AL.getCapabilities().AL_SOFT_source_latency) return left - AL10.alGetSourcef(source, AL11.AL_SEC_OFFSET);
		double[] offsetAndLatency = new double[2];
		SOFTSourceLatency.alGetSourcedvSOFT(source, SOFTSourceLatency.AL_SEC_OFFSET_LATENCY_SOFT, offsetAndLatency);
		latency = offsetAndLatency[1];
		return left - offsetAndLatency[0] + latency;
	}

	@Override
	public void close() {
		source = 0;
	}
}
