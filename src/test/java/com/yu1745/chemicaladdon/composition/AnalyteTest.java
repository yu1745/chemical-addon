package com.yu1745.chemicaladdon.composition;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * U17 instrument readings as pure functions (plans/04 §9.1): pH / Baumé /
 * turbidity over solver-unit states, plus the solver interplay the pH gauge
 * depends on — the neutralisation fixed point leaves at most one bulk ion,
 * so the three pH cases (acid / Kw-alkaline / neither) are exhaustive.
 */
class AnalyteTest {

	@Test
	void pureWaterAndNeutralSaltsReadPh7() {
		assertEquals(7, Analyte.ph(0, 0, 10_000_000), "pure water is pH 7 by definition");
	}

	@Test
	void bothSidesOfThePhScaleAreLogarithmic() {
		// 1000 mB of water = 1e7 units: [H⁺] = 1 is the 10⁻⁷ resolution gate
		assertEquals(0, Analyte.ph(10_000_000, 0, 10_000_000));
		assertEquals(2, Analyte.ph(100_000, 0, 10_000_000));
		assertEquals(4, Analyte.ph(1_000, 0, 10_000_000));
		assertEquals(7, Analyte.ph(1, 0, 10_000_000), "the single autoionised unit reads pH 7");
		// alkaline side via Kw: pH = 14 + log10([OH⁻])
		assertEquals(14, Analyte.ph(0, 10_000_000, 10_000_000));
		assertEquals(12, Analyte.ph(0, 100_000, 10_000_000));
		assertEquals(7, Analyte.ph(0, 1, 10_000_000));
	}

	@Test
	void baumeAnchorAndLinearity() {
		// the anchor: a curve-saturated NaCl brine (2 × 0.36 formula units per
		// water unit, both ions counted) reads exactly 30 °Bé
		assertEquals(30, Analyte.baume(7_200_000, 10_000_000));
		assertEquals(15, Analyte.baume(3_600_000, 10_000_000), "half concentration, half scale");
		assertEquals(3, Analyte.baume(720_000, 10_000_000), "a molecular solute raises density too");
		assertEquals(0, Analyte.baume(0, 10_000_000));
		assertEquals(30, Analyte.baume(100_000_000, 10_000_000), "clamped at full scale");
	}

	@Test
	void turbidityBins() {
		assertEquals(0, Analyte.turbidityBin(0, 10_000_000));
		assertEquals(0, Analyte.turbidityBin(99_999, 10_000_000), "below 1% reads clear");
		assertEquals(1, Analyte.turbidityBin(100_000, 10_000_000), "1% = 微浑");
		assertEquals(2, Analyte.turbidityBin(500_000, 10_000_000), "5% = 浑");
		assertEquals(3, Analyte.turbidityBin(2_000_000, 10_000_000), "20% = 浆");
	}
}
