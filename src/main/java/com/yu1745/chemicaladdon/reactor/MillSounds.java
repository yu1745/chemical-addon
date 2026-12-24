package com.yu1745.chemicaladdon.reactor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.yu1745.chemicaladdon.ChemicalAddon;

import net.createmod.catnip.animation.AnimationTickHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.sound.PlayStreamingSourceEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

/** Client side: gives the nearest turning mills a voice each and keeps the clock they share with the picture. */
public final class MillSounds {

	/** the engine has eight streaming channels, and music and discs need theirs */
	private static final int VOICES = 4;
	private static final double RANGE = 16;
	/** blocks by which a mill must be nearer to take over the voice of another */
	private static final double KEEP = 2;
	/** ticks before a voice that was refused or ran dry is replaced */
	private static final int RETRY = 5;
	private static final boolean LOG = Boolean.getBoolean("chemicaladdon.logMillSounds");

	private record Mill(DrumMillBlockEntity be, Vec3 middle, double distance) {}

	private record Playing(MillVoice voice, int since) {}

	private static final List<Mill> TURNING = new ArrayList<>();
	private static final Map<BlockPos, Playing> PLAYING = new HashMap<>();
	private static int ticks;
	/** animation ticks less nanoTime in ticks, for the last frames; a slow frame shows its time late, none shows it early */
	private static final double[] FRAMES = new double[8];
	private static int framesSeen;
	private static volatile double clock;
	/** false for the first frames after a pause */
	private static volatile boolean steady;

	public static void init() {
		MinecraftForge.EVENT_BUS.addListener((TickEvent.RenderTickEvent event) -> {
			// at its end, when the frame drawn for this time is about to be shown
			if (event.phase != TickEvent.Phase.END) return;
			if (Minecraft.getInstance().isPaused()) framesSeen = 0;
			else keepTime(AnimationTickHolder.getRenderTime() - System.nanoTime() / 5e7);
			steady = framesSeen >= FRAMES.length;
		});
		MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent event) -> {
			if (event.phase == TickEvent.Phase.END && !Minecraft.getInstance().isPaused()) tick();
		});
		MinecraftForge.EVENT_BUS.addListener((PlayStreamingSourceEvent event) -> {
			if (event.getSound() instanceof MillVoice voice) voice.playing(event.getChannel());
		});
	}

	private static void keepTime(double now) {
		if (framesSeen == 0) java.util.Arrays.fill(FRAMES, now);
		FRAMES[framesSeen++ % FRAMES.length] = now;
		double best = java.util.Arrays.stream(FRAMES).max().getAsDouble();
		// more than half a tick off: the game has dropped ticks
		clock = framesSeen <= FRAMES.length || Math.abs(best - clock) > .5 ? best : clock + (best - clock) * .03;
	}

	static boolean steady() {
		return steady;
	}

	/** What the picture's clock (AnimationTickHolder.getRenderTime) shows at a System.nanoTime. */
	static double ticksAt(long nano) {
		return nano / 5e7 + clock;
	}

	/** Called every tick by each mill in a loaded chunk. */
	static void hear(DrumMillBlockEntity be) {
		Minecraft mc = Minecraft.getInstance();
		if (be.getSpeed() == 0 || be.getLevel() != mc.level) return;
		Vec3 middle = Vec3.atCenterOf(be.getBlockPos()).add(Vec3.atLowerCornerOf(be.front().getNormal()).scale(be.mill().isFine() ? .5 : 1));
		double distance = middle.distanceTo(mc.gameRenderer.getMainCamera().getPosition());
		if (PLAYING.containsKey(be.getBlockPos())) distance -= KEEP;
		if (distance < RANGE) TURNING.add(new Mill(be, middle, distance));
	}

	private static void tick() {
		var engine = Minecraft.getInstance().getSoundManager();
		ticks++;
		TURNING.sort(Comparator.comparingDouble(Mill::distance));
		Map<BlockPos, Mill> chosen = new HashMap<>();
		for (Mill mill : TURNING.subList(0, Math.min(VOICES, TURNING.size()))) chosen.put(mill.be.getBlockPos(), mill);
		TURNING.clear();
		PLAYING.entrySet().removeIf(entry -> {
			Mill mill = chosen.get(entry.getKey());
			Playing playing = entry.getValue();
			boolean ended = !engine.isActive(playing.voice);
			if (mill != null && Math.abs(mill.be.getSpeed()) == playing.voice.speed && (!ended || ticks - playing.since < RETRY)) return false;
			engine.stop(playing.voice);
			return true;
		});
		chosen.forEach((pos, mill) -> PLAYING.computeIfAbsent(pos, p -> {
			MillVoice voice = new MillVoice(mill.be.mill().isFine(), Math.abs(mill.be.getSpeed()), mill.middle);
			engine.play(voice);
			return new Playing(voice, ticks);
		}));
		if (LOG && ticks % 20 == 0) {
			long now = System.nanoTime();
			StringBuilder line = new StringBuilder();
			PLAYING.forEach((pos, playing) -> line.append(String.format(" [%s %s rpm, %d impacts, %.1f ms ahead, card %.1f ms behind]", pos.toShortString(),
				playing.voice.speed, playing.voice.struck(), playing.voice.off() * 1000, playing.voice.latency() * 1000)));
			ChemicalAddon.LOGGER.info("mill sounds: nanoTime {} shows tick {}; {} voices, engine {}{}", now, ticksAt(now),
				PLAYING.size(), engine.getDebugString(), line);
		}
	}
}
