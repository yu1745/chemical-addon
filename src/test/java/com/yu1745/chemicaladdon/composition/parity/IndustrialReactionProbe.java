package com.yu1745.chemicaladdon.composition.parity;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.MathContext;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

import com.yu1745.chemengine.kernel.ChemState;
import com.yu1745.chemengine.kernel.ChemicalBasis;
import com.yu1745.chemengine.kernel.Curation;
import com.yu1745.chemengine.kernel.IPhreeqc;
import com.yu1745.chemicaladdon.composition.SpeciesManager;
import com.yu1745.chemicaladdon.composition.parity.KernelSolutionState.SolidLocation;
import com.yu1745.chemicaladdon.composition.parity.KernelSolutionState.SolidPhase;

public final class IndustrialReactionProbe {
	private static final Curation CURATION = Curation.load();
	private static final ChemicalBasis BASIS = ChemicalBasis.loadDefault();
	private final IPhreeqc kernel;
	private final List<String> passed = new ArrayList<>();
	private final List<String> failed = new ArrayList<>();
	private int errors;

	private IndustrialReactionProbe(IPhreeqc kernel) {
		this.kernel = kernel;
	}

	public static void main(String[] args) throws IOException {
		long start = System.nanoTime();
		SpeciesManager.loadBuiltin();
		try (var kernel = IPhreeqc.create()) {
			var probe = new IndustrialReactionProbe(kernel);
			var groups = List.of("units", "flows", "chains", "kinetics", "phases", "aqueous", "pools", "recipes");
			var selected = args.length == 0 ? groups : List.of(args);
			if (!groups.containsAll(selected)) throw new IllegalArgumentException("Expected groups from " + groups);
			var mismatches = new ArrayList<String>();
			if (selected.contains("units")) {
				probe.run();
				probe.report(Path.of("results.md").toAbsolutePath(), "工业水相单元反应筛查");
				if (!probe.failed.isEmpty()) mismatches.add("results.md");
			}
			if (selected.contains("flows") && !IndustrialProcessProbe.run(kernel, Path.of("flows.md").toAbsolutePath()))
				mismatches.add("flows.md");
			if (selected.contains("chains")) {
				var chains = new IndustrialReactionProbe(kernel);
				chains.chains();
				chains.report(Path.of("chains.md").toAbsolutePath(), "连续反应与分离");
				if (!chains.failed.isEmpty()) mismatches.add("chains.md");
			}
			if (selected.contains("kinetics") && !IndustrialKineticsProbe.run(kernel, Path.of("kinetics.md").toAbsolutePath()))
				mismatches.add("kinetics.md");
			if (selected.contains("phases") && !IndustrialPhaseProbe.run(kernel, Path.of("phases.md").toAbsolutePath()))
				mismatches.add("phases.md");
			if (selected.contains("aqueous")) {
				var aqueous = new IndustrialReactionProbe(kernel);
				aqueous.equilibria();
				aqueous.report(Path.of("aqueous.md").toAbsolutePath(), "物种文件的水相与两性平衡");
				if (!aqueous.failed.isEmpty()) mismatches.add("aqueous.md");
			}
			if (selected.contains("pools")) {
				var pools = new IndustrialReactionProbe(kernel);
				pools.speciation();
				pools.report(Path.of("pools.md").toAbsolutePath(), "介稳池初始水相分配");
				if (!pools.failed.isEmpty()) mismatches.add("pools.md");
			}
			if (selected.contains("recipes") && !IndustrialRecipeProbe.run(kernel, Path.of("recipes.md").toAbsolutePath()))
				mismatches.add("recipes.md");
			System.out.printf(Locale.ROOT, "Probe time %.3f s%n", (System.nanoTime() - start) / 1e9);
			if (!mismatches.isEmpty()) throw new IllegalStateException("Industrial mismatch, see " + mismatches);
		}
	}

