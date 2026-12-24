package com.yu1745.chemicaladdon.reactor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Every impact of a recording must sound at its own moment, whatever the speed, and none twice or late. */
class MillMixerTest {

	private static final int FRAMES = 100, BUFFER = 4410;
	/** a click as the first sample of every grain and silence in the bed */
	private static final float[] CLICKS = new float[MillMixer.RATE * 14];

	static {
		for (int i = 0; i < 56; i++) CLICKS[i * MillMixer.RATE / 5] = .5f;
	}

	private static MillHits hits(double... times) {
		float[] strengths = new float[times.length];
		java.util.Arrays.fill(strengths, .5f);
		return new MillHits(FRAMES, new float[FRAMES + 1], times, new byte[times.length], strengths);
	}

	private static List<Integer> clicks(MillMixer mixer, int buffers, double stretch) {
		List<Integer> found = new ArrayList<>();
		float[] out = new float[BUFFER];
		for (int b = 0; b < buffers; b++) {
			mixer.mix(out, stretch);
			for (int i = 0; i < BUFFER; i++) if (out[i] != 0) found.add(b * BUFFER + i);
		}
		return found;
	}

	@Test
	void strikesToTheSampleAcrossTheJoinAtAnySpeed() {
		double[] times = {0, .25, 33.3, 99.9};
		for (double pace : new double[] {.1, .7, 1, 4}) {
			MillMixer mixer = new MillMixer(hits(times), CLICKS, true, 24 * pace, pace);
			mixer.jump(50);
			List<Double> expected = new ArrayList<>();
			for (int round = 0; round < 20; round++) for (double time : times) {
				double sample = (time + round * FRAMES - 50) / 24 / pace * MillMixer.RATE;
				if (sample >= 0 && sample < 60 * BUFFER) expected.add(sample);
			}
			List<Integer> found = clicks(mixer, 60, 0);
			assertEquals(expected.size(), found.size(), "pace " + pace);
			for (int i = 0; i < found.size(); i++) assertEquals(expected.get(i), found.get(i), 1.01, "pace " + pace);
		}
	}

	@Test
	void aJumpSkipsWhatLiesBetween() {
		MillMixer mixer = new MillMixer(hits(1, 10, 20, 30, 60), CLICKS, true, 24, 1);
		clicks(mixer, 1, 0);
		mixer.jump(50);
		assertEquals(2, mixer.struck() + clicks(mixer, 10, 0).size());
	}

	@Test
	void recordingsAreInOrderAndInsideTheLoop() throws IOException {
		for (String name : new String[] {"ball_mill_slow", "ball_mill_fast", "rod_mill_slow", "rod_mill_fast"}) {
			var assets = getClass().getResource("/assets/chemicaladdon/mill/" + name + ".hits");
			try (var motion = new DataInputStream(getClass().getResourceAsStream("/assets/chemicaladdon/mill/" + name + ".bin"));
				var in = new DataInputStream(new java.io.BufferedInputStream(assets.openStream()))) {
				int frames = motion.readInt();
				MillHits hits = MillHits.read(in, frames);
				assertEquals(-1, in.read(), name);
				assertTrue(hits.times().length > 1000, name);
				for (int i = 0; i < hits.times().length; i++) {
					assertTrue(hits.times()[i] >= (i == 0 ? 0 : hits.times()[i - 1]) && hits.times()[i] < frames, name);
					assertTrue(hits.kinds()[i] >= 0 && hits.kinds()[i] < (name.startsWith("ball") ? 7 : 5), name);
				}
			}
		}
	}
}
