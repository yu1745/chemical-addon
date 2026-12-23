package com.yu1745.chemicaladdon.composition;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Headless smoke: the species data loads from the classpath under plain JUnit,
 * without a Minecraft/Forge bootstrap.
 */
class SmokeTest {

	@BeforeAll
	static void loadSpecies() {
		SpeciesManager.loadBuiltin();
	}

	@Test
	void speciesLoadFromClasspath() {
		assertTrue(SpeciesManager.all().size() >= 20, "builtin species should load (got " + SpeciesManager.all().size() + ")");
	}
}