	private void speciation() {
		Map<String, Map<String, Number>> feeds = new LinkedHashMap<>();
		for (String gas : List.of("CH4", "CO", "N2", "H2")) feeds.put(BASIS.internalFormula(gas), Map.of(gas, 10));
		feeds.putAll(Map.of(
			"Scn", Map.of("KSCN", 10, "FeCl3", 1, "HCl", 100),
			"Hyp", Map.of("NaOCl", 10, "CaCl2", 10, "HCl", 5),
			"Sul", Map.of("Na2SO3", 10, "HCl", 10),
			"Nitra", Map.of("HNO3", 10),
			"Nitri", Map.of("NaNO2", 10, "HCl", 5),
			"Mnvii", Map.of("KMnO4", 10),
			"Sulfide", Map.of("Na2S", 10, "HCl", 15),
			"Szero", Map.of("S", 10)));
		for (var pool : CURATION.pseudoElements()) {
			var names = new ArrayList<>(pool.species.stream().map(species -> species.equation.split("=")[1].trim()).toList());
			if (pool.element.equals("Scn")) names.add(BASIS.nativeIon("[FeSCN]+2"));
			test(pool.label, String.join("、", names), feeds.getOrDefault(pool.element, Map.of()), batch -> {
				if (pool.element.equals("Scn")) batch.step(.5);
				var amounts = EngineBridge.derive(kernel, batch.state, names).aqueousMol();
				double sum = 0;
				for (String name : names) {
					double amount = amounts.get(name) * 1000;
					batch.check(name, amount, 1e-14, 10.00001);
					sum += name.equals("Szero8") ? 8 * amount : amount;
				}
				batch.balance(pool.element, 10, sum);
			});
		}
	}

	private void equilibria() {
		for (var reaction : SpeciesManager.allEquilibria()) {
			if (reaction.solid() != null && reaction.left().size() == 1 && PhaseBridge.has(reaction.solid())) continue;
			String equation = reaction.toString();
			switch (reaction.right().get(0).key()) {
				case "NH4+1" -> hydrolysis(equation, "NH3", "NH4+", 10, 13);
				case "chemicaladdon:ammonia" -> hydrolysis(equation, "NH4Cl", "NH3", 4, 6);
				case "HCO3-1" -> hydrolysis(equation, "Na2CO3", "HCO3-", 10, 13);
				case "chemicaladdon:carbon_dioxide" -> hydrolysis(equation, "NaHCO3", "CO2", 7, 10);
				case "[Al(OH)4]-1" -> test("两性氢氧化铝", equation, Map.of("NaOH", 100), batch -> {
					batch.solidFeed("aluminium_hydroxide", 10);
					batch.step(.5);
					batch.check("Al(OH)₄⁻", batch.aqueous("Al(OH)4-"), 5, 10.001);
					batch.balance("铝", 10, batch.total("Al") + batch.solid("aluminium_hydroxide"));
				});
				case "[Cu(NH3)4]+2" -> complex(equation, "CuSO4", "Cu(NH3)4+2");
				case "[Zn(NH3)4]+2" -> complex(equation, "ZnSO4", "Zn(NH3)4+2");
				case "[Ag(NH3)2]+1" -> complex(equation, "AgNO3", "Ag(NH3)2+");
				case "[FeSCN]+2" -> test("硫氰酸铁络合", equation, Map.of("FeCl3", 1, "KSCN", 20, "HCl", 100),
					batch -> {
						batch.step(.5);
						batch.check("FeSCN²⁺", batch.aqueous(BASIS.nativeIon("[FeSCN]+2")), .01, 1.001);
					});
				default -> failed.add("| 缺少对应用例 | " + equation + " | — | — | 未覆盖 |");
			}
		}
	}

	private void hydrolysis(String equation, String solute, String target, double minPh, double maxPh) {
		test(solute + " 水解或电离", equation, Map.of(solute, 100), batch -> {
			batch.step(.5);
			batch.check("pH", batch.ph(), minPh, maxPh);
			batch.check(target, batch.aqueous(target), 1e-5, 99.999);
		});
	}

