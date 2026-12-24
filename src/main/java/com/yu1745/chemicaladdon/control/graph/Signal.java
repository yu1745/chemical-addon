package com.yu1745.chemicaladdon.control.graph;

/** What a wire carries. "No signal" is not a type: it is the value {@link #NONE} of either type. */
public enum Signal {
	NUMBER, BOOL;

	/** Value of a pin whose source is missing or incomplete. */
	public static final double NONE = Double.NaN;

	public static boolean isNone(double v) {
		return Double.isNaN(v);
	}

	public static boolean isOn(double v) {
		return !Double.isNaN(v) && v != 0;
	}

	public static double of(boolean on) {
		return on ? 1 : 0;
	}
}
