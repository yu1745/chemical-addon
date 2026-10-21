package com.yu1745.chemicaladdon.reactor;

import java.util.ArrayList;

import javax.annotation.Nullable;

import com.yu1745.chemicaladdon.composition.Chemistry;
import com.yu1745.chemicaladdon.composition.Solution;
import com.yu1745.chemicaladdon.composition.Species;
import com.yu1745.chemicaladdon.composition.SpeciesManager;
import com.yu1745.chemicaladdon.fluid.Mixture;
import com.yu1745.chemicaladdon.fluid.Miscibility;
import com.yu1745.chemicaladdon.fluid.Temperature;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * 内核主循环后的游戏物理层。水相只以 {@code KernelSolutionState} 的 PHREEQC
 * RAW 为权威；本类只提交明确的原生事务，绝不从显示 NBT 重建化学状态。
 *
 * <ul>
 *   <li><b>固体投料和晶种</b>：仅映射到 {@code PhaseBridge} 的物品进入真实
 *       固相 ledger，下一内核步决定溶解或析出；湿饼同时合并其 RAW 母液。</li>
 *   <li><b>开口蒸发</b>：以原生 H2O REACTION 撤水，按真实水质量计算潜热冷却，
 *       蒸出量经 {@code ventedQuanta} 交给冷凝器。</li>
 *   <li><b>气液传质</b>：气体以声明中性式进入原生 REACTION，按物种
 *       {@code gasSolubility} 限制每拍转移量。</li>
 * </ul>
 *
 * <p>mB 只表示 Forge 的运输体积；RAW 的 {@code referenceMb} 使抽样按比例
 * 缩放。pH、络合和相平衡均由内核处理，本类不直接修改其派生显示域。
 */
public final class PhysicalSteps {

	private PhysicalSteps() {}

	/** Gases with a {@code <formula>(g)} phase (sit.dat, plus NH3 below). */
	private static final java.util.Set<String> GAS_PHASES =
		java.util.Set.of("CO2", "NH3", "SO2", "SO3", "Cl2", "H2", "O2", "H2S", "HCl");
	/**
	 * Phases sit.dat lacks for gases the game uses: NH3 (phreeqc.dat values) and
	 * SO3, which hydrates to sulfuric acid (log K and ΔH from standard formation
	 * data: ΔG° -136.3 kJ, ΔH° -227.8 kJ).
	 */
	private static final String EXTRA_GAS_PHASES = "PHASES\nNH3(g)\n    NH3 = NH3\n    log_k 1.770\n    delta_h -34.18 kJ\n"
		+ "SO3(g)\n    SO3 + H2O = SO4-2 + 2 H+\n    log_k 23.9\n    delta_h -227.8 kJ\n";

	/**
	 * Gas fluid released when a dissolved gas comes out of solution. H2 and O2 are
	 * left out: offering redox gas phases to every solution sends PHREEQC through
	 * every convergence combination.
	 */
	private static final java.util.Map<String, java.util.function.Supplier<net.minecraft.world.level.material.Fluid>> GAS_FLUIDS =
		java.util.Map.of(
			"CO2", () -> com.yu1745.chemicaladdon.registry.AllFluids.CARBON_DIOXIDE.get().getSource(),
			"NH3", () -> com.yu1745.chemicaladdon.registry.AllFluids.AMMONIA.get().getSource(),
			"SO2", () -> com.yu1745.chemicaladdon.registry.AllFluids.SULFUR_DIOXIDE.get().getSource(),
			"Cl2", () -> com.yu1745.chemicaladdon.registry.AllFluids.CHLORINE.get().getSource());

