package com.yu1745.chemicaladdon.composition.parity;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.yu1745.chemengine.kernel.Curation;
import com.yu1745.chemengine.kernel.IPhreeqc;

/**
 * Ammoniated brine (the Solvay feed) must survive the per-step observation solve.
 * SELECTED_OUTPUT -high_precision tightens PHREEQC's tolerance to 1e-12 for the
 * same simulation; the observation used to restore 1e-8 only after its END, so
 * concentrated brines failed to converge on every vessel step.
 */
class AmmoniatedBrineObservationTest {
	@Test void ammoniatedBrineObservesAndRepeatsWithoutConvergenceFailure() {
		try (IPhreeqc q = IPhreeqc.create()) {
			KernelSolutionState s = KernelSolutionState.fromDeclaredFeed(q, 0.9,
				Map.of("NaCl", 2.0, "NH3", 1.0, "CO2", 0.8), 1000);
			Curation cur = Curation.load();
			String raw = s.raw();
			for (int i = 0; i < 3; i++) {
				q.clearReactants();
				q.runRestored(raw, cur.ratesBlock() + IPhreeqc.runtimeKnobsInline() + "USE solution 1\n"
					+ cur.kineticsBlock(null, null, 0.5) + "\nSAVE solution 1\n");
				raw = q.runDump(1);
				var r = q.observeRestored(raw, List.of("Na", "Cl", "N(-3)", "C(4)"));
				double ph = r.row(r.rowCount() - 1).d("pH");
				assertTrue(ph > 7 && ph < 11, "ammoniated brine pH=" + ph);
			}
		}
	}
}
