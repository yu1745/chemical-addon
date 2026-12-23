package com.yu1745.chemicaladdon.reactor;

import net.minecraft.util.Mth;

/** Live-zero redstone mapping of the vessel gauges: 0 = no valid reading, 1-15 = the scale. */
public final class ControlSignal {

	public static final int INVALID = 0;
	public static final int LIVE_ZERO = 1;

	private ControlSignal() {}

	/** Linear live-zero mapping: invalid is reserved for a missing/broken source. */
	public static int analog(double value, double minimum, double maximum) {
		if (!Double.isFinite(value) || !Double.isFinite(minimum) || !Double.isFinite(maximum)
			|| maximum <= minimum) {
			return INVALID;
		}
		double fraction = Mth.clamp((value - minimum) / (maximum - minimum), 0.0, 1.0);
		return LIVE_ZERO + (int) Math.round(14.0 * fraction);
	}
}
