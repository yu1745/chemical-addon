package com.yu1745.chemicaladdon.vessel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.yu1745.chemicaladdon.vessel.VesselThermal.Burner;
import com.yu1745.chemicaladdon.vessel.VesselThermal.Input;

class VesselThermalTest {

	private static double run(double mb, Burner burner, int count, double lossWPerK, boolean open, int seconds,
		double[] boiled) {
		double t = 20;
		for (int i = 0; i < seconds; i++) {
			var r = VesselThermal.step(new Input(mb, t, burner.watts * count, burner.flameC, lossWPerK, 20, open), 1);
			t = r.tempC();
			if (boiled != null) boiled[0] += r.boiledMb();
		}
		return t;
	}

	@Test
	void oneKindledBurnerBoilsABucketInAboutNinetySeconds() {
		double[] boiled = new double[1];
		assertTrue(run(1000, Burner.KINDLED, 1, 0, true, 70, null) < 100, "not yet boiling after 70 s");
		assertEquals(100, run(1000, Burner.KINDLED, 1, 0, true, 100, boiled), 1e-9, "an open pot pins at 100 °C");
		assertTrue(boiled[0] > 10, "the surplus boils water off: " + boiled[0]);
	}

	@Test
	void largerVesselsHeatSlowerAndMoreBurnersHelp() {
		double small = run(1000, Burner.KINDLED, 1, 0, false, 30, null);
		double large = run(9000, Burner.KINDLED, 1, 0, false, 30, null);
		double largeNine = run(9000, Burner.KINDLED, 9, 0, false, 30, null);
		assertTrue(large < small, "nine buckets heat slower than one");
		assertEquals(small, largeNine, 1e-6, "nine burners under nine buckets match one under one");
	}

	@Test
	void shellLossCapsTheTemperatureBelowTheFlame() {
		double steady = run(1000, Burner.KINDLED, 1, 40, false, 3000, null);
		assertTrue(steady > 20 && steady < 120, "loss balances the burner: " + steady);
		assertEquals(20, run(1000, Burner.NONE, 0, 40, false, 3000, null), 0.5, "unheated contents cool to ambient");
	}

	@Test
	void aSealedVesselHeatsPastBoilingButNeverPastTheFlame() {
		double t = run(1000, Burner.KINDLED, 1, 0, false, 3000, null);
		assertTrue(t > 100 && t <= 500, "sealed: no boiling clamp, below the flame: " + t);
	}

	@Test
	void shellFacesCountFloorRoofAndWalls() {
		assertEquals(2 * 9 + 4 * 3 * 3, VesselThermal.shellFaces(3, 1));
	}
}
