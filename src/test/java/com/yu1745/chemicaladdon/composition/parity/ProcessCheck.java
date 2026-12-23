package com.yu1745.chemicaladdon.composition.parity;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;

import com.google.gson.JsonParser;
import com.yu1745.chemengine.kernel.ChemState;
import com.yu1745.chemengine.kernel.Curation;
import com.yu1745.chemengine.kernel.ElementInventory;
import com.yu1745.chemengine.kernel.IPhreeqc;
import com.yu1745.chemicaladdon.composition.SpeciesManager;
import com.yu1745.chemicaladdon.composition.parity.KernelSolutionState.SolidLocation;
import com.yu1745.chemicaladdon.composition.parity.KernelSolutionState.SolidPhase;
import com.yu1745.chemicaladdon.reactor.MaterialUnits;

import net.minecraft.resources.ResourceLocation;

/**
 * Kernel-level acceptance of the processes in plans/processes.md: every route runs two
 * rounds on its real inventory and must close its element balance. No game is started.
 * Run with {@code ./gradlew processCheck}.
 */
public final class ProcessCheck {
	private static final Curation CURATION = Curation.load();
	private final IPhreeqc kernel;
	private final double waterWeight;
	private final ElementInventory fresh = new ElementInventory();
	private final ElementInventory discharged = new ElementInventory();
	private final List<String> stages = new ArrayList<>();
	private final List<String> failures = new ArrayList<>();
	private KernelSolutionState liquid;
	private int ammonia;
	private int carbonDioxide;
	private int cycle;
	private int steamBatches;

	private ProcessCheck(IPhreeqc kernel) {
		this.kernel = kernel;
		waterWeight = kernel.formulaWeight("H2O");
	}

