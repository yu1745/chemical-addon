package com.yu1745.chemicaladdon.reactor;

import java.io.DataInputStream;
import java.io.IOException;

/** The impacts in one looped recording, in order of time, and how much the charge rolls in each frame. */
record MillHits(int frames, float[] rolling, double[] times, byte[] kinds, float[] strengths) {

	static final MillHits NONE = new MillHits(1, new float[2], new double[0], new byte[0], new float[0]);

	static MillHits read(DataInputStream in, int frames) throws IOException {
		int count = in.readInt();
		MillHits hits = new MillHits(frames, new float[frames + 1], new double[count], new byte[count], new float[count]);
		for (int i = 0; i <= frames; i++) hits.rolling[i] = squared(in.readUnsignedByte());
		for (int i = 0; i < count; i++) {
			hits.times[i] = in.readInt() / 1000.;
			hits.kinds[i] = in.readByte();
			hits.strengths[i] = squared(in.readUnsignedByte());
		}
		return hits;
	}

	private static float squared(int stored) {
		return stored * stored / (255f * 255f);
	}
}
