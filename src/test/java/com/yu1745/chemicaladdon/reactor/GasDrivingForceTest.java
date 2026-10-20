package com.yu1745.chemicaladdon.reactor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;

import com.yu1745.chemengine.kernel.IPhreeqc;
import com.yu1745.chemicaladdon.composition.parity.KernelSolutionState;

/** Gas uptake is driven by the native equilibrium at 1 atm and capped by equipment (PhysicalSteps). */
class GasDrivingForceTest {

	@Test
	void ammoniaChemicallyEnhancesCarbonDioxideUptake() {
		try (IPhreeqc q = IPhreeqc.create()) {
			KernelSolutionState water = KernelSolutionState.fromDeclaredFeed(q, 1.0, Map.of(), 1000);
			KernelSolutionState ammoniated = KernelSolutionState.fromDeclaredFeed(q, 1.0,
				Map.of("NaCl", 2.0, "NH3", 1.0), 1000);
			q.observeRestored(water.raw(), java.util.List.of("Na", "Cl"), "Na+");
			int intoWater = PhysicalSteps.dissolvableMb(q, water, "CO2", 500);
			int intoBrine = PhysicalSteps.dissolvableMb(q, ammoniated, "CO2", 500);
			assertTrue(intoWater > 0 && intoWater < 100, "plain water takes a little CO2: " + intoWater);
			assertTrue(intoBrine > 3 * intoWater, "ammonia pulls CO2 in: " + intoBrine + " vs " + intoWater);
		}
	}

	@Test
	void ammoniaDissolvesThroughItsInlinePhaseAndUnknownGasesDoNot() {
		try (IPhreeqc q = IPhreeqc.create()) {
			KernelSolutionState water = KernelSolutionState.fromDeclaredFeed(q, 1.0, Map.of(), 1000);
			assertEquals(200, PhysicalSteps.dissolvableMb(q, water, "NH3", 200), "very soluble ammonia all dissolves");
			assertEquals(0, PhysicalSteps.dissolvableMb(q, water, "Xe", 200), "no gas phase, no uptake");
		}
	}

	@Test
	void sulfurTrioxideHydratesCompletelyIntoSulfuricAcid() {
		try (IPhreeqc q = IPhreeqc.create()) {
			KernelSolutionState water = KernelSolutionState.fromDeclaredFeed(q, 1.0, Map.of(), 1000);
			assertEquals(500, PhysicalSteps.dissolvableMb(q, water, "SO3", 500), "SO3 is taken up whole");
			KernelSolutionState acid = water.reactDeclared(q, Map.of("SO3", 0.5));
			q.observeRestored(acid.raw(), java.util.List.of("S"), "H+");
			assertTrue(acid.raw().contains("S(6)") || acid.raw().contains("S "), "sulfur lands as sulfate: " + acid.raw().lines().filter(l -> l.contains("S")).toList());
		}
	}

	@Test
	void acidOnCarbonateReleasesCarbonDioxideAndPlainBrineReleasesNothing() {
		try (IPhreeqc q = IPhreeqc.create()) {
			KernelSolutionState fizz = KernelSolutionState.fromDeclaredFeed(q, 1.0,
				Map.of("HCl", 1.0, "NaHCO3", 0.5), 1000);
			KernelSolutionState brine = KernelSolutionState.fromDeclaredFeed(q, 1.0, Map.of("NaCl", 2.0), 1000);
			// the shared game session has other selected-output definitions in it
			q.observeRestored(brine.raw(), java.util.List.of("Na", "Cl"), "Na+");
			var out = PhysicalSteps.supersaturatedMb(q, fizz, 10000);
			assertTrue(out.getOrDefault("CO2", 0) > 300, "acid drives CO2 out of bicarbonate: " + out);
			assertTrue(PhysicalSteps.supersaturatedMb(q, brine, 10000).isEmpty(), "brine holds no excess gas");
			assertEquals(20, PhysicalSteps.supersaturatedMb(q, fizz, 20).values().stream().mapToInt(Integer::intValue).sum(),
				"the equipment cap limits how much leaves per step");
		}
	}

	@Test
	void distributorsAndStirringRaiseTheEquipmentCap() {
		int surface = PhysicalSteps.gasTransferCapMb(1.0, 0);
		assertTrue(PhysicalSteps.gasTransferCapMb(1.0, 1) > surface, "a distributor bubbles gas through");
		assertTrue(PhysicalSteps.gasTransferCapMb(3.0, 1) > PhysicalSteps.gasTransferCapMb(1.0, 1), "stirring helps");
	}
}
