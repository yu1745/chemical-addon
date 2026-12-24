package com.yu1745.chemicaladdon.reactor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.registry.AllSoundEvents;

import net.createmod.catnip.animation.AnimationTickHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.sound.PlaySoundSourceEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

/**
 * Client-only sound hub for non-mill machines (jaw crusher, rotary kiln, bucket elevator,
 * vibrating screen, rotary drum filter, and multiple hearth roaster).
 *
 * Uses only non-streamed static OpenAL sounds (0 of the 8 streaming channels, leaving all 4 mill
 * voices and music untouched). Limits active machines to the nearest few within 16 blocks, fades
 * continuous loops in and out instead of clicking, and aligns discrete onsets directly to the
 * renderers' own angle/phase functions via OpenAL AL_SEC_OFFSET.
 */
public final class MachineSounds {

	static final double RANGE = 16.0;
	/** Blocks a rival must be closer before stealing an active voice (prevents ping-pong). */
	static final double KEEP = 2.0;
	private static final int MAX_CRUSHERS = 4;
	private static final int MAX_KILNS = 3;
	static final int RETRY_TICKS = 5;
	/** Trigger window ahead of targetNano; wider than a 50 ms tick, narrower than LEAD_S / maxPitch. */
	static final double TRIGGER_WINDOW_S = 0.085;
	static final double LATE_GRACE_S = 0.020;
	/** Minimum gap between rotary kiln stone-tumble one-shots per kiln (80 ms -> max ~12.5/s). */
	private static final long MIN_TUMBLE_GAP_NS = 80_000_000L;
	private static final double TILT_CLUSTER_S = 0.030;
	static final boolean LOG = Boolean.getBoolean("chemicaladdon.logMachineSounds");

	/** Manages one smoothly fading LoopingMachineSound slot (reused by per-machine sound modules). */
	static final class LoopSlot {
		private LoopingMachineSound sound;
		private int since;

		void update(net.minecraft.client.sounds.SoundManager engine, net.minecraft.sounds.SoundEvent event,
			Vec3 at, float volume, float pitch, int ticks) {
			if (sound == null || sound.isFadingOut() || (!engine.isActive(sound) && ticks - since >= RETRY_TICKS)) {
				sound = new LoopingMachineSound(event, at, volume, pitch);
				since = ticks;
				engine.play(sound);
			} else {
				sound.setTarget(at, volume, pitch);
			}
		}

		void fadeOut() {
			if (sound != null && !sound.isFadingOut()) {
				sound.fadeOut();
			}
		}
	}

	private record CrusherCandidate(JawCrusherBlockEntity be, Vec3 at, double sortDist) {}
	private record KilnCandidate(RotaryKilnBlockEntity be, Vec3 nearest, double sortDist) {}

	private static final class CrusherState {
		LoopingMachineSound hum;
		int humSince;
		long lastCloseNano = Long.MIN_VALUE;
		float lastSpeed;
	}

	private static final class KilnState {
		LoopingMachineSound rumble;
		int rumbleSince;
		LoopingMachineSound fire;
		int fireSince;
		long lastTumbleNano = Long.MIN_VALUE;
	}

	private static final List<CrusherCandidate> CRUSHER_CANDIDATES = new ArrayList<>();
	private static final List<KilnCandidate> KILN_CANDIDATES = new ArrayList<>();
	private static final Map<BlockPos, CrusherState> CRUSHERS = new HashMap<>();
	private static final Map<BlockPos, KilnState> KILNS = new HashMap<>();
	static final Random RNG = new Random();

	private static Level lastLevel;
	private static int ticks;

	private MachineSounds() {}