	private void complex(String equation, String salt, String target) {
		test(salt + " 氨络合", equation, Map.of(salt, 1, "NH3", 500, "NH4Cl", 100), batch -> {
			batch.step(.5);
			batch.check(target, batch.aqueous(target), .1, 1.001);
		});
	}

	private void chains() {
		test("酸吸收与铜盐结晶", "SO₃ → H₂SO₄ → CuSO₄ → CuSO₄·5H₂O↓", Map.of(), batch -> {
			double absorbed = batch.gas("SO3", 1050);
			batch.check("吸收 SO₃", absorbed, 1000, 1050);
			batch.solidFeed("copper_oxide", 1000);
			batch.step(.5);
			batch.check("浸出铜", batch.total("Cu"), 950, 1000.01);
			batch.evaporate(.6);
			batch.step(.5);
			double crystals = batch.solid("copper_sulfate");
			batch.check("胆矾", crystals, 100, 1000);
			batch.balance("铜", 1000, crystals + batch.solid("copper_oxide") + batch.total("Cu"));
			batch.balance("硫", absorbed, crystals + batch.total("S"));
		});
		test("漂白液储存后脱氯", "Cl₂ → ClO⁻ → 储存 → SO₃²⁻ 脱氯 → SO₄²⁻", Map.of("NaOH", 120), batch -> {
			double absorbed = batch.gas("Cl2", 50);
			batch.step(1200);
			batch.check("存放后有效氯", batch.total("Hyp"), 45, 50.01);
			batch.add("Na2SO3", 55);
			batch.step(300);
			batch.check("脱氯后有效氯", batch.total("Hyp"), 0, .05);
			batch.check("硫酸盐", batch.total("S(6)"), 44, 55.01);
			batch.balance("氯", 2 * absorbed, batch.total("Cl") + batch.total("Hyp"));
			batch.balance("硫", 55, batch.total("S") + batch.total("Sul"));
		});
		test("石灰乳碳化与过碳化", "CaO → Ca(OH)₂ → CaCO₃↓ → Ca²⁺ + HCO₃⁻", Map.of(), batch -> {
			batch.solidFeed("quicklime", 50);
			batch.step(.5);
			batch.check("消化后熟石灰", batch.solid("slaked_lime"), 10, 50);
			double first = batch.gas("CO2", 50);
			double chalk = batch.solid("limestone");
			batch.check("首次碳化 CaCO₃", chalk, 45, 50.01);
			double second = batch.gas("CO2", 1000);
			batch.check("过碳化回溶", chalk - batch.solid("limestone"), 1, chalk);
			batch.balance("钙", 50, batch.total("Ca") + batch.solid("limestone") + batch.solid("slaked_lime"));
			batch.balance("碳", first + second, batch.total("C") + batch.solid("limestone"));
		});
		test("含铜锌废水分段沉淀", "Cu²⁺、Zn²⁺ → 首次加碱过滤 → 滤液补碱除锌", Map.of("CuSO4", 10, "ZnSO4", 10), batch -> {
			batch.add("NaOH", 20);
			batch.step(.5);
			double copper = batch.solid("copper_hydroxide") + batch.solid("copper_oxide");
			double zinc = batch.solid("zinc_hydroxide");
			batch.check("首段固相铜", copper, 8, 10.001);
			batch.check("首段夹锌", zinc, 0, 2);
			batch.inputs.add("移除全部首段固体");
			batch.state = batch.state.withSolids(List.of());
			batch.add("NaOH", 20);
			batch.step(.5);
			batch.check("次段氢氧化锌", batch.solid("zinc_hydroxide"), 8, 10.001);
			batch.balance("锌", 10, zinc + batch.total("Zn") + batch.solid("zinc_hydroxide"));
			batch.balance("铜", 10, copper + batch.total("Cu") + batch.solid("copper_hydroxide") + batch.solid("copper_oxide"));
		});
	}

