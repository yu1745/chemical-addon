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
	void distributorsAndStirringRaiseTheEquipmentCap() {
		int surface = PhysicalSteps.gasTransferCapMb(1.0, 0);
		assertTrue(PhysicalSteps.gasTransferCapMb(1.0, 1) > surface, "a distributor bubbles gas through");
		assertTrue(PhysicalSteps.gasTransferCapMb(3.0, 1) > PhysicalSteps.gasTransferCapMb(1.0, 1), "stirring helps");
	}
}