	public static void main(String[] args) throws IOException {
		SpeciesManager.loadBuiltin();
		try (var kernel = IPhreeqc.create()) {
			boolean flows = run(kernel, Path.of("flows.md").toAbsolutePath());
			boolean recipes = RecipeBalanceCheck.run(kernel, Path.of("recipes.md").toAbsolutePath());
			if (!flows || !recipes) throw new IllegalStateException("Process check failed, see flows.md and recipes.md");
		}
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

	static boolean run(IPhreeqc kernel, Path file) throws IOException {
		var passed = new ArrayList<String>();
		var failed = new ArrayList<String>();
		record Route(String name, Consumer<ProcessCheck> run) {}
		for (var route : List.of(new Route("索尔维法", probe -> probe.soda(false)),
				new Route("侯氏制碱法", probe -> probe.soda(true)), new Route("食盐精炼", ProcessCheck::salt))) {
			var probe = new ProcessCheck(kernel);
			try {
				route.run.accept(probe);
			} catch (RuntimeException error) {
				error.printStackTrace();
				probe.failures.add("第 " + probe.cycle + " 轮未完成 " + error.toString().lines().findFirst().orElse("").replace('|', '/'));
			}
			var rows = probe.failures.isEmpty() ? passed : failed;
			rows.add("| " + route.name + " | " + String.join("<br>", probe.stages) + " | "
				+ (probe.failures.isEmpty() ? "两轮通过" : String.join("<br>", probe.failures)) + " |");
		}
		String header = "\n\n| 流程 | 分段实测（mol，另标单位除外） | 判定 |\n|---|---|---|\n";
		String summary = "多阶段流程符合 " + passed.size() + " 条，未通过 " + failed.size() + " 条。";
		Files.writeString(file, """
			# 多阶段工业流程

			每条独立运行两轮，轮内沿用原生母液和固相库存。回收气抵扣下轮新气。逐轮累计核对投料、出料及在制库存。氢氧另计每炉 0.5 mB 产水舍入容差。
			气液接触为有限顶空，固液平衡按 0.5 s 续算。理想固液分离，精盐另算夹液和洗涤。煅烧读内置整批配方，余料单列。未模拟设备吞吐、传热或长周期稳态。

			""" + summary + "\n\n## 符合" + header + String.join("\n", passed)
			+ "\n\n## 错误或未完成" + header + String.join("\n", failed) + "\n");
		System.out.println(summary + " " + file);
		return failed.isEmpty();
	}

	private void purify() {
		feed(2, Map.of("NaCl", 10.4, "CaCl2", .04, "MgCl2", .05, "KCl", .1));
		double calcium = dissolved("Ca");
		double magnesium = dissolved("Mg");
		liquid = liquid.reactDeclared(kernel, charge(Map.of("NaOH", .11, "Na2CO3", .044)));
		step(25);
		var sludge = filter();
		record("粗卤除杂 %s，滤液 Ca %.6f、Mg %.6f", describe(sludge), dissolved("Ca"), dissolved("Mg"));
		require(sludge.getOrDefault("CaCO3", 0d) >= .9 * calcium, "钙去除率低于 90%");
		require(sludge.getOrDefault("Mg(OH)2", 0d) >= .9 * magnesium, "镁去除率低于 90%");
		discard(sludge);
		liquid = liquid.reactDeclared(kernel, charge(Map.of("HCl", .018)));
		step(25);
		double ph = composition().ph();
		record("中和 pH %.3f", ph);
		require(ph >= 5 && ph <= 9, "中和后 pH 超出 5–9");
	}

	private void salt() {
		double previousPotassium = 0;
		for (cycle = 1; cycle <= 2; cycle++) {
			purify();
			liquid = liquid.evaporateWater(kernel, 1.2);
			discharged.add("H2O", 1200 / waterWeight);
			step(25);
			var crystals = liquid.solids();
			var split = liquid.withSolids(List.of()).removeProportionally(kernel, liquid.referenceMb() / 50);
			liquid = split.removed().withSolids(crystals);
			double entrained = dissolved("K");
			feed(.05, Map.of());
			step(25);
			var washed = filter();
			var rinse = liquid.removeProportionally(kernel, split.removed().referenceMb());
			liquid = rinse.removed();
			double retained = dissolved("K");
			discharged.addSolution(liquid.raw());
			discard(washed);
			liquid = KernelSolutionState.merge(kernel, List.of(split.remainder(), rinse.remainder()));
			double salt = washed.getOrDefault("NaCl", 0d);
			double potassium = dissolved("K");
			record("蒸发 1.2 kg，洗后晶体 %s，夹液 K %.6f → %.6f，回用母液 K %.6f",
				describe(washed), entrained, retained, potassium);
			require(salt >= 4 && pure(washed, salt), "洗后 NaCl 不足 4 mol 或固相摩尔占比低于 99%");
			require(retained < entrained && potassium > previousPotassium, "洗涤未降低夹液钾或母液钾未累积");
			previousPotassium = potassium;
			balance();
		}
	}

	private void soda(boolean hou) {
		for (cycle = 1; cycle <= 2; cycle++) {
			if (cycle == 2) {
				record("回用 NH₃ %.3f、CO₂ %.3f，母液氮 %.4f", ammonia / 1000d, carbonDioxide / 1000d, hou ? dissolved("N") : 0);
				require(carbonDioxide > 0 && (hou ? dissolved("N") > 0 : ammonia > 0), "缺少回用物料");
			}
			if (cycle == 1 || !hou) purify();
			int lime = 0;
			if (!hou) {
				fresh.add("CaCO3", 4);
				lime = kiln("limestone", "quicklime", 4);
			}
			int addAmmonia = Math.max(0, 8000 - ammonia - (int) Math.round(1000 * dissolved("N")));
			fresh.add("NH3", addAmmonia / 1000d);
			ammonia += addAmmonia;
			contact(25, 12, false);
			record("吸氨，新氨 %.3f，液氮 %.4f", addAmmonia / 1000d, dissolved("N"));
			require(dissolved("N") > 4, "氨盐水氮不足 4 mol");
			int addCarbon = Math.max(0, 8000 - carbonDioxide - (int) Math.round(1000 * dissolved("C")));
			fresh.add("CO2", addCarbon / 1000d);
			carbonDioxide += addCarbon;
			contact(25, 12, true);
			var cake = filter();
			double bicarbonate = cake.getOrDefault("NaHCO3", 0d);
			record("碳化，新 CO₂ %.3f，滤饼 %s，母液 N %.4f、Cl %.4f", addCarbon / 1000d, describe(cake), dissolved("N"), dissolved("Cl"));
			require(pure(cake, bicarbonate), "重碱固相摩尔占比低于 99%");
			cake.remove("NaHCO3");
			discard(cake);
			int ash = kiln("sodium_bicarbonate", "soda_ash", bicarbonate);
			require(ash > 0, "无整批纯碱产出");
			discharged.add(formula("chemicaladdon:soda_ash"), ash);
			if (hou) recoverAmmonium(bicarbonate);
			else recoverAmmonia(lime);
			balance();
			if (!hou) {
				discharged.addSolution(liquid.raw());
				liquid = null;
			}
		}
	}

	private void recoverAmmonium(double bicarbonate) {
		fresh.add("NH3", 2);
		ammonia += 2000;
		contact(25, 12, false);
		step(5);
		double cold = solid("NH4Cl");
		var coldMother = liquid;
		addSolid("rock_salt", bicarbonate);
		step(5);
		double soluble = Math.max(0, bicarbonate - solid("NaCl"));
		double salt = Math.floor(soluble * MaterialUnits.GRAINS_PER_ITEM) / MaterialUnits.GRAINS_PER_ITEM;
		liquid = coldMother;
		fresh.add("NaCl", salt);
		addSolid("rock_salt", salt);
		step(5);
		var cake = filter();
		double chloride = cake.getOrDefault("NH4Cl", 0d);
		record("补氨 2，5 °C 冷析 NH₄Cl %.4f，加盐 %.4f 后滤饼 %s，留母液 N %.4f", cold, salt, describe(cake), dissolved("N"));
		require(cold > 0 && salt > 0 && chloride > cold, "未观察到冷析和加盐增析两个阶段");
		require(chloride > 0.1 && pure(cake, chloride), "氯化铵不超过 0.1 mol 或固相摩尔占比低于 99%");
		discard(cake);
		step(25);
	}

	private void recoverAmmonia(int lime) {
		var mother = liquid;
		liquid = null;
		feed(.5, Map.of());
		addSolid("quicklime", lime);
		step(25);
		double slaked = solid("Ca(OH)2");
		require(slaked > .9 * lime, "石灰消化不足 90%");
		liquid = mother.addDeclaredFeed(kernel, liquid);
		step(95);
		int recovered = 0;
		for (int sweep = 0; sweep < 4; sweep++) {
			var result = GasExchange.solve(kernel, liquid, Map.of("NH3", 0, "CO2", 0), 120, 95, 10000);
			liquid = result.liquid();
			recovered -= result.absorbedMb().getOrDefault("NH3", 0);
			carbonDioxide -= result.absorbedMb().getOrDefault("CO2", 0);
		}
		ammonia += recovered;
		var residue = filter();
		record("消化 Ca(OH)₂ %.4f，回氨 %.3f，废液 Ca %.4f、Cl %.4f、N %.4f，固渣 %s",
			slaked, recovered / 1000d, dissolved("Ca"), dissolved("Cl"), dissolved("N"), describe(residue));
		discard(residue);
		require(recovered > 1000 && dissolved("Ca") > 1 && dissolved("Cl") >= 2 * dissolved("Ca"), "回氨或含氯化钙废液不足");
	}

	private int kiln(String input, String output, double available) {
		String path = "/data/chemicaladdon/recipes/calcination/" + input + ".json";
		try (var reader = new InputStreamReader(Objects.requireNonNull(getClass().getResourceAsStream(path)), StandardCharsets.UTF_8)) {
			var recipe = JsonParser.parseReader(reader).getAsJsonObject();
			var ingredients = recipe.getAsJsonArray("ingredients");
			for (var ingredient : ingredients)
				require(ingredient.getAsJsonObject().get("item").getAsString().equals("chemicaladdon:" + input), "炉料不匹配");
			int batches = (int) Math.floor(available / ingredients.size());
			double left = available - batches * ingredients.size();
			discharged.add(formula("chemicaladdon:" + input), left);
			int product = 0;
			int gas = 0;
			int water = 0;
			for (var entry : recipe.getAsJsonArray("results")) {
				var result = entry.getAsJsonObject();
				if (result.has("item") && result.get("item").getAsString().equals("chemicaladdon:" + output))
					product += batches * (result.has("count") ? result.get("count").getAsInt() : 1);
				else if (result.get("fluid").getAsString().equals("chemicaladdon:carbon_dioxide"))
					gas += batches * result.get("amount").getAsInt();
				else if (result.get("fluid").getAsString().equals("minecraft:water"))
					water += batches * result.get("amount").getAsInt();
				else throw new IllegalStateException("无法核算煅烧产物 " + result);
			}
			carbonDioxide += gas;
			discharged.add("H2O", water / waterWeight);
			if (water > 0) steamBatches += batches;
			record("煅烧 %s，余 %.4f，%s %d、CO₂ %.3f、水 %d mB", input, left, output, product, gas / 1000d, water);
			if (input.equals("sodium_bicarbonate"))
				require(product * 2 == batches * ingredients.size() && formula("chemicaladdon:" + output).equals("Na2CO3")
					&& gas == product * 1000 && Math.abs(water - product * waterWeight) <= product * .5,
					"重碱煅烧配方与 2 NaHCO₃ → Na₂CO₃ + CO₂ + H₂O 不符");
			return product;
		} catch (IOException error) {
			throw new IllegalStateException(path, error);
		}
	}

	private void contact(int temperature, double litres, boolean carbonate) {
		var gas = carbonate ? Map.of("NH3", ammonia, "CO2", carbonDioxide) : Map.of("NH3", ammonia);
		var result = GasExchange.solve(kernel, liquid, gas, litres, temperature, 20000);
		liquid = result.liquid();
		ammonia -= result.absorbedMb().getOrDefault("NH3", 0);
		carbonDioxide -= result.absorbedMb().getOrDefault("CO2", 0);
		step(temperature);
	}

	private Map<String, Double> charge(Map<String, Double> additions) {
		additions.forEach(fresh::add);
		return new TreeMap<>(additions);
	}

	private void feed(double water, Map<String, Double> additions) {
		fresh.add("H2O", water * 1000 / waterWeight);
		var stream = KernelSolutionState.fromDeclaredFeed(kernel, water, charge(additions), (int) Math.round(water * 1000));
		liquid = liquid == null ? stream : liquid.addDeclaredFeed(kernel, stream);
	}

	private void addSolid(String id, double mol) {
		var solids = new ArrayList<>(liquid.solids());
		solids.add(new SolidPhase("chemicaladdon:" + id, mol, SolidLocation.SEDIMENT));
		liquid = liquid.withSolids(solids);
	}

	private void step(int temperature) {
		liquid = advance(kernel, liquid.atTemperature(temperature), .5);
	}

	private ChemState composition() {
		return ChemState.fromDump(liquid.raw());
	}

	private double dissolved(String element) {
		return composition().totals().entrySet().stream()
			.filter(entry -> entry.getKey().equals(element) || entry.getKey().startsWith(element + "("))
			.mapToDouble(Map.Entry::getValue).sum();
	}

	private static String formula(String id) {
		return SpeciesManager.get(ResourceLocation.tryParse(id)).engineFormula();
	}

	private double solid(String formula) {
		return liquid.solids().stream().filter(phase -> formula(phase.speciesId()).equals(formula))
			.mapToDouble(SolidPhase::mol).sum();
	}

	private Map<String, Double> filter() {
		var cake = new TreeMap<String, Double>();
		for (var phase : liquid.solids()) cake.merge(formula(phase.speciesId()), phase.mol(), Double::sum);
		liquid = liquid.withSolids(List.of());
		return cake;
	}

	private static boolean pure(Map<String, Double> cake, double product) {
		return product > 0 && product >= .99 * cake.values().stream().mapToDouble(Double::doubleValue).sum();
	}

	private static String describe(Map<String, Double> cake) {
		return String.join("、", cake.entrySet().stream()
			.map(entry -> String.format(Locale.ROOT, "%s %.6g", entry.getKey(), entry.getValue())).toList());
	}

	private void discard(Map<String, Double> solids) {
		solids.forEach(discharged::add);
	}

	private void balance() {
		var stock = new ElementInventory();
		stock.addSolution(liquid.raw());
		for (var phase : liquid.solids()) stock.add(formula(phase.speciesId()), phase.mol());
		stock.add("NH3", ammonia / 1000d);
		stock.add("CO2", carbonDioxide / 1000d);
		var actual = stock.all();
		discharged.all().forEach((key, mol) -> actual.merge(key, mol, Double::sum));
		var expected = fresh.all();
		var elements = new TreeSet<>(expected.keySet());
		elements.addAll(actual.keySet());
		double maxError = 0;
		for (String element : elements) {
			double target = expected.getOrDefault(element, 0d);
			double error = actual.getOrDefault(element, 0d) - target;
			double tolerance = Math.max(1e-9, target * 1e-6);
			if (element.equals("H") || element.equals("O"))
				tolerance += steamBatches * (element.equals("H") ? 1 : .5) / waterWeight;
			else maxError = Math.max(maxError, Math.abs(error));
			require(Math.abs(error) <= tolerance, element + " 差额 " + error + " mol");
		}
		record("%s 累计差 H %.3g、O %.3g，其余最大绝对差 %.3g mol", elements,
			actual.get("H") - expected.get("H"), actual.get("O") - expected.get("O"), maxError);
	}

	private void record(String format, Object... values) {
		stages.add("第 " + cycle + " 轮 · " + String.format(Locale.ROOT, format, values));
	}

	private void require(boolean valid, String reason) {
		if (!valid) failures.add("第 " + cycle + " 轮 " + reason);
	}
}
