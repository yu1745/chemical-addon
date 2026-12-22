package com.yu1745.chemicaladdon.composition.parity;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.yu1745.chemengine.kernel.ChemState;
import com.yu1745.chemengine.kernel.Curation;
import com.yu1745.chemengine.kernel.IPhreeqc;
import com.yu1745.chemengine.kernel.KineticScenario;

final class IndustrialKineticsProbe {
	private record Trial(String name, String feed, double seconds, String ratios, double minimum) {}
	private record Result(boolean passed, String observation) {}

	private static final List<Trial> TRIALS = List.of(
		new Trial("Quench", "7 charge,Na 30,Hyp 10,Sul 10", 10, "Hyp -1 Sul -1 Cl 1 S 1", 1),
		new Trial("AcidActivatesBleach", "2,Na 10,Cl 20,Hyp 10", 100, "Hyp -1 Cl 1", 0.1),
		new Trial("SulAbsorb", "SO2", 0, "Sul 1", 49),
		new Trial("FerrousReducesNitrate", "7 charge,Na 20,Cl 20,Fe(+2) 10,Nitra 20", 1000, "Nitra -1 Nitri 1", 0.1),
		new Trial("HypOxidisesFerrous", "7 charge,Na 10,Cl 20,Fe(+2) 10,Hyp 10", 100, "Hyp -1 Cl 1", 0.1),
		new Trial("ChlorineAbsorbs", "Cl2", 0, "Hyp 1 Cl(-1) 1", 49),
		new Trial("HypDecay", "7,Na 10,Cl 10,Hyp 10", 1000, "Hyp -1 Cl 1", 0.01),
		new Trial("HypOxidisesIodide", "7 charge,Na 30,Cl 10,I 8,Hyp 20", 100, "Hyp -1 Cl 1", 0.1),
		new Trial("HypOxidisesSulfide", "7 charge,Na 30,Cl 10,Sulfide 5,Hyp 10", 10,
			"Hyp -1 Sulfide -1 Cl 1 Szero 1", 0.1),
		new Trial("HypDecayCatalysedByManganese", "7 charge,Na 15,Cl 14,Mn 1,Hyp 5", 80, "Hyp -1 Cl 1", 0.1),
		new Trial("SulOxidisesSlowly", "7 charge,Na 50,Cl 10,Sul 20", 1e6, "Sul -1 S 1", 0.01),
		new Trial("SulOxidisedByPermanganate", "2 charge,Na 20,K 1,Cl 100,Sul 10,Mnvii 1", 1,
			"Sul -5 Mnvii -2 S 5 Mn 2", 0.001),
		new Trial("HypOxidisesElementalSulfur", "9 charge,Na 20,Hyp 20,Szero 1", 1e6,
			"Hyp -3 Szero -1 Cl 3 S 1", 0.3),
		new Trial("SulOxidisedByPermanganateToManganeseDioxide", "10 charge,Na 20,K 1,Sul 10,Mnvii 1", 0.08,
			"Sul -3 Mnvii -2 S 3 Mn 2", 0.0001),
		new Trial("HypOxidisesNitrite", "7 charge,Na 20,Hyp 10,Nitri 10", 100,
			"Hyp -1 Nitri -1 Cl 1 Nitra 1", 1),
		new Trial("NitriteOxidisesFerrous", "7 charge,Na 20,Cl 20,Fe(+2) 10,Nitri 20", 2e4, "Nitri -1 N 1", 0.5),
		new Trial("NitriDisproportionates", "2,Na 10,Cl 10,Nitri 10", 200, "Nitri -2 N 2", 0.1),
		new Trial("NitriOxidisedByO2", "7 charge,Na 30,Cl 10,Nitri 20", 1e6, "Nitri -1 Nitra 1", 0.001)
	);