	public static void init() {
		MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent event) -> {
			if (event.phase != TickEvent.Phase.END) return;
			Minecraft mc = Minecraft.getInstance();
			if (mc.level != lastLevel) {
				reset();
				lastLevel = mc.level;
			}
			if (mc.level != null && !mc.isPaused()) {
				tick(mc);
			}
		});
		MinecraftForge.EVENT_BUS.addListener((PlaySoundSourceEvent event) -> {
			if (event.getSound() instanceof ScheduledOneShotSound shot) {
				shot.align(event.getChannel(), LOG);
			}
		});
		MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> reset());
	}

	private static void reset() {
		CRUSHER_CANDIDATES.clear();
		KILN_CANDIDATES.clear();
		for (CrusherState state : CRUSHERS.values()) {
			if (state.hum != null) state.hum.fadeOut();
		}
		CRUSHERS.clear();
		for (KilnState state : KILNS.values()) {
			if (state.rumble != null) state.rumble.fadeOut();
			if (state.fire != null) state.fire.fadeOut();
		}
		KILNS.clear();
		BucketElevatorSounds.reset();
		VibratingScreenSounds.reset();
		DrumFilterSounds.reset();
		HearthRoasterSounds.reset();
	}

	/** Called every client tick by each loaded jaw crusher. */
	static void hearCrusher(JawCrusherBlockEntity be) {
		Minecraft mc = Minecraft.getInstance();
		if (be.getLevel() != mc.level || mc.isPaused()) return;
		if (be.getSpeed() == 0) return;
		Vec3 at = Vec3.atCenterOf(be.getBlockPos())
			.add(Vec3.atLowerCornerOf(be.front().getNormal()).scale(0.5))
			.add(0, -0.2, 0);
		double dist = at.distanceTo(mc.gameRenderer.getMainCamera().getPosition());
		if (CRUSHERS.containsKey(be.getBlockPos())) dist -= KEEP;
		if (dist < RANGE) {
			CRUSHER_CANDIDATES.add(new CrusherCandidate(be, at, dist));
		}
	}

	/** Called every client tick by each loaded rotary kiln head section. */
	static void hearKiln(RotaryKilnBlockEntity be) {
		Minecraft mc = Minecraft.getInstance();
		if (!be.isHead() || be.getLevel() != mc.level || mc.isPaused()) return;
		boolean turning = be.getSpeed() != 0;
		boolean hot = be.getTemperature() > MachineSoundMath.KILN_FIRE_MIN_C;
		if (!turning && !hot) return;
		Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
		Vec3 nearest = RotaryKilnRenderer.nearestPoint(be, cam);
		double dist = nearest.distanceTo(cam);
		if (KILNS.containsKey(be.getBlockPos())) dist -= KEEP;
		if (dist < RANGE) {
			KILN_CANDIDATES.add(new KilnCandidate(be, nearest, dist));
		}
	}

	static void hearElevator(BucketElevatorBlockEntity be) {
		BucketElevatorSounds.hear(be);
	}

	static void hearScreen(VibratingScreenBlockEntity be) {
		VibratingScreenSounds.hear(be);
	}

	static void hearFilter(DrumFilterBlockEntity be) {
		DrumFilterSounds.hear(be);
	}

	static void hearRoaster(HearthRoasterBlockEntity be) {
		HearthRoasterSounds.hear(be);
	}

	private static void tick(Minecraft mc) {
		ticks++;
		var engine = mc.getSoundManager();
		long nowNano = System.nanoTime();
		double nowTick = MillSounds.ticksAt(nowNano);
		tickCrushers(engine, nowNano, nowTick);
		tickKilns(engine, nowNano, nowTick);
		BucketElevatorSounds.tick(engine, nowNano, ticks);
		VibratingScreenSounds.tick(engine, ticks);
		DrumFilterSounds.tick(engine, nowNano, ticks);
		HearthRoasterSounds.tick(engine, nowNano, nowTick, ticks);
	}

	private static void tickCrushers(net.minecraft.client.sounds.SoundManager engine, long nowNano, double nowTick) {
		CRUSHER_CANDIDATES.sort(Comparator.comparingDouble(CrusherCandidate::sortDist));
		Map<BlockPos, CrusherCandidate> chosen = new HashMap<>();
		int limit = Math.min(MAX_CRUSHERS, CRUSHER_CANDIDATES.size());
		for (int i = 0; i < limit; i++) {
			CrusherCandidate c = CRUSHER_CANDIDATES.get(i);
			chosen.put(c.be.getBlockPos(), c);
		}
		CRUSHER_CANDIDATES.clear();

		CRUSHERS.entrySet().removeIf(entry -> {
			if (chosen.containsKey(entry.getKey())) return false;
			CrusherState state = entry.getValue();
			if (state.hum != null) state.hum.fadeOut();
			return true;
		});

		chosen.forEach((pos, c) -> {
			CrusherState state = CRUSHERS.computeIfAbsent(pos, p -> new CrusherState());
			JawCrusherBlockEntity be = c.be;
			float speed = be.getSpeed();
			float absRpm = Math.abs(speed);
			if (Math.abs(speed - state.lastSpeed) > 0.5f) {
				state.lastCloseNano = Long.MIN_VALUE;
				state.lastSpeed = speed;
			}

			// Continuous quiet flywheel hum (fades in smoothly, tracks speed live).
			float humVol = MachineSoundMath.jawHumGain(absRpm);
			float humPitch = MachineSoundMath.jawHumPitch(absRpm);
			if (state.hum == null || state.hum.isFadingOut() || (!engine.isActive(state.hum) && ticks - state.humSince >= RETRY_TICKS)) {
				state.hum = new LoopingMachineSound(AllSoundEvents.JAW_CRUSHER_HUM.get(), c.at, humVol, humPitch);
				state.humSince = ticks;
				engine.play(state.hum);
			} else {
				state.hum.setTarget(c.at, humVol, humPitch);
			}

			// Schedule the next jaw closing from the exact same angle function as JawCrusherRenderer.
			double renderTick = AnimationTickHolder.getRenderTime(be.getLevel());
			float turn0 = JawCrusherRenderer.turn(be);
			double omega = MachineSoundMath.jawOmegaRadPerTick(speed, be.front().getClockWise().getAxisDirection().getStep());
			double ticksToClose = MachineSoundMath.ticksToNextJawClose(turn0, omega);
			if (!Double.isFinite(ticksToClose)) return;
			double periodNano = (MachineSoundMath.TWO_PI / Math.abs(omega)) * 5e7;
			long closeNano = nowNano + (long) ((renderTick + ticksToClose - nowTick) * 5e7);
			double dtS = (closeNano - nowNano) / 1e9;
			if (dtS >= -LATE_GRACE_S && dtS <= TRIGGER_WINDOW_S
				&& (state.lastCloseNano == Long.MIN_VALUE || Math.abs(closeNano - state.lastCloseNano) > periodNano * 0.4)) {
				boolean loaded = !be.getCharge().isEmpty() && be.getStatus() == DrumMillBlockEntity.Status.RUNNING;
				float jitter = (RNG.nextFloat() * 2f - 1f) * 0.04f;
				float gainJitter = 1f + (RNG.nextFloat() * 2f - 1f) * 0.06f;
				float vol = (loaded ? MachineSoundMath.jawCrunchGain(absRpm) : MachineSoundMath.jawThumpGain(absRpm)) * gainJitter;
				float pitch = MachineSoundMath.jawCrunchPitch(absRpm, jitter);
				var event = (loaded ? AllSoundEvents.JAW_CRUSHER_CRUNCH : AllSoundEvents.JAW_CRUSHER_THUMP).get();
				String tag = (loaded ? "crunch" : "thump") + "@" + String.format("%.0frpm", absRpm);
				engine.play(new ScheduledOneShotSound(event, c.at, vol, pitch, closeNano, tag));
				state.lastCloseNano = closeNano;
				if (LOG) {
					ChemicalAddon.LOGGER.info("jaw {} scheduled: turn0={} bite0={} dt={}ms rpm={}",
						tag, String.format("%.3f", turn0), String.format("%.3f", JawCrusherRenderer.bite(turn0)),
						String.format("%.2f", dtS * 1000.0), absRpm);
				}
			}
		});
	}

	private static void tickKilns(net.minecraft.client.sounds.SoundManager engine, long nowNano, double nowTick) {
		KILN_CANDIDATES.sort(Comparator.comparingDouble(KilnCandidate::sortDist));
		Map<BlockPos, KilnCandidate> chosen = new HashMap<>();
		int limit = Math.min(MAX_KILNS, KILN_CANDIDATES.size());
		for (int i = 0; i < limit; i++) {
			KilnCandidate c = KILN_CANDIDATES.get(i);
			chosen.put(c.be.getBlockPos(), c);
		}
		KILN_CANDIDATES.clear();

		KILNS.entrySet().removeIf(entry -> {
			if (chosen.containsKey(entry.getKey())) return false;
			KilnState state = entry.getValue();
			if (state.rumble != null) state.rumble.fadeOut();
			if (state.fire != null) state.fire.fadeOut();
			return true;
		});

		chosen.forEach((pos, c) -> {
			KilnState state = KILNS.computeIfAbsent(pos, p -> new KilnState());
			RotaryKilnBlockEntity be = c.be;
			float speed = be.getSpeed();
			float absRpm = Math.abs(speed);
			int temp = be.getTemperature();

			// 1. Tube rumble on rollers, modulated directly by the actual drum turn.
			if (absRpm > 0) {
				float turn = RotaryKilnRenderer.turn(be);
				float rumbleVol = MachineSoundMath.kilnRumbleGain(absRpm) * MachineSoundMath.kilnRumbleMod(turn);
				float rumblePitch = MachineSoundMath.kilnRumblePitch(absRpm, turn);
				if (state.rumble == null || state.rumble.isFadingOut() || (!engine.isActive(state.rumble) && ticks - state.rumbleSince >= RETRY_TICKS)) {
					state.rumble = new LoopingMachineSound(AllSoundEvents.ROTARY_KILN_RUMBLE.get(), c.nearest, rumbleVol, rumblePitch);
					state.rumbleSince = ticks;
					engine.play(state.rumble);
				} else {
					state.rumble.setTarget(c.nearest, rumbleVol, rumblePitch);
				}

				// 2. Tumbling stones strictly while parcels are present and phase crosses 0.7.
				List<RotaryKilnBlockEntity.Parcel> parcels = be.getParcels();
				if (!parcels.isEmpty()) {
					double drumOmega = MachineSoundMath.kilnDrumOmegaRadPerTick(speed);
					double renderTick = AnimationTickHolder.getRenderTime(be.getLevel());
					double bestDtS = Double.POSITIVE_INFINITY;
					long bestNano = 0;
					List<Double> upcoming = new ArrayList<>();
					int n = 0;
					for (var parcel : parcels) {
						int lumps = RotaryKilnRenderer.lumpCount(parcel);
						for (int k = 0; k < lumps; k++) {
							float phase = RotaryKilnRenderer.lumpPhase(turn, RotaryKilnRenderer.lumpSeed(n, k));
							double ticksToRoll = MachineSoundMath.ticksToNextLumpRoll(phase, drumOmega);
							if (!Double.isFinite(ticksToRoll)) continue;
							long rollNano = nowNano + (long) ((renderTick + ticksToRoll - nowTick) * 5e7);
							double dtS = (rollNano - nowNano) / 1e9;
							if (dtS >= -LATE_GRACE_S && dtS <= TRIGGER_WINDOW_S) {
								upcoming.add(dtS);
								if (dtS < bestDtS) {
									bestDtS = dtS;
									bestNano = rollNano;
								}
							}
						}
						n++;
					}
					if (state.lastTumbleNano != Long.MIN_VALUE && bestNano < state.lastTumbleNano - 500_000_000L) {
						state.lastTumbleNano = Long.MIN_VALUE;
					}
					if (Double.isFinite(bestDtS)
						&& (state.lastTumbleNano == Long.MIN_VALUE || bestNano - state.lastTumbleNano >= MIN_TUMBLE_GAP_NS)) {
						int clustered = 0;
						for (double dt : upcoming) {
							if (dt <= bestDtS + TILT_CLUSTER_S) clustered++;
						}
						float jitter = (RNG.nextFloat() * 2f - 1f) * 0.05f;
						float vol = MachineSoundMath.kilnTumbleGain(absRpm, Math.max(1, clustered));
						float pitch = MachineSoundMath.kilnTumblePitch(absRpm, jitter);
						engine.play(new ScheduledOneShotSound(AllSoundEvents.ROTARY_KILN_TUMBLE.get(), c.nearest, vol, pitch, bestNano,
							"tumble@" + String.format("%.0frpm(x%d)", absRpm, clustered)));
						state.lastTumbleNano = bestNano;
					}
				}
			} else if (state.rumble != null && !state.rumble.isFadingOut()) {
				state.rumble.fadeOut();
			}

			// 3. Soft roar of fire growing with temperature above 300 °C (may continue while standing still).
			float fireVol = MachineSoundMath.kilnFireGain(temp);
			if (fireVol > 0f) {
				float firePitch = MachineSoundMath.kilnFirePitch(temp);
				if (state.fire == null || state.fire.isFadingOut() || (!engine.isActive(state.fire) && ticks - state.fireSince >= RETRY_TICKS)) {
					state.fire = new LoopingMachineSound(AllSoundEvents.ROTARY_KILN_FIRE.get(), c.nearest, fireVol, firePitch);
					state.fireSince = ticks;
					engine.play(state.fire);
				} else {
					state.fire.setTarget(c.nearest, fireVol, firePitch);
				}
			} else if (state.fire != null && !state.fire.isFadingOut()) {
				state.fire.fadeOut();
			}
		});
	}
}
