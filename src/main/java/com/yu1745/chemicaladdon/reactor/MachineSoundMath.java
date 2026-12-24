package com.yu1745.chemicaladdon.reactor;

/**
 * Pure Java timing, gain, pitch, fade, and geometry helpers shared by jaw crusher and rotary kiln
 * audio (and unit tested headless without Minecraft client bootstrapping).
 */
final class MachineSoundMath {

	static final double TWO_PI = Math.PI * 2.0;
	/** Seconds of leading silence in every one-shot asset (must match LEAD_IN in tools/gen_machine_sounds.py). */
	static final double LEAD_S = 0.100;
	/** Phase threshold at which kiln lumps crest and start rolling down (matches RotaryKilnRenderer.renderCharge). */
	static final double KILN_ROLL_PHASE = 0.7;
	/** Kiln tube tilt in degrees (matches RotaryKilnRenderer.TILT). */
	static final double KILN_TILT_DEG = 2.0;
	static final double KILN_TILT_SIN = Math.sin(Math.toRadians(KILN_TILT_DEG));
	/** Temperature threshold (°C) above which the rotary kiln fire roar begins. */
	static final int KILN_FIRE_MIN_C = 300;

	private MachineSoundMath() {}

	static double clamp(double v, double lo, double hi) {
		return v < lo ? lo : v > hi ? hi : v;
	}

	static float clampf(double v, float lo, float hi) {
		return (float) clamp(v, lo, hi);
	}

	static double posMod(double value, double mod) {
		double r = value % mod;
		return r < 0 ? r + mod : r;
	}

	private static double log2Ratio(float absRpm, float refRpm) {
		return Math.log(Math.max(absRpm, 8f) / refRpm) / Math.log(2.0);
	}

	/** Angular velocity of the jaw crusher shaft in radians per tick, matching JawCrusherRenderer.turn. */
	static double jawOmegaRadPerTick(float speedRpm, int clockwiseAxisDirectionStep) {
		return speedRpm * (Math.PI / 600.0) * -clockwiseAxisDirectionStep;
	}

	/** Jaw closure fraction matching JawCrusherRenderer: 0 = open, 1 = closed at turn = pi (mod 2*pi). */
	static float jawBite(float turnRad) {
		return (float) (0.5 - 0.5 * Math.cos(turnRad));
	}

	/** Ticks in [0, period) until the jaw reaches fully closed (turn == pi mod 2*pi). */
	static double ticksToNextJawClose(double turnRad, double omegaRadPerTick) {
		double mag = Math.abs(omegaRadPerTick);
		if (mag < 1e-6) return Double.POSITIVE_INFINITY;
		double dist = omegaRadPerTick > 0
			? posMod(Math.PI - turnRad, TWO_PI)
			: posMod(turnRad - Math.PI, TWO_PI);
		return dist / mag;
	}

	static float jawCrunchGain(float absRpm) {
		return clampf(0.54 + 0.078 * log2Ratio(absRpm, 16f), 0.45f, 0.88f);
	}

	static float jawCrunchPitch(float absRpm, float jitter) {
		return clampf(0.92 + 0.04 * log2Ratio(absRpm, 16f) + jitter, 0.84f, 1.16f);
	}

	static float jawThumpGain(float absRpm) {
		return clampf(0.32 + 0.06 * log2Ratio(absRpm, 16f), 0.25f, 0.58f);
	}

	static float jawHumGain(float absRpm) {
		return clampf(0.16 + 0.055 * log2Ratio(absRpm, 16f), 0.12f, 0.40f);
	}

	static float jawHumPitch(float absRpm) {
		return clampf(0.68 + 0.09 * log2Ratio(absRpm, 16f), 0.60f, 1.12f);
	}

	/** Drum angular speed in radians per tick (1/3 of cogwheel speed, matching DrumMillRenderer.turn). */
	static double kilnDrumOmegaRadPerTick(float cogwheelRpm) {
		return Math.abs(cogwheelRpm) / 3.0 * (Math.PI / 600.0);
	}

	/** Ticks until a kiln lump at `phase` reaches KILN_ROLL_PHASE (0.7) and starts rolling down. */
	static double ticksToNextLumpRoll(float phase, double drumOmegaRadPerTick) {
		if (drumOmegaRadPerTick < 1e-6) return Double.POSITIVE_INFINITY;
		double dPhase = posMod(KILN_ROLL_PHASE - phase, 1.0);
		return dPhase / (drumOmegaRadPerTick * 0.8);
	}

	/** Roller/shell volume modulation locked to the actual drum angle. */
	static float kilnRumbleMod(float turnRad) {
		return (float) (0.76 + 0.16 * Math.cos(turnRad) + 0.08 * Math.cos(2.0 * turnRad));
	}