	static boolean run(IPhreeqc kernel, Path file) throws IOException {
		var correct = new ArrayList<String>();
		var errors = new ArrayList<String>();
		var seen = new HashSet<String>();
		for (var route : Curation.load().reactions()) {
			String name = route.name;
			String setup = "清单核对";
			String criterion = "通道唯一且有对应试验";
			try {
				if (!seen.add(name)) throw new IllegalStateException("重复通道");
				Trial trial = TRIALS.stream().filter(item -> item.name.equals(name)).findFirst()
					.orElseThrow(() -> new IllegalStateException("缺少试验"));
				boolean gas = trial.seconds == 0;
				if (!(gas ? "interface" : "bulk").equals(route.kind)
						|| gas && !trial.feed.equals(route.gasFormula)) {
					throw new IllegalStateException("类型或气体与试验不符");
				}
				setup = gas ? trial.feed + " 50 mB + NaOH 100 mmol，12 L 气室"
					: "pH " + trial.feed + "，" + trial.seconds + " s" + (air(name) ? "，空气平衡" : "");
				criterion = trial.ratios + (gas ? "，吸收量 ≥ " : "，首项消耗 > ") + trial.minimum;
				Result result = gas ? exchange(kernel, trial) : bulk(trial);
				(result.passed ? correct : errors).add(row(name, setup, criterion, result.observation));
			} catch (RuntimeException | AssertionError failure) {
				errors.add(row(name, setup, criterion, failure.toString()));
			}
		}
		for (Trial trial : TRIALS) {
			if (!seen.contains(trial.name)) errors.add(row(trial.name, "清单核对", "通道存在", "清单缺失"));
		}
		String header = "\n\n| 通道 | 条件 | 判据 | 观测 |\n|---|---|---|---|\n";
		Files.createDirectories(file.toAbsolutePath().getParent());
		Files.writeString(file, "# 工业动力学逐项测试\n\n25 °C，1 kg 水，投料和变化量以 mmol 计。"
			+ "液相仅启用指定通道，报告相对无动力学基线的变化，按独立有符号计量比核对（相对误差 ≤ 1%）。"
			+ "空气平衡采用 O₂(g) log₁₀ p = −0.68。界面走 GasExchange，吸收不超过供气，各产物与吸收量相差 ≤ 0.01 mmol。\n\n"
			+ "## 正确（" + correct.size() + "）" + header + String.join("", correct)
			+ "\n## 错误（" + errors.size() + "）" + header + String.join("", errors));
		System.out.println("动力学与界面通过 " + correct.size() + " 项，未通过 " + errors.size() + " 项。 " + file);
		return errors.isEmpty();
	}

	private static boolean air(String name) {
		return name.equals("SulOxidisesSlowly") || name.equals("NitriOxidisedByO2");
	}

	private static Result bulk(Trial trial) {
		String solution = "SOLUTION 1\n temp 25\n units mmol/kgw\n pe 4\n pH " + trial.feed.replace(",", "\n ") + "\n";
		String phases = air(trial.name) ? "EQUILIBRIUM_PHASES 1\n O2(g) -0.68 1\n" : "";
		String output = "SELECTED_OUTPUT 1\n -time true\n -water true\n -high_precision true\n"
			+ " -totals Hyp Sul Cl S Nitra Nitri Sulfide Szero Mnvii Mn N\n";
		var before = KineticScenario.baseline(solution, output, phases);
		var after = KineticScenario.lastRow(KineticScenario.active(solution, Set.of(trial.name), output, phases, trial.seconds));
		String[] terms = trial.ratios.split(" ");
		var readings = new ArrayList<String>();
		double extent = 0;
		boolean passed = true;
		for (int index = 0; index < terms.length; index += 2) {
			String pool = terms[index];
			double factor = Double.parseDouble(terms[index + 1]);
			double delta = 1000 * (KineticScenario.mol(after, pool) - KineticScenario.mol(before, pool));
			readings.add(String.format(Locale.ROOT, "Δ%s %+.7g", pool, delta));
			if (index == 0) {
				extent = delta / factor;
				passed = -delta > trial.minimum;
			}
			double expected = factor * extent;
			passed &= Double.isFinite(delta) && Math.abs(delta - expected) <= 0.01 * Math.abs(expected);
		}
		return new Result(passed, String.join("，", readings));
	}

	private static Result exchange(IPhreeqc kernel, Trial trial) {
		var liquid = KernelSolutionState.fromDeclaredFeed(kernel, 1, Map.of("NaOH", 0.1), 1000);
		var result = GasExchange.solve(kernel, liquid, Map.of(trial.feed, 50), 12, 25, 10000);
		int uptake = result.absorbedMb().getOrDefault(trial.feed, 0);
		var totals = ChemState.fromDump(result.liquid().raw()).totals();
		boolean passed = uptake >= trial.minimum && uptake <= 50;
		StringBuilder readings = new StringBuilder("吸收 " + uptake);
		String[] terms = trial.ratios.split(" ");
		for (int index = 0; index < terms.length; index += 2) {
			String pool = terms[index];
			double amount = totals.getOrDefault(pool, 0d) * 1000;
			readings.append(String.format(Locale.ROOT, "，%s %.7g", pool, amount));
			passed &= Math.abs(amount - uptake) <= 0.01;
		}
		return new Result(passed, readings.toString());
	}

	private static String row(String name, String setup, String criterion, String observation) {
		return "| " + name + " | " + setup + " | " + criterion + " | "
			+ observation.replace("|", "\\|").replaceAll("\\R", " ") + " |\n";
	}
}
