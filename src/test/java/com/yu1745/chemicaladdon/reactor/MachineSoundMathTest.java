package com.yu1745.chemicaladdon.reactor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** Headless verification of jaw crusher and rotary kiln sound timing, scaling, geometry, and assets. */
class MachineSoundMathTest {

	@Test
	void jawBiteMatchesRendererClosedAtPi() {
		assertEquals(0f, MachineSoundMath.jawBite(0f), 1e-6f);
		assertEquals(1f, MachineSoundMath.jawBite((float) Math.PI), 1e-6f);
		assertEquals(0f, MachineSoundMath.jawBite((float) (2 * Math.PI)), 1e-6f);
		assertEquals(0.5f, MachineSoundMath.jawBite((float) (Math.PI / 2)), 1e-6f);
	}

	@Test
	void jawSchedulerCatchesEveryClosingExactlyOnceAtAllSpeeds() {
		for (float rpm : new float[] {16f, 32f, 64f, 128f, 256f, -32f, -256f}) {
			for (int step : new int[] {1, -1}) {
				double omega = MachineSoundMath.jawOmegaRadPerTick(rpm, step);
				double periodTicks = MachineSoundMath.TWO_PI / Math.abs(omega);
				double periodNs = periodTicks * 5e7;
				double startTurn = 0.25;
				long lastCloseNs = Long.MIN_VALUE;
				List<Double> scheduledNs = new ArrayList<>();
				int totalTicks = (int) Math.ceil(periodTicks * 6) + 2;
				for (int tick = 0; tick < totalTicks; tick++) {
					long nowNs = tick * 50_000_000L;
					double turn = startTurn + omega * tick;
					double ticksToClose = MachineSoundMath.ticksToNextJawClose(turn, omega);
					long closeNs = nowNs + (long) (ticksToClose * 5e7);
					double dtS = (closeNs - nowNs) / 1e9;
					if (dtS >= -0.020 && dtS <= 0.085
						&& (lastCloseNs == Long.MIN_VALUE || Math.abs(closeNs - lastCloseNs) > periodNs * 0.4)) {
						float pitch = MachineSoundMath.jawCrunchPitch(Math.abs(rpm), 0.04f);
						float offset = MachineSoundMath.seekOffsetSeconds(dtS, pitch);
						assertTrue(offset >= 0f && offset <= (float) MachineSoundMath.LEAD_S,
							"offset out of lead window at rpm=" + rpm + " dtS=" + dtS + " pitch=" + pitch);
						// Offset must place onset right at closeNs: wait time = (LEAD_S - offset) / pitch
						double actualWaitS = (MachineSoundMath.LEAD_S - offset) / pitch;
						assertEquals(dtS, actualWaitS, 1e-4, "onset alignment mismatch at rpm=" + rpm);
						scheduledNs.add((double) closeNs);
						lastCloseNs = closeNs;
					}
				}
				assertTrue(scheduledNs.size() >= 5, "missed closings at rpm=" + rpm + " step=" + step);
				for (int i = 1; i < scheduledNs.size(); i++) {
					double gap = scheduledNs.get(i) - scheduledNs.get(i - 1);
					assertEquals(periodNs, gap, 1_000_000.0, "uneven closing gap at rpm=" + rpm + " step=" + step);
				}
			}
		}
	}

	@Test
	void loudnessAndPitchScaleNaturallyWithSpeed() {
		float g32 = MachineSoundMath.jawCrunchGain(32f);
		float g64 = MachineSoundMath.jawCrunchGain(64f);
		float g256 = MachineSoundMath.jawCrunchGain(256f);
		assertTrue(g32 < g64 && g64 < g256 && g256 <= 0.88f);
		assertTrue(MachineSoundMath.jawThumpGain(32f) < g32);
		assertTrue(MachineSoundMath.jawHumGain(256f) < g256);
		for (float rpm : new float[] {16f, 32f, 64f, 128f, 256f}) {
			float p = MachineSoundMath.jawCrunchPitch(rpm, 0f);
			assertTrue(p >= 0.84f && p <= 1.16f);
			float hp = MachineSoundMath.jawHumPitch(rpm);
			assertTrue(hp >= 0.60f && hp <= 1.12f);
			float rp = MachineSoundMath.kilnRumblePitch(rpm, 1.2f);
			assertTrue(rp >= 0.70f && rp <= 1.22f);
		}
	}

