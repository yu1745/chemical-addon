package com.yu1745.chemicaladdon.reactor;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import com.yu1745.chemicaladdon.ChemicalAddon;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/**
 * Client side: a looped recording of the balls or rods in a turning mill, simulated beforehand by
 * tools/gen_mill_charge.py. Playing it back costs one interpolation per body. Picture and sound both
 * take the recording and the place in it from here.
 */
final class MillCharge {

	private static final MillCharge NONE = new MillCharge();
	private static final Map<String, MillCharge> LOADED = new HashMap<>();
	private static final float PLACE = 1 / (1500f * 16), SPIN = (float) (Math.PI * 2 / 65536);

	/** cogwheel speed from which the charge is thrown rather than rolls */
	private static final float FAST_RPM = 48;

	private int frames = 1;
	private int bodies;
	private float framesPerSecond;
	/** cogwheel speed it was recorded at */
	private float rpm = 1;
	private byte[] sizes = {};
	private short[] track = {};
	private MillHits hits = MillHits.NONE;

	/** The recording a mill plays at a cogwheel speed. */
	static MillCharge at(boolean fine, float speed) {
		return get((fine ? "ball_mill_" : "rod_mill_") + (speed == 0 ? "rest" : Math.abs(speed) < FAST_RPM ? "slow" : "fast"));
	}

	private static MillCharge get(String name) {
		return LOADED.computeIfAbsent(name, MillCharge::load);
	}

	private static MillCharge load(String name) {
		try (var in = open(name + ".bin")) {
			MillCharge charge = new MillCharge();
			charge.frames = in.readInt();
			charge.bodies = in.readInt();
			charge.framesPerSecond = in.readFloat();
			charge.rpm = in.readFloat();
			charge.sizes = in.readNBytes(charge.bodies);
			charge.track = new short[(charge.frames + 1) * charge.bodies * 4];
			for (int i = 0; i < charge.track.length; i++) charge.track[i] = in.readShort();
			if (charge.rpm != 0) try (var sound = open(name + ".hits")) {
				charge.hits = MillHits.read(sound, charge.frames);
			}
			return charge;
		} catch (IOException e) {
			ChemicalAddon.LOGGER.error("Cannot read mill recording {}", name, e);
			return NONE;
		}
	}

	private static DataInputStream open(String file) throws IOException {
		var id = new ResourceLocation(ChemicalAddon.MODID, "mill/" + file);
		return new DataInputStream(new java.io.BufferedInputStream(Minecraft.getInstance().getResourceManager().open(id)));
	}

	int bodies() {
		return bodies;
	}

	int size(int body) {
		return sizes[body];
	}

	MillHits hits() {
		return hits;
	}

	/** How much faster than recorded it plays at a cogwheel speed. */
	double pace(float speed) {
		return rpm == 0 ? 0 : Math.abs(speed) / rpm;
	}

	double framesPerSecond(float speed) {
		return pace(speed) * framesPerSecond;
	}

	/** Place in the loop, in frames, after `ticks` at a cogwheel speed. */
	double at(double ticks, float speed) {
		return rpm == 0 ? 0 : ticks / 20 * Math.abs(speed) / rpm * framesPerSecond % frames;
	}

	/** x, y, z in blocks from the middle of the charge and the spin in radians, for a drum turning from +x to +y. */
	void sample(double at, int body, float[] out) {
		int frame = Math.min((int) at, frames - 1), i = (frame * bodies + body) * 4, j = i + bodies * 4;
		float part = (float) (at - frame);
		for (int k = 0; k < 3; k++) out[k] = (track[i + k] + part * (track[j + k] - track[i + k])) * PLACE;
		out[3] = (track[i + 3] + part * (short) (track[j + 3] - track[i + 3])) * SPIN;
	}
}
