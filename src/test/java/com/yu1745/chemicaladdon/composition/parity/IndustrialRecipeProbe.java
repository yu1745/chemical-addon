package com.yu1745.chemicaladdon.composition.parity;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yu1745.chemicaladdon.composition.SpeciesManager;
import com.yu1745.chemicaladdon.recipe.CalcinationRecipe;
import com.yu1745.chemicaladdon.recipe.SolutionIngredient;
import com.yu1745.chemengine.kernel.ElementInventory;
import com.yu1745.chemengine.kernel.IPhreeqc;

import net.minecraft.resources.ResourceLocation;

final class IndustrialRecipeProbe {
	private static final String HEADER = "\n\n| 配方 | 整批投入 | 整批产出 | 核算 |\n|---|---|---|---|\n";
	private static final Map<String, String> ABSTRACT = Map.of(
		"minecraft:logs", "原木组成未定义",
		"minecraft:paper", "纸张组成未定义",
		"minecraft:bone_block", "骨块组成未定义",
		"minecraft:coal", "煤的组成未定义",
		"chemicaladdon:coke", "焦炭组成未定义",
		"create:crushed_raw_iron", "碎铁矿组成未定义");

	private final double waterWeight;
	private final List<String> inputs = new ArrayList<>();
	private final List<String> outputs = new ArrayList<>();
	private final List<String> limits = new ArrayList<>();
	private final ElementInventory balance = new ElementInventory();
	private int waterEntries;

	private IndustrialRecipeProbe(double waterWeight) {
		this.waterWeight = waterWeight;
	}

	static boolean run(IPhreeqc kernel, Path file) throws IOException {
		double waterWeight = kernel.formulaWeight("H2O");
		var passed = new ArrayList<String>();
		var failed = new ArrayList<String>();
		var partial = new ArrayList<String>();
		for (String type : List.of("chemical_reaction", "calcination")) {
			var resource = IndustrialRecipeProbe.class.getResource("/data/chemicaladdon/recipes/" + type);
			if (resource == null || !"file".equals(resource.getProtocol())) {
				failed.add("| " + type + " | — | — | 缺少可遍历的展开资源目录 |");
				continue;
			}
			Path root = Path.of(URI.create(resource.toExternalForm()));
			try (var paths = Files.walk(root)) {
				var recipes = paths.filter(path -> path.toString().endsWith(".json")).sorted().toList();
				if (recipes.isEmpty()) failed.add("| " + type + " | — | — | 无配方 |");
				for (Path path : recipes) {
					String name = type + "/" + root.relativize(path);
					var batch = new IndustrialRecipeProbe(waterWeight);
					try (var reader = Files.newBufferedReader(path)) {
						var recipe = JsonParser.parseReader(reader).getAsJsonObject();
						if (!("chemicaladdon:" + type).equals(recipe.get("type").getAsString()))
							throw new IllegalArgumentException("配方类型不符");
						batch.read(recipe, "ingredients", false);
						if (type.equals("calcination")) {
							int oxygen = CalcinationRecipe.readAmbientOxygenMb(recipe);
							if (oxygen > 0) {
								batch.inputs.add("环境空气 O₂ × " + oxygen + " mB");
								batch.balance.add("O2", -oxygen / 1000d);
							}
						}
						batch.read(recipe, "solutions", false);
						batch.read(recipe, "results", true);
						batch.read(recipe, "solutionOutputs", true);
						if (batch.inputs.isEmpty() || batch.outputs.isEmpty())
							throw new IllegalArgumentException("整批缺少进料或出料");
						var delta = batch.delta();
						if (!batch.limits.isEmpty()) {
							partial.add(batch.row(name, String.join("，", batch.limits) + "。已知部分差额 " + delta));
						} else if (!delta.isEmpty()) {
							failed.add(batch.row(name, "元素差额 " + delta));
						} else {
							passed.add(batch.row(name, "元素守恒"));
						}
					} catch (RuntimeException | IOException error) {
						failed.add(batch.row(name, error.toString().replace('|', '/').replace('\n', ' ')));
					}
				}
			}
		}
		String summary = "整批元素守恒 " + passed.size() + " 条，游戏抽象或开放边界 " + partial.size()
			+ " 条，错项或未完成 " + failed.size() + " 条。";
		Files.writeString(file, """
			# 内置工业配方静态核算

			逐条结算一次声明的完整批次。未启动设备，未预测反应、收率或可运行性。内核仅提供水的摩尔质量。
			可识别固体按每件 1 mol，气体按 1000 mB/mol，水按 1 g/mB，每条水流允许半 mB 舍入。
			溶液按离子 mB 除以每式离子数再除以 1000 换算 mol。输入仅扣中性溶质，输出另计配水。元素差额为产出减投入（mol）。
			炉内氧化若未声明供氧，氧缺口仍列为错项。所有元素按化学式展开。
			炉盖集气，炉底独立进风，仅计声明的净耗氧量，惰性气体随尾气排出。黄铁矿按 FeS₂ + 2.75 O₂ → 0.5 Fe₂O₃ + 2 SO₂ 设计供氧，碎铁矿组成未知，仍只列已知差额。
			正值表示净产出，负值表示净消耗。

			""" + summary + "\n\n## 错项或未完成" + HEADER + String.join("\n", failed)
			+ "\n\n## 游戏抽象或开放边界" + HEADER + String.join("\n", partial)
			+ "\n\n## 守恒" + HEADER + String.join("\n", passed) + "\n");
		System.out.println(summary + " " + file);
		return failed.isEmpty();
	}