	@Test
	void kilnRumbleModulatesFireGrowsAbove300AndLumpRollsAtPointSeven() {
		float mod0 = MachineSoundMath.kilnRumbleMod(0f);
		float modPi = MachineSoundMath.kilnRumbleMod((float) Math.PI);
		assertTrue(mod0 > modPi && modPi > 0.4f && mod0 <= 1.01f);

		assertEquals(0f, MachineSoundMath.kilnFireGain(20), 1e-6f);
		assertEquals(0f, MachineSoundMath.kilnFireGain(300), 1e-6f);
		float f450 = MachineSoundMath.kilnFireGain(450);
		float f700 = MachineSoundMath.kilnFireGain(700);
		float f900 = MachineSoundMath.kilnFireGain(900);
		assertTrue(f450 > 0f && f450 < f700 && f700 < f900 && f900 <= 0.60f);

		double omega = MachineSoundMath.kilnDrumOmegaRadPerTick(16f);
		double tFrom05 = MachineSoundMath.ticksToNextLumpRoll(0.5f, omega);
		double tFrom07 = MachineSoundMath.ticksToNextLumpRoll(0.7f, omega);
		double tFrom09 = MachineSoundMath.ticksToNextLumpRoll(0.9f, omega);
		assertEquals(0.0, tFrom07, 1e-4);
		assertEquals(0.2 / (omega * 0.8), tFrom05, 1e-4);
		assertEquals(0.8 / (omega * 0.8), tFrom09, 1e-4);
	}

	@Test
	void segmentProjectionAndFadeStepBehaveProperly() {
		assertEquals(0.0, MachineSoundMath.clampAlongSegment(0, 0, -5, 0, 0, 0, 0, 0, 1, 6), 1e-6);
		assertEquals(3.5, MachineSoundMath.clampAlongSegment(4, 2, 3.5, 0, 0, 0, 0, 0, 1, 6), 1e-6);
		assertEquals(6.0, MachineSoundMath.clampAlongSegment(0, 0, 20, 0, 0, 0, 0, 0, 1, 6), 1e-6);
		assertEquals(0.055f, MachineSoundMath.fadeStep(0f, 0.5f, 0.055f), 1e-6f);
		assertEquals(0.5f, MachineSoundMath.fadeStep(0.48f, 0.5f, 0.055f), 1e-6f);
		assertEquals(0f, MachineSoundMath.fadeStep(0.02f, 0f, 0.05f), 1e-6f);
	}