	static float kilnRumbleGain(float absCogRpm) {
		return clampf(0.34 + 0.08 * log2Ratio(absCogRpm, 16f), 0.28f, 0.66f);
	}

	static float kilnRumblePitch(float absCogRpm, float turnRad) {
		float base = clampf(0.78 + 0.085 * log2Ratio(absCogRpm, 16f), 0.72f, 1.18f);
		return (float) (base * (1.0 + 0.025 * Math.sin(turnRad)));
	}

	/** Fire roar volume growing smoothly with temperature above 300 °C. */
	static float kilnFireGain(int temperatureC) {
		if (temperatureC <= KILN_FIRE_MIN_C) return 0f;
		double heat = clamp((temperatureC - (double) KILN_FIRE_MIN_C) / 700.0, 0.0, 1.0);
		return (float) (0.36 * Math.pow(heat, 0.85));
	}

	static float kilnFirePitch(int temperatureC) {
		double heat = clamp((temperatureC - (double) KILN_FIRE_MIN_C) / 900.0, 0.0, 1.0);
		return (float) (0.86 + 0.24 * heat);
	}

	static float kilnTumbleGain(float absCogRpm, int rolledCount) {
		float base = clampf(0.38 + 0.065 * log2Ratio(absCogRpm, 16f), 0.34f, 0.64f);
		float cluster = (float) Math.min(1.4, 1.0 + 0.16 * Math.max(0, rolledCount - 1));
		return Math.min(0.72f, base * cluster);
	}

	static float kilnTumblePitch(float absCogRpm, float jitter) {
		return clampf(0.92 + 0.035 * log2Ratio(absCogRpm, 16f) + jitter, 0.82f, 1.16f);
	}

	/** Smooth linear fade step so continuous loops never click at start, stop, or eviction. */
	static float fadeStep(float current, float target, float maxStep) {
		if (current < target) return Math.min(target, current + maxStep);
		if (current > target) return Math.max(target, current - maxStep);
		return target;
	}

	/**
	 * OpenAL AL_SEC_OFFSET (buffer seconds) so a one-shot with LEAD_S leading silence hits its
	 * onset `remainingWallSeconds` from now at the given playback `pitch`.
	 */
	static float seekOffsetSeconds(double remainingWallSeconds, float pitch) {
		return (float) clamp(LEAD_S - remainingWallSeconds * pitch, 0.0, LEAD_S);
	}

	/**
	 * Projects point (px, py, pz) onto a unit-direction segment starting at (sx, sy, sz) of length
	 * `maxDist` and returns the clamped distance along the segment in [0, maxDist].
	 */
	static double clampAlongSegment(double px, double py, double pz,
		double sx, double sy, double sz,
		double dx, double dy, double dz, double maxDist) {
		if (maxDist <= 0) return 0;
		double dot = (px - sx) * dx + (py - sy) * dy + (pz - sz) * dz;
		return clamp(dot, 0.0, maxDist);
	}

	// ---- Bucket elevator ----

	static float elevatorChainGain(float absRpm, float chainPhase01) {
		float base = clampf(0.22 + 0.055 * log2Ratio(absRpm, 16f), 0.18f, 0.44f);
		float mod = (float) (0.84 + 0.16 * Math.cos(chainPhase01 * TWO_PI));
		return base * mod;
	}

	static float elevatorChainPitch(float absRpm) {
		return clampf(0.72 + 0.10 * log2Ratio(absRpm, 16f), 0.65f, 1.15f);
	}

	static float elevatorDumpGain(float absRpm, int itemCount) {
		float base = clampf(0.32 + 0.055 * log2Ratio(absRpm, 16f), 0.28f, 0.56f);
		float load = (float) clamp(0.80 + 0.10 * Math.min(4, itemCount), 0.85, 1.20);
		return Math.min(0.64f, base * load);
	}

	static float elevatorDumpPitch(float absRpm, float jitter) {
		return clampf(0.92 + 0.035 * log2Ratio(absRpm, 16f) + jitter, 0.84f, 1.14f);
	}

	// ---- Vibrating screen ----

	/** Matches VibratingScreenRenderer: 3 shakes per shaft revolution, capped at 1.6 rad/tick. */
	static float screenPaceRadPerTick(float absRpm) {
		return (float) Math.min(1.6, absRpm * 0.3 * 3.0 * Math.PI / 180.0);
	}

	static float screenShakeMod(float beatRad) {
		return (float) (0.80 + 0.20 * Math.abs(Math.sin(beatRad)));
	}

	static float screenShakeGain(float paceRadPerTick, float beatRad) {
		if (paceRadPerTick <= 0f) return 0f;
		float level = clampf(0.24 + 0.16 * (paceRadPerTick / 1.6), 0.20f, 0.42f);
		return level * screenShakeMod(beatRad);
	}

