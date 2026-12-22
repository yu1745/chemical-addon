package com.yu1745.chemicaladdon.reactor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.yu1745.chemicaladdon.composition.SpeciesManager;
import com.yu1745.chemicaladdon.composition.Species;
import com.yu1745.chemicaladdon.composition.parity.EngineBridge;
import com.yu1745.chemicaladdon.composition.parity.GasExchange;
import com.yu1745.chemengine.kernel.ChemState;
import com.yu1745.chemengine.kernel.Curation;
import com.yu1745.chemengine.kernel.Database;
import com.yu1745.chemengine.kernel.IPhreeqc;
import com.yu1745.chemicaladdon.composition.parity.KernelSolutionState;

class GasDrivingForceTest {

	@BeforeAll
	static void loadPhases() {
		SpeciesManager.loadBuiltin();
	}

	private static int uptake(IPhreeqc kernel, KernelSolutionState liquid, String formula, int offered) {
		return GasExchange.solve(kernel, liquid, Map.of(formula, offered), 12, 25, offered)
			.absorbedMb().getOrDefault(formula, 0);
	}

	@Test
	void registeredGasMixtureSharesOneFiniteHeadspace() {
		try (var kernel = IPhreeqc.create()) {
			var gases = new LinkedHashMap<String, Integer>();
			for (var species : SpeciesManager.all()) {
				if (species.phase() != Species.Phase.GAS) continue;
				assertTrue(GasExchange.supported(species.engineFormula()), species.id().toString());
				gases.put(species.engineFormula(), 0);
			}
			var feed = List.of("N2", "H2", "CO", "O2", "HCl");
			assertTrue(gases.keySet().containsAll(feed));
			for (String formula : feed) gases.put(formula, 100);
			var water = KernelSolutionState.fromDeclaredFeed(kernel, 1, Map.of(), 1000);
			var loaded = GasExchange.solve(kernel, water, gases, 1, 25, 1000);
			assertEquals(100, loaded.absorbedMb().get("HCl"));
			assertEquals(.1, EngineBridge.derive(kernel, loaded.liquid(), List.of("Cl"), List.of()).totalMol().get("Cl"), 1e-8);
			gases.replaceAll((formula, amount) -> 0);
			var stripped = GasExchange.solve(kernel, loaded.liquid(), gases, 100, 25, 1000);
			for (String formula : List.of("N2", "H2", "CO", "O2")) {
				int amount = loaded.absorbedMb().getOrDefault(formula, 0);
				assertTrue(amount > 0 && amount < 100, formula);
				assertEquals(-amount, stripped.absorbedMb().get(formula), formula);
			}
		}
	}

	@Test
	void fractionalMolecularGasInventorySurvivesTransportAndStripping() {
		try (var kernel = IPhreeqc.create()) {
			var gases = Database.gases();
			var feed = Map.of("CH4", .004, "CO", .004, "H2", .004, "N2", .004);
			var partial = KernelSolutionState.fromDeclaredFeed(kernel, 1, feed, 1000).scale(kernel, 400);
			var empty = Map.of("CH4", 0, "CO", 0, "H2", 0, "N2", 0);
			var stripped = GasExchange.solve(kernel, partial, empty, 100, 25, 1000);
			var totals = ChemState.fromDump(stripped.liquid().raw()).totals();
			for (String formula : feed.keySet()) {
				String pool = gases.get(formula).molecularPool();
				assertTrue(!gases.containsKey(pool), formula);
				assertEquals(-1, stripped.absorbedMb().get(formula), formula);
				assertEquals(.0006, totals.get(pool), 1e-10, formula);
			}
			assertSame(stripped.liquid(), GasExchange.solve(kernel, stripped.liquid(), empty, 100, 25, 1000).liquid());
		}
	}

