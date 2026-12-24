package com.yu1745.chemicaladdon.reactor;

/**
 * Strikes one grain of sound per impact, to the sample, over a bed of rolling. Speed moves the impacts
 * closer together and makes them harder; the grains themselves keep their pitch.
 */
final class MillMixer {

	static final int RATE = 44100;
	/** layout of the sound files, as in tools/gen_mill_sounds.py */
	private static final int VARIANTS = 4, BED = 2 * RATE;
	/** strength from which a blow rings brightly */
	private static final float HARD = .12f;
	private static final float BLOWS = .75f, ROLLING = .26f;

	private final MillHits hits;
	private final float[] grains;
	private final int length, bed;
	/** frames of the recording per sample */
	private final double step;
	private final float force;

	private double at;
	private int next;
	private long mixed;
	private int struck;
	/** grains sounding: where they begin in the file, how far they have played (negative: yet to begin), how loud */
	private int[] from = new int[64], played = new int[64];
	private float[] loud = new float[64];
	private int ringing;

	MillMixer(MillHits hits, float[] grains, boolean fine, double framesPerSecond, double pace) {
		this.hits = hits;
		this.grains = grains;
		length = fine ? RATE / 5 : RATE / 2;
		bed = length * (fine ? 7 : 5) * 2 * VARIANTS;
		step = framesPerSecond / RATE;
		force = (float) Math.min(Math.pow(pace, .7), 1); // denser is loud enough above that
	}

	/** Place in the loop, in frames, of the next sample. */
	double at() {
		return at;
	}

	int struck() {
		return struck;
	}

	/** Goes on from another place; what lies between is not made up for. */
	void jump(double to) {
		at = to;
		next = 0;
		while (next < hits.times().length && hits.times()[next] < at) next++;
	}

	/** Mixes on, `stretch` (a few percent) faster or slower to stay with the picture. */
	void mix(float[] out, double stretch) {
		double step = this.step * (1 + stretch), end = at + out.length * step;
		for (int i = 0; i < out.length; i++) {
			double frame = (at + i * step) % hits.frames();
			int k = (int) frame;
			float rolling = hits.rolling()[k] + (float) (frame - k) * (hits.rolling()[k + 1] - hits.rolling()[k]);
			out[i] = rolling * force * ROLLING * grains[bed + (int) ((mixed + i) % BED)];
		}
		mixed += out.length;
		while (true) {
			if (next == hits.times().length) {
				if (end < hits.frames() || next == 0) break;
				next = 0;
				at -= hits.frames();
				end -= hits.frames();
			}
			if (hits.times()[next] >= end) break;
			strike(next, (int) ((hits.times()[next] - at) / step));
			next++;
		}
		at = end;
		int still = 0;
		for (int g = 0; g < ringing; g++) {
			int first = Math.max(0, -played[g]), last = Math.min(out.length, length - played[g]), grain = from[g] + played[g];
			float gain = loud[g];
			for (int i = first; i < last; i++) out[i] += gain * grains[grain + i];
			if (played[g] + out.length >= length) continue;
			from[still] = from[g];
			loud[still] = gain;
			played[still++] = played[g] + out.length;
		}
		ringing = still;
		for (int i = 0; i < out.length; i++) out[i] = limit(out[i]);
	}

	private void strike(int hit, int delay) {
		if (ringing == from.length) {
			from = java.util.Arrays.copyOf(from, ringing * 2);
			played = java.util.Arrays.copyOf(played, ringing * 2);
			loud = java.util.Arrays.copyOf(loud, ringing * 2);
		}
		float strength = hits.strengths()[hit] * force;
		from[ringing] = ((hits.kinds()[hit] * 2 + (strength > HARD ? 1 : 0)) * VARIANTS + hit % VARIANTS) * length;
		played[ringing] = -delay;
		loud[ringing++] = strength * BLOWS;
		struck++;
	}

	/** Leaves all but the loudest moments alone. */
	private static float limit(float x) {
		float over = Math.abs(x) - .6f;
		return over <= 0 ? x : Math.signum(x) * (.6f + .4f * (float) Math.tanh(over / .4f));
	}
}