	private void read(JsonObject recipe, String field, boolean output) {
		if (!recipe.has(field)) return;
		var entries = output ? outputs : inputs;
		int sign = output ? 1 : -1;
		for (var element : recipe.getAsJsonArray(field)) {
			var entry = element.getAsJsonObject();
			if (entry.has("chance") && entry.get("chance").getAsDouble() != 1)
				throw new IllegalArgumentException("概率产物无法确定整批数量 " + entry);
			if (field.equals("solutions") || field.equals("solutionOutputs")) {
				var solution = SolutionIngredient.fromJson(entry);
				var species = SpeciesManager.get(solution.speciesId());
				if (species == null || !species.isSolution() || species.ionCount() <= 0 || solution.amount() <= 0)
					throw new IllegalArgumentException("无效溶液 " + entry);
				double mol = solution.amount() / 1000d / species.ionCount();
				entries.add(solution.speciesId() + " " + solution.amount() + " 离子 mB (" + mol + " mol)");
				balance.add(species.engineFormula(), sign * mol);
				if (output) {
					double concentration = solution.targetConcentration();
					long water = Math.round(solution.amount() / concentration);
					if (!(concentration > 0) || !Double.isFinite(concentration) || water <= 0)
						throw new IllegalArgumentException("无效配水量 " + entry);
					entries.add("配水 " + water + " mB");
					water(water);
				}
				continue;
			}
			boolean fluid = entry.has("fluid");
			String key = fluid ? "fluid" : entry.has("tag") ? "tag" : "item";
			String id = entry.get(key).getAsString();
			int amount = fluid ? entry.get("amount").getAsBigDecimal().intValueExact()
				: entry.has("count") ? entry.get("count").getAsBigDecimal().intValueExact() : 1;
			if (amount <= 0) throw new IllegalArgumentException("非正数量 " + entry);
			entries.add((key.equals("tag") ? "#" : "") + id + " × " + amount + (fluid ? " mB" : " 件"));
			if (ABSTRACT.containsKey(id)) {
				limits.add(ABSTRACT.get(id));
			} else if (id.equals("minecraft:water") && fluid) {
				water(sign * amount);
			} else {
				String formula = switch (id) {
					case "chemicaladdon:pyrite" -> "FeS2";
					case "forge:ingots/copper" -> "Cu";
					default -> {
						var species = SpeciesManager.get(ResourceLocation.tryParse(id));
						if (species == null) throw new IllegalArgumentException("未知物料 " + id);
						yield species.engineFormula();
					}
				};
				balance.add(formula, sign * amount / (fluid ? 1000d : 1d));
			}
		}
	}

	private void water(long amount) {
		waterEntries++;
		balance.add("H2O", amount / waterWeight);
	}

	private Map<String, Double> delta() {
		var delta = balance.all();
		double tolerance = waterEntries * .5 / waterWeight;
		if (Math.abs(delta.getOrDefault("H", 0d)) <= 2 * tolerance) delta.remove("H");
		if (Math.abs(delta.getOrDefault("O", 0d)) <= tolerance) delta.remove("O");
		delta.values().removeIf(value -> Math.abs(value) < 1e-9);
		delta.replaceAll((element, value) -> Math.round(value * 1e6) / 1e6);
		return delta;
	}

	private String row(String name, String result) {
		return "| " + name + " | " + String.join("<br>", inputs) + " | " + String.join("<br>", outputs)
			+ " | " + result + " |";
	}
}