	private void run() {
		test("酸碱废水中和", "HCl + NaOH → NaCl + H₂O", Map.of("HCl", 100, "NaOH", 100), batch -> {
			batch.step(0.5);
			batch.check("pH", batch.ph(), 6.5, 7.5);
			batch.balance("Na", 100, batch.total("Na"));
			batch.balance("Cl⁻", 100, batch.total("Cl(-1)"));
		});
		test("硫酸铵吸收液", "H₂SO₄ + 2NH₃ → (NH₄)₂SO₄", Map.of("H2SO4", 50), batch -> {
			double uptake = batch.gas("NH3", 100);
			batch.check("吸收", uptake, 95, 100);
			batch.check("NH₄⁺", batch.aqueous("NH4+"), 80, 100.01);
			batch.balance("氨氮", uptake, batch.total("N(-3)"));
			batch.balance("硫酸盐", 50, batch.total("S(6)"));
		});
		test("碱液捕碳", "CO₂ + 2NaOH → Na₂CO₃ + H₂O", Map.of("NaOH", 120), batch -> {
			double uptake = batch.gas("CO2", 50);
			batch.check("吸收", uptake, 48, 50);
			batch.check("游离 CO₃²⁻", batch.aqueous("CO3-2"), 25, 50.01);
			batch.balance("碳", uptake, batch.total("C(4)"));
		});
		test("碳酸氢盐酸解", "NaHCO₃ + HCl → NaCl + CO₂↑ + H₂O",
			Map.of("NaHCO3", 100, "HCl", 110), batch -> {
				double released = -batch.gas("CO2", 0);
				batch.check("逸出", released, 70, 100);
				batch.balance("碳", 100, released + batch.total("C(4)"));
			});
		test("轻质碳酸钙", "Ca(OH)₂ + CO₂ → CaCO₃↓ + H₂O", Map.of(), batch -> {
			batch.solidFeed("slaked_lime", 60);
			double uptake = batch.gas("CO2", 50);
			double calcite = batch.solid("limestone");
			batch.check("CaCO₃", calcite, 47, 50.01);
			batch.balance("碳", uptake, calcite + batch.total("C(4)"));
			batch.balance("钙", 60, calcite + batch.total("Ca") + batch.solid("slaked_lime"));
		});
		test("石灰石再矿化", "CaCO₃ + CO₂ + H₂O ⇌ Ca²⁺ + 2HCO₃⁻", Map.of(), batch -> {
			batch.solidFeed("limestone", 5);
			double uptake = batch.gas("CO2", 300);
			double calcium = batch.total("Ca");
			batch.check("溶出钙", calcium, 2, 5.01);
			batch.check("HCO₃⁻", batch.aqueous("HCO3-"), 1.5 * calcium, 2.1 * calcium);
			batch.balance("碳", 5 + uptake, batch.total("C(4)") + batch.solid("limestone"));
		});
		test("氨碱法碳化", "NaCl + NH₃ + CO₂ + H₂O → NaHCO₃↓ + NH₄Cl",
			Map.of("NaCl", 5000, "NH3", 2000), batch -> {
				double uptake = batch.gas("CO2", 2000);
				double product = batch.solid("sodium_bicarbonate");
				batch.check("NaHCO₃", product, 500, 2000);
				batch.check("NH₄⁺", batch.aqueous("NH4+"), 500, 2000.01);
				batch.balance("碳", uptake, batch.total("C(4)") + product + batch.solid("soda_ash") + batch.solid("natron"));
			});
		test("氨碱法回氨", "2NH₄Cl + Ca(OH)₂ → CaCl₂ + 2NH₃↑ + 2H₂O",
			Map.of("NH4Cl", 500), batch -> {
				batch.solidFeed("slaked_lime", 250);
				batch.temperature = 95;
				double released = -batch.gas("NH3", 0);
				batch.check("逸出", released, 1, 500);
				batch.check("溶液钙", batch.total("Ca"), 200, 250.01);
				batch.balance("氨氮", 500, batch.total("N(-3)") + released);
			});
		test("石灰乳脱硫", "Ca(OH)₂ + SO₂ → CaSO₃↓ + H₂O", Map.of(), batch -> {
			batch.solidFeed("slaked_lime", 60);
			double uptake = batch.gas("SO2", 50);
			double product = batch.solid("calcium_sulfite");
			batch.check("CaSO₃", product, 45, 50.01);
			batch.balance("四价硫", uptake, product + batch.total("Sul"));
		});
		test("酸酐水合", "SO₃ + H₂O → H₂SO₄", Map.of(), batch -> {
			double uptake = batch.gas("SO3", 50);
			batch.check("吸收", uptake, 49, 50);
			batch.check("pH", batch.ph(), 0.8, 1.7);
			batch.balance("六价硫", uptake, batch.total("S(6)"));
		});
		test("漂白液生成与保留", "Cl₂ + 2NaOH → NaClO + NaCl + H₂O", Map.of("NaOH", 100), batch -> {
			double uptake = batch.gas("Cl2", 50);
			double initial = batch.total("Hyp");
			batch.check("初始有效氯", initial, 49, 50.01);
			batch.balance("初始氯离子", initial, batch.total("Cl(-1)"));
			double previous = initial;
			for (double elapsed : new double[] {0.5, 60, 1200}) {
				batch.step(elapsed - batch.seconds);
				double retained = batch.total("Hyp");
				batch.check(format(elapsed) + " s 有效氯", retained, 0.9 * initial, initial);
				if (!(retained < previous)) batch.failures.add(format(elapsed) + " s 有效氯未递减");
				batch.balance("氯", 2 * uptake, retained + batch.total("Cl"));
				previous = retained;
			}
		});
		test("废水快速脱氯", "ClO⁻ + SO₃²⁻ → Cl⁻ + SO₄²⁻", Map.of("NaOCl", 0.1, "Na2SO3", 0.2), batch -> {
			batch.step(300);
			batch.check("残余有效氯", batch.total("Hyp"), 0, 0.01);
			batch.check("生成硫酸盐", batch.total("S(6)"), 0.09, 0.1001);
			batch.balance("硫", 0.2, batch.total("Sul") + batch.total("S"));
			batch.balance("氯", 0.1, batch.total("Hyp") + batch.total("Cl"));
		});
		precipitate("纯碱软化", "Ca²⁺ + CO₃²⁻ → CaCO₃↓", Map.of("CaCl2", 20, "Na2CO3", 20),
			"Ca", 20, "limestone", null);
		precipitate("卤水除镁", "Mg²⁺ + 2OH⁻ → Mg(OH)₂↓", Map.of("MgCl2", 20, "NaOH", 40),
			"Mg", 20, "magnesium_hydroxide", null);
		precipitate("硫酸根除钡", "Ba²⁺ + SO₄²⁻ → BaSO₄↓", Map.of("BaCl2", 10, "Na2SO4", 10),
			"Ba", 10, "barium_sulfate", null);
		precipitate("氯化沉银", "Ag⁺ + Cl⁻ → AgCl↓", Map.of("AgNO3", 10, "NaCl", 10),
			"Ag", 10, "silver_chloride", null);
		precipitate("中和除铁", "Fe³⁺ + 3OH⁻ → Fe(OH)₃↓", Map.of("FeCl3", 10, "NaOH", 30),
			"Fe", 10, "iron_hydroxide", null);
		precipitate("废水除锌", "Zn²⁺ + 2OH⁻ → Zn(OH)₂↓", Map.of("ZnSO4", 10, "NaOH", 20),
			"Zn", 10, "zinc_hydroxide", null);
		precipitate("电镀废水除镍", "Ni²⁺ + 2OH⁻ → Ni(OH)₂↓", Map.of("NiCl2", 10, "NaOH", 20),
			"Ni", 10, "nickel_hydroxide", "Ni(OH)2(s)");
		test("钙盐除氟", "Ca²⁺ + 2F⁻ → CaF₂↓", Map.of("NaF", 20, "CaCl2", 10), batch -> {
			batch.step(0.5);
			double fluoride = batch.total("F");
			double product = batch.solid("calcium_fluoride", "Fluorite");
			batch.check("CaF₂", product, 9, 10.001);
			batch.check("液相氟", fluoride, 0, 2);
			batch.balance("氟", 20, 2 * product + fluoride);
			batch.balance("钙", 10, product + batch.total("Ca"));
			if (!batch.failures.isEmpty()) batch.compare("Fluorite");
		});
		precipitate("无氧沉亚铁", "Fe²⁺ + 2OH⁻ → Fe(OH)₂↓", Map.of("FeCl2", 10, "NaOH", 20),
			"Fe", 10, "ferrous_hydroxide", "Fe(OH)2(cr)");
		test("酸浸氧化铜", "CuO + H₂SO₄ → CuSO₄ + H₂O", Map.of("H2SO4", 60), batch -> {
			batch.solidFeed("copper_oxide", 50);
			batch.step(0.5);
			batch.check("溶出二价铜", batch.total("Cu(2)"), 49, 50.01);
			batch.balance("铜", 50, batch.total("Cu") + batch.solid("copper_oxide"));
		});
		test("二水石膏结晶", "Ca²⁺ + SO₄²⁻ + 2H₂O → CaSO₄·2H₂O↓",
			Map.of("CaCl2", 100, "Na2SO4", 100), batch -> {
				batch.step(0.5);
				double gypsum = batch.solid("gypsum");
				batch.check("石膏", gypsum, 30, 100);
				batch.balance("钙", 100, gypsum + batch.total("Ca"));
				batch.hydration(gypsum, 2, 1);
			});
		test("卤水蒸发制盐", "Na⁺ + Cl⁻ → NaCl↓", Map.of("NaCl", 5000), batch -> {
			batch.evaporate(0.5);
			batch.step(0.5);
			double salt = batch.solid("rock_salt");
			batch.check("岩盐", salt, 1000, 3000);
			batch.saturation("Na", 6.1537);
			batch.balance("钠", 5000, salt + batch.total("Na"));
			batch.balance("氯", 5000, salt + batch.total("Cl"));
		});
		test("胆矾结晶", "Cu²⁺ + SO₄²⁻ + 5H₂O → CuSO₄·5H₂O↓", Map.of("CuSO4", 1000), batch -> {
			batch.evaporate(0.6);
			batch.step(0.5);
			double crystals = batch.solid("copper_sulfate");
			batch.check("胆矾", crystals, 50, 1000);
			batch.balance("铜", 1000, crystals + batch.total("Cu"));
			batch.hydration(crystals, 5, 0.4);
			batch.saturation("Cu", 1.3900);
		});
	}

