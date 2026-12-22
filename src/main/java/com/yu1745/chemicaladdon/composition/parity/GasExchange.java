package com.yu1745.chemicaladdon.composition.parity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Map;
import java.util.TreeMap;

import com.yu1745.chemengine.kernel.ChemState;
import com.yu1745.chemengine.kernel.Database;
import com.yu1745.chemengine.kernel.IPhreeqc;

public final class GasExchange {
	private static final double GAS_CONSTANT_L_ATM = 0.0820597;
	private static final Map<String, Database.Gas> GASES = Database.gases();

	private GasExchange() {}

	public record Result(KernelSolutionState liquid, Map<String, Integer> absorbedMb) {}

	public static boolean supported(String formula) {
		return formula != null && GASES.containsKey(formula);
	}

	public static double molarVolumeAtOneAtm(int temperatureC) {
		if (temperatureC <= -273) throw new IllegalArgumentException("Invalid gas temperature");
		return GAS_CONSTANT_L_ATM * (temperatureC + 273.15);
	}

	public static Result solve(IPhreeqc kernel, KernelSolutionState liquid, Map<String, Integer> gasMb,
			double volumeLitres, int temperatureC, int capMb) {
		Result unchanged = new Result(liquid, Map.of());
		if (capMb <= 0 || volumeLitres == 0) return unchanged;
		if (!(volumeLitres > 0) || !Double.isFinite(volumeLitres)) throw new IllegalArgumentException("Invalid gas volume");
		var inventory = new TreeMap<String, Integer>();
		gasMb.forEach((formula, amount) -> {
			if (amount < 0) throw new IllegalArgumentException("Negative gas inventory");
			if (supported(formula)) inventory.put(formula, amount);
		});
		if (inventory.isEmpty()) return unchanged;
		var actual = liquid.atTemperature(temperatureC);
		var contact = PhaseBridge.contact(PhaseBridge.initialMoles(actual), 0);
		String phases = contact.block();
		String shared = PhaseBridge.phasesBlock() + phases + IPhreeqc.runtimeKnobsInline()
			+ "USE solution 1\n" + (phases.isEmpty() ? "" : "USE equilibrium_phases 1\n");
		double atmPerMb = molarVolumeAtOneAtm(temperatureC) / (1000 * volumeLitres);
		StringBuilder gas = new StringBuilder("GAS_PHASE 1\n    -fixed_volume\n    -volume ")
			.append(volumeLitres).append("\n    -temperature ").append(temperatureC).append('\n');
		inventory.forEach((formula, amount) -> gas.append("    ").append(GASES.get(formula).phase())
			.append(' ').append(amount * atmPerMb).append('\n'));
		synchronized (kernel) {
			kernel.clearReactants();
			kernel.runRestored(actual.raw(), shared + gas + "USE gas_phase 1\nSAVE gas_phase 1\n");
			var remaining = kernel.dumpGasMoles(1);
			var demand = new TreeMap<String, Integer>();
			var totals = inventory.keySet().stream().anyMatch(formula -> GASES.get(formula).molecularPool() != null)
				? ChemState.fromDump(actual.raw()).totals() : Map.<String, Double>of();
			inventory.forEach((formula, offered) -> {
				double mol = remaining.getOrDefault(GASES.get(formula).phase(), Double.NaN);
				if (!(mol >= 0) || !Double.isFinite(mol)) throw new IllegalStateException("Invalid gas result for " + formula);
				int delta = Math.toIntExact(offered - Math.round(mol * 1000));
				String pool = GASES.get(formula).molecularPool();
				if (delta < 0 && pool != null) {
					int available = (int) Math.floor(totals.getOrDefault(pool, 0d) * 1000 + 1e-9);
					delta = Math.max(delta, -available);
				}
				if (delta != 0) demand.put(formula, delta);
			});
			limit(demand, capMb);
			if (demand.isEmpty()) return unchanged;
			int amount = Math.addExact(actual.referenceMb(), demand.values().stream().mapToInt(Integer::intValue).sum());
			if (amount <= 0) throw new IllegalStateException("Gas transfer would remove the last liquid volume");
			StringBuilder reaction = new StringBuilder("REACTION 1\n");
			var source = new TreeMap<String, Double>();
			demand.forEach((formula, transfer) -> GASES.get(formula).source().forEach((component, factor) ->
				source.merge(component, factor * transfer / 1000d, Double::sum)));
			source.forEach((component, mol) -> reaction.append("    ").append(component)
				.append(' ').append(mol).append('\n'));
			kernel.clearReactants();
			kernel.runRestored(actual.raw(), shared + reaction + "    1 mol\nSAVE solution 1\n"
				+ (phases.isEmpty() ? "" : "SAVE equilibrium_phases 1\n"));
			var solids = actual.solids();
			if (!phases.isEmpty()) {
				var terminal = kernel.dumpEquilibriumPhaseMoles(1);
				for (var phase : PhaseBridge.all()) {
					Double mol = terminal.get(phase.phaseName());
					if (mol == null || !Double.isFinite(mol) || mol < 0)
						throw new IllegalStateException("Invalid solid result for " + phase.phaseName());
				}
				solids = PhaseBridge.finalSolids(actual, contact.restore(terminal));
			}
			return new Result(new KernelSolutionState(kernel.runDump(1), amount, solids), Map.copyOf(demand));
		}
	}

	private static void limit(Map<String, Integer> demand, int capMb) {
		long total = demand.values().stream().mapToLong(amount -> Math.abs((long) amount)).sum();
		if (total <= capMb) return;
		var order = new ArrayList<>(demand.keySet());
		order.sort(Comparator.comparingLong((String formula) -> Math.abs((long) demand.get(formula)) * capMb % total).reversed());
		long allocated = demand.values().stream().mapToLong(amount -> Math.abs((long) amount) * capMb / total).sum();
		for (String formula : order) {
			int requested = demand.get(formula);
			long share = Math.abs((long) requested) * capMb / total;
			if (allocated < capMb) {
				share++;
				allocated++;
			}
			if (share == 0) demand.remove(formula);
			else demand.put(formula, Integer.signum(requested) * (int) share);
		}
	}
}