	static float screenShakePitch(float paceRadPerTick) {
		return clampf(0.72 + 0.42 * (paceRadPerTick / 1.6), 0.72f, 1.14f);
	}

	/** Grain hiss/rattle scales softly with the amount of material on the deck (0 when empty). */
	static float screenGrainGain(int totalItems, float paceRadPerTick, float beatRad) {
		if (totalItems <= 0 || paceRadPerTick <= 0f) return 0f;
		double load = clamp(totalItems / 16.0, 0.0, 1.0);
		float speedScale = clampf(0.70 + 0.30 * (paceRadPerTick / 1.6), 0.70f, 1.0f);
		return (float) ((0.14 + 0.36 * Math.sqrt(load)) * speedScale * screenShakeMod(beatRad));
	}

	static float screenGrainPitch(float paceRadPerTick) {
		return clampf(0.86 + 0.22 * (paceRadPerTick / 1.6), 0.86f, 1.08f);
	}

	// ---- Rotary drum filter ----

	static float filterRumbleGain(float absRpm, float turnDeg) {
		double rad = Math.toRadians(turnDeg);
		float mod = (float) (0.80 + 0.13 * Math.cos(rad) + 0.07 * Math.cos(4.0 * rad));
		float base = clampf(0.28 + 0.065 * log2Ratio(absRpm, 16f), 0.24f, 0.52f);
		return base * mod;
	}

	static float filterRumblePitch(float absRpm) {
		return clampf(0.74 + 0.08 * log2Ratio(absRpm, 16f), 0.70f, 1.12f);
	}

	static float filterFlowGain(float absRpm) {
		return clampf(0.26 + 0.055 * log2Ratio(absRpm, 16f), 0.22f, 0.48f);
	}

	static float filterFlowPitch(float absRpm) {
		return clampf(0.86 + 0.05 * log2Ratio(absRpm, 16f), 0.82f, 1.08f);
	}

	static float filterScrapeGain(float absRpm, float cakeThickness) {
		float base = clampf(0.28 + 0.05 * log2Ratio(absRpm, 16f), 0.24f, 0.48f);
		return base * clampf(0.45 + 0.55 * cakeThickness, 0.45f, 1.0f);
	}

	static float filterScrapePitch(float absRpm, float jitter) {
		return clampf(0.90 + 0.04 * log2Ratio(absRpm, 16f) + jitter, 0.84f, 1.12f);
	}

	// ---- Multiple hearth roaster ----

	/** Enclosed muffled fire roar, growing smoothly above 300 °C. */
	static float roasterFireGain(int temperatureC) {
		if (temperatureC <= KILN_FIRE_MIN_C) return 0f;
		double heat = clamp((temperatureC - (double) KILN_FIRE_MIN_C) / 550.0, 0.0, 1.0);
		return (float) (0.42 * Math.pow(heat, 0.85));
	}

	static float roasterFirePitch(int temperatureC) {
		double heat = clamp((temperatureC - (double) KILN_FIRE_MIN_C) / 600.0, 0.0, 1.0);
		return (float) (0.86 + 0.18 * heat);
	}

	/** Shaft angular velocity in rad/tick (Create standard: 0.3 deg/tick per RPM). */
	static double roasterOmegaRadPerTick(float speedRpm) {
		return speedRpm * (Math.PI / 600.0);
	}

	/** Ticks until an arm angle reaches the next multiple of `stepRad` (pi for 2 arms, 2*pi for shaft). */
	static double ticksToNextAngleStep(double angleRad, double omegaRadPerTick, double stepRad) {
		double mag = Math.abs(omegaRadPerTick);
		if (mag < 1e-6) return Double.POSITIVE_INFINITY;
		double dist = omegaRadPerTick > 0
			? posMod(-angleRad, stepRad)
			: posMod(angleRad, stepRad);
		return dist / mag;
	}

	static float roasterScrapeGain(float absRpm, int lumpsOnHearth) {
		float base = clampf(0.28 + 0.055 * log2Ratio(absRpm, 16f), 0.24f, 0.50f);
		float load = (float) Math.min(1.35, 0.85 + 0.18 * Math.max(0, lumpsOnHearth));
		return Math.min(0.62f, base * load);
	}

	static float roasterScrapePitch(float absRpm, float jitter) {
		return clampf(0.88 + 0.035 * log2Ratio(absRpm, 16f) + jitter, 0.80f, 1.10f);
	}

	static float roasterGrateGain(float absRpm) {
		return clampf(0.20 + 0.04 * log2Ratio(absRpm, 16f), 0.18f, 0.34f);
	}
}
