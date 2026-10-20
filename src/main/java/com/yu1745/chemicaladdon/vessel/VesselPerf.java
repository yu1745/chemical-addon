package com.yu1745.chemicaladdon.vessel;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Cumulative server-side timing of vessel ticks and native kernel steps, for the
 * performance baseline (plans/near-term.md §1). Two nanoTime calls per sample;
 * read and reset by the perf GameTests.
 */
public final class VesselPerf {

	public static final AtomicLong TICK_NANOS = new AtomicLong();
	public static final AtomicLong TICKS = new AtomicLong();
	public static final AtomicLong KERNEL_NANOS = new AtomicLong();
	public static final AtomicLong KERNEL_STEPS = new AtomicLong();
	public static final AtomicLong KERNEL_SKIPS = new AtomicLong();
	/** Distinct controllers that ticked since the last reset (detects stray vessels). */
	public static final java.util.Set<Object> TICKED = java.util.concurrent.ConcurrentHashMap.newKeySet();

	private VesselPerf() {}

	public static void reset() {
		TICK_NANOS.set(0);
		TICKS.set(0);
		KERNEL_NANOS.set(0);
		KERNEL_STEPS.set(0);
		KERNEL_SKIPS.set(0);
		TICKED.clear();
	}
}