	private void precipitate(String name, String equation, Map<String, Number> feed, String element,
			double amount, String solid, String referencePhase) {
		test(name, equation, feed, batch -> {
			batch.step(0.5);
			double product = batch.solid(solid, referencePhase);
			double dissolved = batch.total(element);
			batch.check("目标沉淀", product, amount * 0.9, amount + 0.001);
			batch.check("液相 " + element, dissolved, 0, amount * 0.1);
			double other = 0;
			if (element.equals("Fe")) {
				String otherPhase = solid.equals("iron_hydroxide") ? "ferrous_hydroxide" : "iron_hydroxide";
				other = batch.solid(otherPhase);
				if (other > 0.001) batch.readings.add((otherPhase.equals("iron_hydroxide") ? "Fe(OH)₃ " : "Fe(OH)₂ ") + format(other));
			}
			batch.balance(element, amount, product + dissolved + other);
			if (referencePhase != null && !batch.failures.isEmpty()) batch.compare(referencePhase);
		});
	}

	private void test(String name, String equation, Map<String, Number> feed, Consumer<Batch> scenario) {
		var batch = new Batch();
		var declared = new TreeMap<String, Double>();
		new TreeMap<>(feed).forEach((formula, mmol) -> {
			declared.put(formula, mmol.doubleValue() / 1000);
			batch.inputs.add(formula + " " + mmol);
		});
		try {
			batch.initial = batch.state = KernelSolutionState.fromDeclaredFeed(kernel, 1, declared, 1000);
			scenario.accept(batch);
			if (batch.readings.isEmpty()) throw new IllegalStateException("无观测");
		} catch (RuntimeException exception) {
			errors++;
			exception.printStackTrace();
			batch.failures.add("未完成 " + exception.toString().lines().limit(2)
				.reduce("", (text, line) -> text + " " + line).replace('|', '/'));
		}
		var rows = batch.failures.isEmpty() ? passed : failed;
		rows.add("| " + String.join(" | ", name, equation, String.join("，", batch.inputs),
			String.join("，", batch.readings), String.join("，", batch.failures.isEmpty() ? batch.criteria : batch.failures)) + " |");
	}