	/**
	 * Dissolved gas above saturation at 1 atm (after heating, or from a reaction
	 * such as acid on carbonate) leaves the liquid as gas, at most {@code capMb}
	 * per step; the volume is swapped one-for-one like absorption.
	 */
	private static void degas(ReactorTank tank, int capMb, int temperatureC) {
		FluidStack liquid = tank.getFluids().stream().filter(Mixture::isMixture).findFirst().orElse(null);
		var state = liquid == null ? null : Mixture.engineSolution(liquid);
		if (state == null || capMb <= 0) return;
		try {
			var q = com.yu1745.chemicaladdon.composition.parity.Kernel.get();
			synchronized (q) {
				var actual = state.scale(q, liquid.getAmount());
				java.util.Map<String, Integer> out = supersaturatedMb(q, actual, capMb, temperatureC);
				int total = out.values().stream().mapToInt(Integer::intValue).sum();
				if (total <= 0 || total >= liquid.getAmount()) return;
				java.util.Map<String, Double> removed = new java.util.LinkedHashMap<>();
				out.forEach((formula, mb) -> removed.put(formula, mb / 1000d));
				var next = actual.removeDeclaredFeed(q, removed);
				next = new com.yu1745.chemicaladdon.composition.parity.KernelSolutionState(
					next.raw(), liquid.getAmount() - total, next.solids());
				liquid.shrink(total);
				Mixture.setEngineSolution(liquid, next);
				int temperature = Temperature.get(liquid);
				out.forEach((formula, mb) -> {
					FluidStack gas = new FluidStack(GAS_FLUIDS.get(formula).get(), mb);
					Temperature.set(gas, temperature);
					tank.fill(gas, net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
				});
			}
		} catch (RuntimeException ex) {
			com.yu1745.chemicaladdon.ChemicalAddon.LOGGER.warn("Native degassing rejected: {}", ex.getMessage());
		}
	}

	static java.util.Map<String, Integer> supersaturatedMb(com.yu1745.chemengine.kernel.IPhreeqc q,
			com.yu1745.chemicaladdon.composition.parity.KernelSolutionState actual, int capMb) {
		return supersaturatedMb(q, actual, capMb, 25);
	}

	/** Water vapour pressure (atm, Antoine, 1–100 °C). */
	static double waterVapourAtm(double tempC) {
		double t = Math.max(1, Math.min(100, tempC));
		return Math.pow(10, 8.07131 - 1730.63 / (233.426 + t)) / 760.0;
	}

	/**
	 * Dissolved gas (mB, 1 mB = 1 mmol) above saturation, per formula, together at most
	 * {@code capMb}. The head space is at 1 atm, of which water vapour takes its share,
	 * so a gas leaves once its partial pressure exceeds 1 atm minus the vapour pressure:
	 * near the boil a hot liquor gives up its ammonia (the ammonia still).
	 */
	static java.util.Map<String, Integer> supersaturatedMb(com.yu1745.chemengine.kernel.IPhreeqc q,
			com.yu1745.chemicaladdon.composition.parity.KernelSolutionState actual, int capMb, int temperatureC) {
		double partialAtm = Math.max(0.02, 1.0 - waterVapourAtm(temperatureC));
		String si = String.format(java.util.Locale.ROOT, "%.4f", Math.log10(partialAtm));
		StringBuilder eq = new StringBuilder("EQUILIBRIUM_PHASES 1\n");
		java.util.List<String> formulas = new java.util.ArrayList<>(GAS_FLUIDS.keySet());
		java.util.Collections.sort(formulas);
		for (String f : formulas) {
			eq.append("    ").append(f).append("(g) ").append(si).append(" 0\n");
		}
		q.clearReactants();
		q.runRestored(actual.raw(), EXTRA_GAS_PHASES + eq
			+ com.yu1745.chemengine.kernel.IPhreeqc.runtimeKnobsInline()
			+ "USE solution 1\nUSE equilibrium_phases 1\nSAVE equilibrium_phases 1\n");
		java.util.Map<String, Double> moles = q.dumpEquilibriumPhaseMoles(1);
		java.util.Map<String, Integer> out = new java.util.LinkedHashMap<>();
		int left = capMb;
		for (String f : formulas) {
			int mb = (int) Math.floor(moles.getOrDefault(f + "(g)", 0d) * 1000d + 1e-9);
			mb = Math.min(mb, left);
			if (mb > 0) {
				out.put(f, mb);
				left -= mb;
			}
		}
		return out;
	}

	/**
	 * How much of {@code offeredMb} (1 mB = 1 mmol) the liquid would dissolve in
	 * equilibrium with the pure gas at 1 atm; 0 when the database has no such gas
	 * phase (an unsupported gas never disappears into the liquid).
	 */
	static int dissolvableMb(com.yu1745.chemengine.kernel.IPhreeqc q,
			com.yu1745.chemicaladdon.composition.parity.KernelSolutionState actual, String formula, int offeredMb) {
		return dissolvableMb(q, actual, formula, offeredMb, 25);
	}

	/** As above, against the gas's share of the 1 atm head space at {@code temperatureC} (see {@link #supersaturatedMb}). */
	static int dissolvableMb(com.yu1745.chemengine.kernel.IPhreeqc q,
			com.yu1745.chemicaladdon.composition.parity.KernelSolutionState actual, String formula, int offeredMb,
			int temperatureC) {
		if (offeredMb <= 0 || !GAS_PHASES.contains(formula)) return 0;
		String phase = formula + "(g)";
		double offered = offeredMb / 1000d;
		String si = String.format(java.util.Locale.ROOT, "%.4f",
			Math.log10(Math.max(0.02, 1.0 - waterVapourAtm(temperatureC))));
		q.clearReactants();
		q.runRestored(actual.raw(), EXTRA_GAS_PHASES
			+ "EQUILIBRIUM_PHASES 1\n    " + phase + " " + si + " " + offered + "\n"
			+ com.yu1745.chemengine.kernel.IPhreeqc.runtimeKnobsInline()
			+ "USE solution 1\nUSE equilibrium_phases 1\nSAVE equilibrium_phases 1\n");
		double left = q.dumpEquilibriumPhaseMoles(1).getOrDefault(phase, offered);
		return (int) Math.floor(Math.max(0, offered - left) * 1000d + 1e-9);
	}

	/**
	 * 一步物理拍（内核步进与写回<b>之后</b>调用）。每项成功操作安装一个新的
	 * 不可变 RAW state；无操作时不会改罐内容。
	 *
	 * <p>沸腾蒸发量由釜的热平衡（{@code VesselThermal}）决定，潜热已在那里扣除。
	 *
	 * @param ventedQuanta 蒸汽上报（quanta 单位；null = 上层不关心）
	 * @param temperature  本拍釜温（蒸发判据 + 写回温度）
	 */
	public static void apply(ReactorTank tank, boolean openVessel, @Nullable IItemHandler items,
			double stirring, @Nullable long[] ventedQuanta, int temperature) {
		apply(tank, openVessel, items, stirring, ventedQuanta, temperature,
			openVessel && temperature >= RulesEngine.WATER_BOILING_C ? RulesEngine.EVAPORATION_RATE_MB : 0,
			gasTransferCapMb(stirring, 0));
	}

	/**
	 * Boil or sun off up to {@code mb} of water from the vessel's mixture as one
	 * native transaction; whatever saturates on the way crystallises into the
	 * solid ledger. Returns the mB actually removed (0 on a rejected solve).
	 */
	public static int evaporate(ReactorTank tank, int mb) {
		if (mb <= 0) return 0;
		FluidStack stack = tank.getFluids().stream().filter(Mixture::isMixture).findFirst().orElse(null);
		if (stack == null) return 0;
		var state = Mixture.engineSolution(stack);
		if (state == null) return 0;
		int ventedMb = Math.min(mb, stack.getAmount() - 1);
		RuntimeException last = null;
		// very concentrated brines (bittern) may not converge in one big step; halve until it does
		for (; ventedMb >= 1; ventedMb /= 2) {
			try {
				var q = com.yu1745.chemicaladdon.composition.parity.Kernel.get();
				synchronized (q) {
					var actual = state.scale(q, stack.getAmount());
					var solved = actual.evaporateWater(q, ventedMb / 1000d);
					var next = new com.yu1745.chemicaladdon.composition.parity.KernelSolutionState(
						solved.raw(), stack.getAmount() - ventedMb, solved.solids());
					stack.setAmount(stack.getAmount() - ventedMb);
					Mixture.setEngineSolution(stack, next);
					return ventedMb;
				}
			} catch (RuntimeException ex) {
				last = ex;
			}
		}
		if (last != null) {
			com.yu1745.chemicaladdon.ChemicalAddon.LOGGER.warn("Native evaporation rejected: {}", last.getMessage());
		}
		return 0;
	}

	/** Equipment limit on gas absorbed per step (mB): surface contact, multiplied by stirring and each bubbling distributor. */
	public static int gasTransferCapMb(double stirring, int distributors) {
		return (int) Math.round(GAS_SURFACE_MB_PER_STEP * Math.max(1.0, stirring) * (1 + GAS_DISTRIBUTOR_FACTOR * distributors));
	}

	/** Gas absorbed per step through the liquid surface alone (mB). */
	public static final int GAS_SURFACE_MB_PER_STEP = 5;
	/** Each distributor bubbling gas through the liquid adds this many times the surface rate. */
	public static final int GAS_DISTRIBUTOR_FACTOR = 4;
	/** Share of the undissolved gas an open vessel loses to the air each step. */
	public static final double OPEN_GAS_LOSS_PER_STEP = 0.25;

	/**
	 * @param boilOffMb water to boil off this step, decided by the vessel's heat
	 *                  balance ({@link com.yu1745.chemicaladdon.vessel.VesselThermal}),
	 *                  which already paid the latent heat
	 */
	public static void apply(ReactorTank tank, boolean openVessel, @Nullable IItemHandler items,
			double stirring, @Nullable long[] ventedQuanta, int temperature, int boilOffMb) {
		apply(tank, openVessel, items, stirring, ventedQuanta, temperature, boilOffMb, gasTransferCapMb(stirring, 0));
	}

	/**
	 * @param gasCapMb equipment limit on gas absorbed per step ({@link #gasTransferCapMb});
	 *                 how much the liquid would take at all is the native equilibrium at 1 atm
	 */
	public static void apply(ReactorTank tank, boolean openVessel, @Nullable IItemHandler items,
			double stirring, @Nullable long[] ventedQuanta, int temperature, int boilOffMb, int gasCapMb) {
		apply(tank, openVessel, items, stirring, ventedQuanta, temperature, boilOffMb, gasCapMb, null);
	}

	/**
	 * Heat released when a gas dissolves (J per mol, positive = warms the liquid).
	 * SO3 hydrating to sulfuric acid is the big one: a bucket's worth heats a
	 * bucket of water by over 50 °C (plans/near-term.md L2 放热控制).
	 */
	public static final java.util.Map<String, Double> ABSORPTION_HEAT_J_PER_MOL = java.util.Map.of(
		"SO3", 227_800.0, "NH3", 34_180.0, "SO2", 26_000.0, "CO2", 19_400.0, "Cl2", 23_000.0, "HCl", 74_800.0);

	/** Heat released when a fed solid reacts with the water (J per mol): slaking quicklime is the classic one. */
	public static final java.util.Map<String, Double> SOLID_FEED_HEAT_J_PER_MOL = java.util.Map.of(
		"chemicaladdon:quicklime", 65_200.0);

	/** @param heatJ receives the heat of gas absorption this step (J); null = caller ignores it */
	public static void apply(ReactorTank tank, boolean openVessel, @Nullable IItemHandler items,
			double stirring, @Nullable long[] ventedQuanta, int temperature, int boilOffMb, int gasCapMb,
			@Nullable double[] heatJ) {
		boolean rawlessMixture = tank.getFluids().stream()
			.anyMatch(stack -> Mixture.isMixture(stack) && Mixture.engineSolution(stack) == null);
		if (rawlessMixture) {
			// There is intentionally no compatibility chemistry. A malformed
			// mixture is rejected rather than reconstructed from its display tags.
			com.yu1745.chemicaladdon.ChemicalAddon.LOGGER.error(
				"Rejected PhysicalSteps invocation containing a raw-less mixture");
			return;
		}
		// Empty vessels and gas/oil-only contents have no aqueous physical step.
		if (!tank.containsEngineBackedMixture()) return;
		// Every physical mutation below is a native transaction or a solid-ledger
		// update; no display-domain chemistry is reconstructed here.
			if (boilOffMb > 0) {
				int ventedMb = evaporate(tank, boilOffMb);
				if (ventedQuanta != null) ventedQuanta[0] += (long) ventedMb * Chemistry.QUANTA_PER_MB;
			}
			// Gas injection is also an explicit native REACTION.  A failed model or
			// native solve leaves the gas stack untouched, so an unsupported gas can
			// never disappear into a fake dissolved display value.
			for (FluidStack gas : tank.getFluids()) {
				if (!Miscibility.isGas(gas) || gas.isEmpty()) continue;
				ResourceLocation id = ForgeRegistries.FLUIDS.getKey(gas.getFluid());
				Species species = id == null ? null : SpeciesManager.get(id);
				if (species == null || species.engineFormula() == null || species.engineFormula().isBlank()) continue;
				FluidStack liquid = tank.getFluids().stream().filter(Mixture::isMixture).findFirst().orElse(null);
				if (liquid == null) continue;
				var state = Mixture.engineSolution(liquid);
				if (state == null) continue;
				try {
					var q = com.yu1745.chemicaladdon.composition.parity.Kernel.get();
					synchronized (q) {
						// Gas leaving and dissolved volume entering are one-for-one, so a
						// full vessel can transfer internally. The driving force is the
						// native equilibrium with the pure gas at 1 atm (so chemically
						// enhanced uptake, such as CO2 into ammoniated brine, comes out
						// of the database); the equipment caps the rate per step.
						var actual = state.scale(q, liquid.getAmount());
						int dissolvable = dissolvableMb(q, actual, species.engineFormula(), Math.min(gas.getAmount(), gasCapMb), temperature);
						int transfer = Math.min(gas.getAmount(), Math.min(gasCapMb, dissolvable));
						if (transfer <= 0) continue;
						var next = actual.reactDeclared(q,
							java.util.Map.of(species.engineFormula(), transfer / 1000d));
						// The dissolved batch owns the transferred physical volume too.
						next = new com.yu1745.chemicaladdon.composition.parity.KernelSolutionState(
							next.raw(), liquid.getAmount() + transfer, next.solids());
						liquid.grow(transfer);
						Mixture.setEngineSolution(liquid, next);
						gas.shrink(transfer);
						if (heatJ != null) {
							heatJ[0] += transfer / 1000d * ABSORPTION_HEAT_J_PER_MOL.getOrDefault(species.engineFormula(), 0d);
						}
					}
				} catch (RuntimeException ex) {
					com.yu1745.chemicaladdon.ChemicalAddon.LOGGER.warn("Native gas transfer rejected for {}: {}", id, ex.getMessage());
				}
			}
			degas(tank, gasCapMb, temperature);
			// undissolved gas in an open vessel bubbles out to the air
			if (openVessel) {
				for (FluidStack gas : tank.getFluids()) {
					if (Miscibility.isGas(gas) && !gas.isEmpty()) {
						gas.shrink(Math.max(1, (int) Math.round(gas.getAmount() * OPEN_GAS_LOSS_PER_STEP)));
					}
				}
				tank.getFluids().removeIf(FluidStack::isEmpty);
			}
			// A solid item is a physical seed/feed, not a legacy ion expansion.
			// Only solids with an authored PHREEQC phase may enter the state; the
			// following kernel tick decides whether it dissolves or grows.
			if (items != null) for (int slot = 0; slot < items.getSlots(); slot++) {
				var item = items.getStackInSlot(slot);
				if (item.isEmpty()) continue;
				if (items.extractItem(slot, 1, true).isEmpty()) continue;
				if (item.getItem() instanceof com.yu1745.chemicaladdon.item.MixedResidueItem) {
					var liquor = com.yu1745.chemicaladdon.item.MixedResidueItem.engineLiquor(item);
					var solids = com.yu1745.chemicaladdon.item.MixedResidueItem.engineSolids(item);
					FluidStack liquid = tank.getFluids().stream().filter(Mixture::isMixture).findFirst().orElse(null);
					if (liquor == null || liquid == null) continue;
					var state = Mixture.engineSolution(liquid);
					if (state == null) continue;
					try {
						var q = com.yu1745.chemicaladdon.composition.parity.Kernel.get();
						synchronized (q) {
							var merged = com.yu1745.chemicaladdon.composition.parity.KernelSolutionState.merge(q,
								java.util.List.of(state.scale(q, liquid.getAmount()), liquor));
							if (merged.referenceMb() > tank.getTankCapacity(0) - tank.getTotalAmount() + liquid.getAmount())
								throw new IllegalArgumentException("wet cake liquor does not fit");
							var allSolids = new ArrayList<>(merged.solids()); allSolids.addAll(solids);
							Mixture.setEngineSolution(liquid, merged.withSolids(allSolids));
							liquid.setAmount(merged.referenceMb());
							items.extractItem(slot, 1, false);
						}
					} catch (RuntimeException ex) {
						com.yu1745.chemicaladdon.ChemicalAddon.LOGGER.warn("Wet cake reinjection rejected: {}", ex.getMessage());
					}
					continue;
				}
				for (var phase : com.yu1745.chemicaladdon.composition.parity.PhaseBridge.all()) {
					ResourceLocation solid = phase.species();
					Item whole = ForgeRegistries.ITEMS.getValue(solid);
					Item grain = ForgeRegistries.ITEMS.getValue(new ResourceLocation(solid.getNamespace(),
						solid.getPath() + "_grain"));
					if (item.getItem() != whole && item.getItem() != grain) continue;
					FluidStack liquid = tank.getFluids().stream().filter(Mixture::isMixture).findFirst().orElse(null);
					if (liquid == null) break;
					var state = Mixture.engineSolution(liquid);
					if (state == null) break;
					try {
						var q = com.yu1745.chemicaladdon.composition.parity.Kernel.get();
						synchronized (q) {
							var actual = state.scale(q, liquid.getAmount());
							var nextSolids = new ArrayList<>(actual.solids());
							nextSolids.add(new com.yu1745.chemicaladdon.composition.parity.KernelSolutionState.SolidPhase(
								solid.toString(), item.getItem() == grain ? 1d / RulesEngine.GRAINS_PER_ITEM : 1d,
								com.yu1745.chemicaladdon.composition.parity.KernelSolutionState.SolidLocation.SEDIMENT));
							Mixture.setEngineSolution(liquid, actual.withSolids(nextSolids));
							items.extractItem(slot, 1, false);
							if (heatJ != null) {
								heatJ[0] += (item.getItem() == grain ? 1d / RulesEngine.GRAINS_PER_ITEM : 1d)
									* SOLID_FEED_HEAT_J_PER_MOL.getOrDefault(solid.toString(), 0d);
							}
						}
					} catch (RuntimeException ex) {
						com.yu1745.chemicaladdon.ChemicalAddon.LOGGER.warn("Native solid feed rejected for {}: {}", solid, ex.getMessage());
					}
					break;
				}
			}
			tank.pruneEmpty();
			return;
	}

}
