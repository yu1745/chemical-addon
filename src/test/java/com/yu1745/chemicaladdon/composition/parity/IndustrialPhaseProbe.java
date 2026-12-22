package com.yu1745.chemicaladdon.composition.parity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;

import com.yu1745.chemicaladdon.composition.Species;
import com.yu1745.chemicaladdon.composition.SpeciesManager;
import com.yu1745.chemicaladdon.composition.parity.KernelSolutionState.SolidLocation;
import com.yu1745.chemicaladdon.composition.parity.KernelSolutionState.SolidPhase;
import com.yu1745.chemengine.kernel.Curation;
import com.yu1745.chemengine.kernel.Database;
import com.yu1745.chemengine.kernel.ElementInventory;
import com.yu1745.chemengine.kernel.IPhreeqc;

import net.minecraft.resources.ResourceLocation;

final class IndustrialPhaseProbe {
	private static final Set<String> SOLUBLE = Set.of("rock_salt", "potassium_chloride", "magnesium_chloride",
		"magnesium_sulfate", "copper_sulfate", "sodium_bicarbonate", "soda_ash", "natron", "calcium_chloride",
		"potassium_nitrate", "crude_niter", "plant_ash", "ammonium_chloride", "ammonium_sulfate",
		"ammonium_nitrate", "potassium_alum", "caustic_soda", "sodium_nitrate", "sodium_nitrite",
		"sodium_sulfite", "ferrous_sulfate", "ferric_chloride", "zinc_sulfate", "silver_nitrate");
	private static final Set<String> SPARINGLY_SOLUBLE = Set.of("limestone", "barium_sulfate", "barium_carbonate",
		"silver_chloride", "silver_carbonate", "copper_oxide", "bone_ash", "alumina", "calcium_fluoride",
		"sulfur", "manganese_dioxide", "copper_carbonate", "magnesium_carbonate");

	private final List<String> passed = new ArrayList<>();
	private final List<String> failed = new ArrayList<>();
	private int errors;

	static boolean run(IPhreeqc kernel, Path file) throws IOException {
		var probe = new IndustrialPhaseProbe();
		var phases = PhaseBridge.all().stream().sorted(Comparator.comparing(phase -> phase.species().toString())).toList();
		var gases = new TreeSet<>(Database.gases().keySet());
		for (var phase : phases)
			probe.test(phase.species() + " / " + phase.phaseName(), row -> row.solid(kernel, phase));
		for (String formula : gases) {
			boolean registered = SpeciesManager.all().stream().anyMatch(species ->
				species.phase() == Species.Phase.GAS && formula.equals(species.engineFormula()));
			probe.test(formula + "(g) " + (registered ? "内置气体" : "仅数据库"), row -> row.gas(kernel, formula));
		}
		var covered = new TreeSet<String>();
		phases.forEach(phase -> covered.add(phase.phaseName()));
		Database.gases().values().forEach(gas -> covered.add(gas.phase()));
		for (var phase : Curation.load().phases())
			if (!covered.contains(phase.name)) probe.failed.add("| " + phase.name + " | 策展相清单 | — | 未接入 |");
		String summary = "固相 %d 项，气体 %d 项。通过 %d 项，未通过 %d 项（含异常 %d 项）。"
			.formatted(phases.size(), gases.size(), probe.passed.size(), probe.failed.size(), probe.errors);
		String header = "\n\n| 物种 / 相 | 分类与判据 | 实测（mmol） | 问题 |\n|---|---|---|---|\n";
		Files.writeString(file, """
			# 工业相接触筛查

			每项独立使用 1 kg 纯水，25 °C。固相投 10 mmol，推进 1 s。易溶原相至少消耗 90%，难溶原相至少保留 90%，其余按表中判据。限速固相从同一库存续算至 60 s，再查原相继续消耗和累计元素收支。另列二次固相，原相消耗可包含相转化。

			气体在 1 L 顶空供给 100 mmol，再将所得液体接触 100 L 空顶空。两次均按整数 mmol 转移，强反应或强滞留气体允许零逸出。各步检查液体参考体积及收支。仅数据库表示没有对应的内置气态物种声明。

			水相按价态合并并展开伪元素，固相按物种化学式计量。核对全部固液元素，容差为 10⁻⁶ mmol 或相对 10⁻⁶ 中较大者。氢氧按原生总量扣除初始水，另容许 10⁻⁴ mmol 的溶剂舍入误差。筛查线不代表定量溶解度。

			""" + summary + "\n\n## 异常或不符" + header + String.join("\n", probe.failed)
			+ "\n\n## 通过" + header + String.join("\n", probe.passed) + "\n");
		System.out.println(summary + " " + file);
		return !phases.isEmpty() && !gases.isEmpty() && probe.failed.isEmpty();
	}

	private void test(String name, Consumer<Row> action) {
		var row = new Row();
		try {
			action.accept(row);
		} catch (RuntimeException exception) {
			errors++;
			row.issues.add(exception.toString().replaceAll("\\R", "<br>").replace('|', '/'));
		}
		var rows = row.issues.isEmpty() ? passed : failed;
		rows.add("| " + String.join(" | ", name, row.criteria, String.join("，", row.readings),
			String.join("，", row.issues)) + " |");
	}