	@Test
	void ammoniaChemicallyEnhancesCarbonDioxideUptake() {
		try (IPhreeqc q = IPhreeqc.create()) {
			KernelSolutionState water = KernelSolutionState.fromDeclaredFeed(q, 1.0, Map.of(), 1000);
			KernelSolutionState ammoniated = KernelSolutionState.fromDeclaredFeed(q, 1.0,
				Map.of("NaCl", 2.0, "NH3", 1.0), 1000);
			q.observeRestored(water.raw(), java.util.List.of("Na", "Cl"), "Na+");
			int intoWater = uptake(q, water, "CO2", 500);
			int intoBrine = uptake(q, ammoniated, "CO2", 500);
			assertTrue(intoWater > 0 && intoWater < 100, "plain water takes a little CO2: " + intoWater);
			assertTrue(intoBrine > 3 * intoWater, "ammonia pulls CO2 in: " + intoBrine + " vs " + intoWater);
		}
	}

	@Test
	void ammoniaDissolvesThroughItsInlinePhaseAndUnknownGasesDoNot() {
		try (IPhreeqc q = IPhreeqc.create()) {
			KernelSolutionState water = KernelSolutionState.fromDeclaredFeed(q, 1.0, Map.of(), 1000);
			int ammonia = uptake(q, water, "NH3", 200);
			assertTrue(ammonia >= 195 && ammonia < 200, "finite space retains some ammonia");
			assertEquals(0, uptake(q, water, "Xe", 200), "no gas phase, no uptake");
		}
	}

	@Test
	void sulfurTrioxideHydratesCompletelyIntoSulfuricAcid() {
		try (IPhreeqc q = IPhreeqc.create()) {
			KernelSolutionState water = KernelSolutionState.fromDeclaredFeed(q, 1.0, Map.of(), 1000);
			var result = GasExchange.solve(q, water, Map.of("SO3", 500), 12, 25, 500);
			assertEquals(500, result.absorbedMb().get("SO3"));
			KernelSolutionState acid = result.liquid();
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
			var gases = Map.of("CO2", 0, "NH3", 0, "Cl2", 0, "SO2", 0, "SO3", 0);
			var out = GasExchange.solve(q, fizz, gases, 12, 25, 10000);
			assertTrue(out.absorbedMb().get("CO2") < -300);
			assertSame(brine, GasExchange.solve(q, brine, gases, 12, 25, 10000).liquid());
			assertEquals(-20, GasExchange.solve(q, fizz, gases, 12, 25, 20).absorbedMb().get("CO2"));
		}
	}

	@Test
	void finiteHeadspaceAndSharedCapAreIndependentOfFeedOrder() {
		try (var kernel = IPhreeqc.create()) {
			var water = KernelSolutionState.fromDeclaredFeed(kernel, 1, Map.of(), 1000);
			var carbon = Map.of("CO2", 100);
			var small = GasExchange.solve(kernel, water, carbon, 1, 25, 100);
			var large = GasExchange.solve(kernel, water, carbon, 10, 25, 100);
			assertTrue(small.absorbedMb().get("CO2") > large.absorbedMb().get("CO2"));
			var mixture = new LinkedHashMap<String, Integer>();
			mixture.put("CO2", 100);
			mixture.put("NH3", 100);
			var first = GasExchange.solve(kernel, water, mixture, 2, 25, 17);
			mixture.put("CO2", mixture.remove("CO2"));
			var second = GasExchange.solve(kernel, water, mixture, 2, 25, 17);
			assertEquals(first.absorbedMb(), second.absorbedMb());
			assertEquals(2, first.absorbedMb().size());
			assertEquals(1017, first.liquid().referenceMb());
			var totals = ChemState.fromDump(first.liquid().raw()).totals();
			assertEquals(first.absorbedMb().get("CO2") / 1000d, totals.get("C(4)"), 1e-8);
			assertEquals(first.absorbedMb().get("NH3") / 1000d, totals.get("N(-3)"), 1e-8);
		}
	}