	static KernelSolutionState advance(IPhreeqc kernel, KernelSolutionState state, double duration) {
		var feed = new EngineBridge.Feed();
		feed.totals.putAll(ChemState.fromDump(state.raw()).totals());
		feed.phaseInitial.putAll(PhaseBridge.initialMoles(state));
		kernel.clearReactants();
		var result = kernel.runRestored(state.raw(), feed.restoredScriptWithKinetics(CURATION, null, null, duration));
		var last = result.row(result.rowCount() - 1);
		var phases = new LinkedHashMap<String, Double>();
		for (var phase : PhaseBridge.all()) phases.put(phase.phaseName(), last.d(phase.phaseName()));
		return new KernelSolutionState(kernel.runDump(1), state.referenceMb(), PhaseBridge.finalSolids(state, phases));
	}

	private final class Batch {
		private final List<String> inputs = new ArrayList<>();
		private final List<String> readings = new ArrayList<>();
		private final List<String> criteria = new ArrayList<>();
		private final List<String> failures = new ArrayList<>();
		private KernelSolutionState initial;
		private KernelSolutionState state;
		private int temperature = 25;
		private double seconds;

		void add(String formula, int mmol) {
			inputs.add("追加 " + formula + " " + mmol);
			state = state.reactDeclared(kernel, Map.of(formula, mmol / 1000d));
		}