	@Test
	void fourNewMachinesScaleNaturallyAndMatchGeometry() {
		// Bucket elevator: chain modulates with phase; dump grows with speed and item count.
		assertTrue(MachineSoundMath.elevatorChainGain(32f, 0f) > MachineSoundMath.elevatorChainGain(32f, 0.5f));
		assertTrue(MachineSoundMath.elevatorChainPitch(16f) < MachineSoundMath.elevatorChainPitch(256f));
		assertTrue(MachineSoundMath.elevatorDumpGain(32f, 1) < MachineSoundMath.elevatorDumpGain(32f, 4));
		assertTrue(MachineSoundMath.elevatorDumpGain(32f, 4) < MachineSoundMath.elevatorDumpGain(128f, 4));

		// Vibrating screen: grain noise is 0 when empty and grows with material count.
		float pace64 = MachineSoundMath.screenPaceRadPerTick(64f);
		float pace256 = MachineSoundMath.screenPaceRadPerTick(256f);
		assertEquals(1.6f, pace256, 1e-5f);
		assertEquals(0f, MachineSoundMath.screenShakeGain(0f, 0f), 1e-6f);
		assertEquals(0f, MachineSoundMath.screenGrainGain(0, pace64, 0.5f), 1e-6f);
		assertTrue(MachineSoundMath.screenGrainGain(2, pace64, 0.5f) < MachineSoundMath.screenGrainGain(16, pace64, 0.5f));
		assertTrue(MachineSoundMath.screenShakeGain(pace64, (float) (Math.PI / 2)) > MachineSoundMath.screenShakeGain(pace64, 0f));

		// Drum filter: rumble modulates with turn; scrape grows with cake thickness.
		assertTrue(MachineSoundMath.filterRumbleGain(32f, 0f) > MachineSoundMath.filterRumbleGain(32f, 180f));
		assertTrue(MachineSoundMath.filterScrapeGain(32f, 0.2f) < MachineSoundMath.filterScrapeGain(32f, 1.0f));
		assertTrue(MachineSoundMath.filterFlowGain(16f) < MachineSoundMath.filterFlowGain(64f));

		// Hearth roaster: fire is 0 <= 300 C and grows smoothly above 300 C; arm sweep repeats every pi.
		assertEquals(0f, MachineSoundMath.roasterFireGain(300), 1e-6f);
		assertTrue(MachineSoundMath.roasterFireGain(500) > 0f && MachineSoundMath.roasterFireGain(500) < MachineSoundMath.roasterFireGain(850));
		double omega = MachineSoundMath.roasterOmegaRadPerTick(20f);
		assertEquals(0.0, MachineSoundMath.ticksToNextAngleStep(Math.PI, omega, Math.PI), 1e-4);
		assertEquals((Math.PI / 2) / omega, MachineSoundMath.ticksToNextAngleStep(Math.PI / 2, omega, Math.PI), 1e-4);
		assertEquals((Math.PI / 2) / omega, MachineSoundMath.ticksToNextAngleStep(Math.PI / 2, -omega, Math.PI), 1e-4);
		assertTrue(MachineSoundMath.roasterScrapeGain(20f, 1) < MachineSoundMath.roasterScrapeGain(20f, 3));
		assertTrue(MachineSoundMath.roasterGrateGain(20f) < 0.35f);
	}

	@Test
	void soundsJsonAssetsAreStaticUnderBudgetAndHaveSubtitles() throws IOException {
		Path soundsDir = Path.of("src/main/resources/assets/chemicaladdon/sounds");
		JsonObject sounds = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/chemicaladdon/sounds.json"))).getAsJsonObject();
		JsonObject zh = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/chemicaladdon/lang/zh_cn.json"))).getAsJsonObject();
		JsonObject en = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/chemicaladdon/lang/default/extra.json"))).getAsJsonObject();

		String[] events = {
			"jaw_crusher_crunch", "jaw_crusher_thump", "jaw_crusher_hum",
			"rotary_kiln_rumble", "rotary_kiln_tumble", "rotary_kiln_fire",
			"bucket_elevator_chain", "bucket_elevator_dump",
			"vibrating_screen_shake", "vibrating_screen_grains",
			"drum_filter_rumble", "drum_filter_flow", "drum_filter_scrape",
			"hearth_roaster_fire", "hearth_roaster_scrape", "hearth_roaster_grate"
		};
		long totalBytes = 0;
		for (String name : events) {
			assertTrue(sounds.has(name), "missing sounds.json entry: " + name);
			JsonObject obj = sounds.getAsJsonObject(name);
			String subtitle = obj.get("subtitle").getAsString();
			assertTrue(zh.has(subtitle), "missing zh subtitle: " + subtitle);
			assertTrue(en.has(subtitle), "missing en subtitle: " + subtitle);
			for (JsonElement el : obj.getAsJsonArray("sounds")) {
				String soundId;
				if (el.isJsonObject()) {
					JsonObject so = el.getAsJsonObject();
					assertTrue(!so.has("stream") || !so.get("stream").getAsBoolean(), name + " must be non-streamed");
					soundId = so.get("name").getAsString();
				} else {
					soundId = el.getAsString();
				}
				String fileName = soundId.substring(soundId.indexOf(':') + 1) + ".ogg";
				Path file = soundsDir.resolve(fileName);
				assertTrue(Files.exists(file), "missing audio file: " + file);
				totalBytes += Files.size(file);
			}
		}
		assertTrue(totalBytes < 500_000, "new audio exceeds 500 KB budget: " + totalBytes);
	}
}