	@Test
	void bubblingIntoLimePrecipitatesCalciteInTheSameTransaction() {
		try (var kernel = IPhreeqc.create()) {
			var lime = KernelSolutionState.fromDeclaredFeed(kernel, 1, Map.of(), 1000, 25,
				List.of(new KernelSolutionState.SolidPhase("chemicaladdon:slaked_lime", .05,
					KernelSolutionState.SolidLocation.SEDIMENT)));
			var result = GasExchange.solve(kernel, lime, Map.of("CO2", 40), 2, 25, 20);
			double solid = result.liquid().solids().stream().filter(phase -> phase.speciesId().equals("chemicaladdon:limestone"))
				.mapToDouble(KernelSolutionState.SolidPhase::mol).sum();
			assertTrue(solid > .015, result.liquid().solids().toString());
			assertEquals(.020, solid + ChemState.fromDump(result.liquid().raw()).totals().getOrDefault("C(4)", 0d), 1e-7);
		}
	}

	@Test
	void gasAndDeclaredFeedsProtectTheSameMetastablePools() {
		try (var kernel = IPhreeqc.create()) {
			var base = KernelSolutionState.fromDeclaredFeed(kernel, 1, Map.of("NaOH", .1), 1000);
			var gases = Map.of("Cl2", 50, "SO2", 0, "CO2", 0, "NH3", 0, "SO3", 0);
			var bleach = GasExchange.solve(kernel, base, gases, 10, 25, 50);
			assertEquals(50, bleach.absorbedMb().get("Cl2"));
			var totals = ChemState.fromDump(bleach.liquid().raw()).totals();
			assertEquals(.05, totals.get("Hyp"), 1e-8);
			assertEquals(.1, totals.get("Hyp") + totals.get("Cl(-1)"), 1e-8);
			var sulfite = GasExchange.solve(kernel, base, Map.of("SO2", 50), 10, 25, 50);
			assertEquals(.05, ChemState.fromDump(sulfite.liquid().raw()).totals().get("Sul"), 1e-8);
			var direct = KernelSolutionState.fromDeclaredFeed(kernel, 1, Map.of("NaOCl", .05, "NaCl", .05), 1000);
			for (var state : List.of(direct, bleach.liquid())) {
				double first = remainingHyp(kernel, state, .5);
				double minute = remainingHyp(kernel, state, 60);
				double day = remainingHyp(kernel, state, 1200);
				assertTrue(first > .0499 && first > minute && minute > day && day > .045);
			}
		}
	}

	private static double remainingHyp(IPhreeqc kernel, KernelSolutionState state, double seconds) {
		var feed = new EngineBridge.Feed();
		feed.totals.putAll(ChemState.fromDump(state.raw()).totals());
		kernel.clearReactants();
		kernel.runRestored(state.raw(), feed.restoredScriptWithKinetics(Curation.load(), null, null, seconds));
		var totals = ChemState.fromDump(kernel.runDump(1)).totals();
		double retained = totals.get("Hyp");
		assertEquals(.1, retained + totals.entrySet().stream().filter(entry -> entry.getKey().startsWith("Cl("))
			.mapToDouble(Map.Entry::getValue).sum(), 1e-7);
		return retained;
	}

	@Test
	void invalidTransferCannotMutateTheInputOrCarryIntoTheNextSolve() {
		try (var kernel = IPhreeqc.create()) {
			var water = KernelSolutionState.fromDeclaredFeed(kernel, 1, Map.of(), 1000);
			var fizz = KernelSolutionState.fromDeclaredFeed(kernel, 1, Map.of("CO2", .1), 5);
			assertThrows(IllegalStateException.class, () -> GasExchange.solve(kernel, fizz, Map.of("CO2", 0), 10, 25, 10));
			assertEquals(.1, ChemState.fromDump(fizz.raw()).totals().get("C(4)"), 1e-8);
			assertSame(water, GasExchange.solve(kernel, water, Map.of("CO2", 0), 10, 25, 10).liquid());
		}
	}

	@Test
	void distributorsAndStirringRaiseTheEquipmentCap() {
		int surface = PhysicalSteps.gasTransferCapMb(1.0, 0);
		assertTrue(PhysicalSteps.gasTransferCapMb(1.0, 1) > surface, "a distributor bubbles gas through");
		assertTrue(PhysicalSteps.gasTransferCapMb(3.0, 1) > PhysicalSteps.gasTransferCapMb(1.0, 1), "stirring helps");
	}
}
