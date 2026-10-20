package com.yu1745.chemicaladdon.vessel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.yu1745.chemicaladdon.vessel.ShellMaterial.Hazard;
import com.yu1745.chemicaladdon.vessel.ShellMaterial.Profile;

/** Mixed shells are rated by their weakest casing (pure math, no MC types). */
class ShellMaterialTest {

	@Test
	void emptyShellHasNoRating() {
		assertTrue(Profile.of(List.of()).isEmpty());
	}

	@Test
	void singleMaterialKeepsItsOwnRating() {
		Profile steel = Profile.of(List.of(ShellMaterial.STEEL, ShellMaterial.STEEL));
		assertEquals(600, steel.maxTemperatureC());
		assertTrue(steel.pressureRated());
		assertTrue(steel.vulnerableTo(Hazard.ACID));
		assertFalse(steel.vulnerableTo(Hazard.AMMONIA));
	}

	@Test
	void mixedShellTakesTheWeakestOfEveryProperty() {
		Profile mixed = Profile.of(List.of(ShellMaterial.STEEL, ShellMaterial.COPPER));
		assertEquals(300, mixed.maxTemperatureC());          // copper ceiling
		assertFalse(mixed.pressureRated());                  // one unrated block breaks the rating
		assertEquals(1.0f, mixed.heatTransfer());            // slowest casing limits heat transfer
		assertTrue(mixed.vulnerableTo(Hazard.ACID));         // steel weakness
		assertTrue(mixed.vulnerableTo(Hazard.AMMONIA));      // copper weakness
		assertEquals(2, mixed.materials().size());
	}
}