		void solidFeed(String id, int mmol) {
			inputs.add(id + "(s) " + mmol);
			var solids = new ArrayList<>(state.solids());
			solids.add(new SolidPhase("chemicaladdon:" + id, mmol / 1000d, SolidLocation.SEDIMENT));
			state = state.withSolids(solids);
		}

		double gas(String formula, int mmol) {
			inputs.add(formula + "(g) " + mmol + " @" + temperature + "°C");
			var result = GasExchange.solve(kernel, state, Map.of(formula, mmol), 12, temperature, 10000);
			state = result.liquid();
			return result.absorbedMb().getOrDefault(formula, 0);
		}

		void evaporate(double kg) {
			inputs.add("移除水 " + kg + " kg");
			state = state.evaporateWater(kernel, kg);
		}

		void step(double duration) {
			seconds += duration;
			inputs.add("至 " + format(seconds) + " s");
			state = advance(kernel, state, duration);
		}

		void compare(String phase) {
			if (PhaseBridge.all().stream().noneMatch(def -> def.phaseName().equalsIgnoreCase(phase)))
				readings.add("运行时未启用 " + phase);
			kernel.clearReactants();
			kernel.runRestored(initial.raw(), "EQUILIBRIUM_PHASES 1\n    " + phase + " 0 0\n"
				+ IPhreeqc.runtimeKnobsInline() + "USE solution 1\nUSE equilibrium_phases 1\nSAVE equilibrium_phases 1\n");
			double product = kernel.dumpEquilibriumPhaseMoles(1).get(phase) * 1000;
			readings.add("仅启用 " + phase + " 对照 " + format(product));
		}

		double ph() {
			return ChemState.fromDump(state.raw()).ph();
		}

