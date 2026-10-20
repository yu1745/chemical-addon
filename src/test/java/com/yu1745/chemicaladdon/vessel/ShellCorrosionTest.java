package com.yu1745.chemicaladdon.vessel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.yu1745.chemicaladdon.vessel.ShellMaterial.Hazard;
import com.yu1745.chemicaladdon.vessel.ShellMaterial.Profile;

/** Corrosive media detection and accumulation (pure math, no MC types). */
class ShellCorrosionTest {

	@Test
	void ammoniaCountsOnlyOnceTheSolutionIsAlkaline() {
		Map<String, Double> ammonium = Map.of("NH4+1", 20d);
		assertFalse(ShellCorrosion.detect(7, 25, ammonium).contains(Hazard.AMMONIA));
		assertTrue(ShellCorrosion.detect(10.5, 25, ammonium).contains(Hazard.AMMONIA));
	}

	@Test
	void alkaliNeedsHeatAndHighPh() {
		assertFalse(ShellCorrosion.detect(13, 25, Map.of()).contains(Hazard.ALKALI));
		assertTrue(ShellCorrosion.detect(13, 80, Map.of()).contains(Hazard.ALKALI));
	}

	@Test
	void unknownPhDetectsOnlyConcentrationHazards() {
		Set<Hazard> found = ShellCorrosion.detect(Double.NaN, 25, Map.of("Cl2", 5d, "NH4+1", 50d));
		assertEquals(Set.of(Hazard.CHLORINE), found);
	}

	@Test
	void onlyVulnerableMediaAdvanceCorrosion() {
		Profile copper = Profile.of(List.of(ShellMaterial.COPPER));
		Profile brick = Profile.of(List.of(ShellMaterial.ACID_BRICK));
		Set<Hazard> present = Set.of(Hazard.ACID, Hazard.AMMONIA);
		assertEquals(Set.of(Hazard.AMMONIA), ShellCorrosion.attacking(copper, present));
		assertTrue(ShellCorrosion.attacking(brick, present).isEmpty());
		assertEquals(0, ShellCorrosion.advance(0, Set.of()));
		assertEquals(ShellCorrosion.MAX, ShellCorrosion.advance(ShellCorrosion.MAX, Set.of(Hazard.ACID)));
	}

	@Test
	void corrosionMapsOntoTheFourVanillaOxidationStages() {
		assertEquals(0, ShellCorrosion.stage(0));
		assertEquals(1, ShellCorrosion.stage(ShellCorrosion.MAX / 4 + 1));
		assertEquals(3, ShellCorrosion.stage(ShellCorrosion.MAX));
	}
}