	private static final class Row {
		private final List<String> readings = new ArrayList<>();
		private final List<String> issues = new ArrayList<>();
		private String criteria = "";

		void solid(IPhreeqc kernel, PhaseBridge.PhaseDef phase) {
			String id = phase.species().getPath();
			String formula = SpeciesManager.get(phase.species()).formula();
			readings.add(formula);
			boolean soluble = SOLUBLE.contains(id) || Set.of("quicklime", "slaked_lime", "gypsum").contains(id);
			boolean retained = SPARINGLY_SOLUBLE.contains(id) || id.endsWith("_hydroxide");
			criteria = soluble ? "原相消耗 ≥90%" : retained ? "难溶，保留 ≥90%" : "部分溶解，原相有消耗且有剩余";
			var water = KernelSolutionState.fromDeclaredFeed(kernel, 1, Map.of(), 1000);
			var feed = new SolidPhase(phase.species().toString(), 0.01, SolidLocation.SEDIMENT);
			var result = IndustrialReactionProbe.advance(kernel, water.withSolids(List.of(feed)), 1);
			double remaining = 0;
			for (var solid : result.solids()) {
				if (solid.speciesId().equals(feed.speciesId())) remaining += solid.mol() * 1000;
				else readings.add(solid.speciesId() + " " + fmt(solid.mol() * 1000));
			}
			readings.add("原相余 " + fmt(remaining));
			var dissolved = inventory(result.withSolids(List.of())).solutes();
			dissolved.forEach((element, amount) -> readings.add("水相 " + element + " " + fmt(amount)));
			if (soluble && dissolved.values().stream().noneMatch(amount -> amount >= 9))
				issues.add("无主要元素显著溶出");
			if (!(remaining >= 0 && remaining <= 10.00001 && (soluble ? remaining <= 1
					: retained ? remaining >= 9 : remaining > 0 && remaining < 10)))
				issues.add("原相余量不符");
			balance(water, result, formula, 10);
			if (SpeciesManager.get(phase.species()).dissolutionHalfLifeSeconds() > 0) {
				var later = IndustrialReactionProbe.advance(kernel, result, 59);
				double residual = PhaseBridge.initialMoles(later).getOrDefault(phase.phaseName(), 0d) * 1000;
				readings.add("60 s 原相余 " + fmt(residual));
				if (!(residual > 0 && residual < remaining)) issues.add("续算未继续部分转化");
				balance(water, later, formula, 10);
			}
		}

		void gas(IPhreeqc kernel, String formula) {
			boolean volatileGas = Set.of("CO2", "NH3", "CH4", "CO", "N2", "O2", "H2", "SO2").contains(formula);
			criteria = volatileGas ? "吸收、逸出均为正" : "吸收为正，允许滞留";
			var water = KernelSolutionState.fromDeclaredFeed(kernel, 1, Map.of(), 1000);
			var loaded = GasExchange.solve(kernel, water, Map.of(formula, 100), 1, 25, 10000);
			int absorbed = loaded.absorbedMb().getOrDefault(formula, 0);
			readings.add("吸收 " + absorbed);
			if (absorbed <= 0 || absorbed > 100 || loaded.liquid().referenceMb() != 1000 + absorbed)
				issues.add("吸收量或体积不符");
			balance(water, loaded.liquid(), formula, absorbed);
			var stripped = GasExchange.solve(kernel, loaded.liquid(), Map.of(formula, 0), 100, 25, 10000);
			int released = -stripped.absorbedMb().getOrDefault(formula, 0);
			readings.add("逸出 " + released);
			if (released < 0 || released > absorbed || volatileGas && released == 0
					|| stripped.liquid().referenceMb() != loaded.liquid().referenceMb() - released)
				issues.add("逸出量或体积不符");
			balance(loaded.liquid(), stripped.liquid(), formula, -released);
		}

		void balance(KernelSolutionState before, KernelSolutionState after, String formula, double delta) {
			var initial = new ElementInventory();
			initial.add(formula, delta);
			var expected = initial.all();
			var actual = inventory(after).all();
			inventory(before).all().forEach((element, amount) -> actual.merge(element, -amount, Double::sum));
			var elements = new TreeSet<>(expected.keySet());
			elements.addAll(actual.keySet());
			for (String element : elements) {
				double target = expected.getOrDefault(element, 0d);
				double measured = actual.getOrDefault(element, 0d);
				readings.add("Δ" + element + " " + fmt(measured));
				double absolute = element.equals("H") || element.equals("O") ? 1e-4 : 1e-6;
				if (!(Math.abs(measured - target) <= Math.max(absolute, Math.abs(target) * 1e-6)))
					issues.add(element + " 实测 " + fmt(measured) + "，应为 " + fmt(target));
			}
		}
	}

	private static ElementInventory inventory(KernelSolutionState state) {
		var inventory = new ElementInventory();
		inventory.addSolution(state.raw(), 1000);
		for (var solid : state.solids())
			inventory.add(SpeciesManager.get(ResourceLocation.tryParse(solid.speciesId())).formula(), solid.mol() * 1000);
		return inventory;
	}

	private static String fmt(double value) {
		return String.format(Locale.ROOT, "%.7g", value);
	}
}