		double aqueous(String species) {
			return EngineBridge.derive(kernel, state, List.of(species)).aqueousMol().get(species) * 1000;
		}

		double total(String key) {
			return ChemState.fromDump(state.raw()).totals().entrySet().stream()
				.filter(entry -> entry.getKey().equals(key) || entry.getKey().startsWith(key + "("))
				.mapToDouble(Map.Entry::getValue).sum() * 1000;
		}

		double solid(String id) {
			return state.solids().stream().filter(phase -> phase.speciesId().equals("chemicaladdon:" + id))
				.mapToDouble(SolidPhase::mol).sum() * 1000;
		}

		double solid(String id, String referencePhase) {
			if (referencePhase == null) return solid(id);
			return PhaseBridge.all().stream().filter(def -> def.phaseName().equalsIgnoreCase(referencePhase))
				.findFirst().map(def -> PhaseBridge.initialMoles(state).getOrDefault(def.phaseName(), 0d) * 1000)
				.orElseGet(() -> solid(id));
		}

		void saturation(String element, double reference) {
			double molality = total(element) / 1000 / ChemState.fromDump(state.raw()).kgw();
			check("饱和母液 mol/kg", molality, reference * 0.9, reference * 1.1);
		}

		void hydration(double crystals, int expected, double solventKg) {
			double water = solventKg - ChemState.fromDump(state.raw()).kgw();
			double ratio = water * 1e6 / kernel.formulaWeight("H2O") / crystals;
			check("每式量结晶水", ratio, expected - 0.1, expected + 0.1);
		}

		void balance(String key, double expected, double actual) {
			double tolerance = Math.max(1e-6, expected * 1e-6);
			if (!(Math.abs(actual - expected) <= tolerance))
				failures.add(key + "账不平 " + format(actual) + " / " + format(expected));
		}

		void check(String key, double actual, double low, double high) {
			readings.add(key + " " + format(actual));
			String range = key + " " + format(low) + "–" + format(high);
			criteria.add(range);
			if (!(actual >= low && actual <= high)) failures.add(range);
		}
	}

	private static String format(double value) {
		if (!Double.isFinite(value)) return Double.toString(value);
		return BigDecimal.valueOf(value).round(MathContext.DECIMAL32).stripTrailingZeros().toPlainString();
	}

	private void report(Path file, String title) throws IOException {
		String summary = "符合 " + passed.size() + " 项，未通过 " + failed.size() + " 项，其中未完成 " + errors + " 项。";
		String header = "\n\n| 单元 | 目标反应 | 进料与操作 | 实测 | 判据%s |\n|---|---|---|---|---|\n";
		Files.writeString(file, "# " + title + "\n" + """

			各行独立进料。同一行连续使用上一步库存。另见 [两轮流程](flows.md)、[连续反应](chains.md)、[动力学](kinetics.md)、[相接触](phases.md)、[水相平衡](aqueous.md)、[介稳池](pools.md) 和 [配方核算](recipes.md)。

			运行 `./gradlew --offline industrialReactions`。每例初始水 1 kg，默认 25 °C，量为 mmol。气体单次接触 12 L 有限顶空，转移上限 10000 mmol，初始气量 0 表示测逸出。仅标时间的步骤推进动力学，连续采样从上一步存档续算。

			判据用于筛查反应方向、主要产物、选定元素收支和时间尺度。数值区间是本夹具的工程筛查线，不能代替实测收率或寿命。元素账允许相对误差 10⁻⁶ 或绝对误差 10⁻⁶ mmol，取较大者。结晶水由溶剂净减少量估算。单相对照从同一初态另算，只允许指定数据库矿物析出，不参与分类。

			""" + summary + "\n\n## 正确" + header.formatted("") + String.join("\n", passed)
			+ "\n\n## 错误或未完成" + header.formatted("（仅列未满足项）") + String.join("\n", failed) + "\n");
		System.out.println(summary + " " + file);
	}
}
