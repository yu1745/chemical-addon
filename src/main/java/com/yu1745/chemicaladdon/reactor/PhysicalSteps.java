package com.yu1745.chemicaladdon.reactor;

import java.util.ArrayList;
import java.util.Map;
import java.util.TreeMap;

import javax.annotation.Nullable;

import com.yu1745.chemicaladdon.composition.Chemistry;
import com.yu1745.chemicaladdon.composition.Species;
import com.yu1745.chemicaladdon.composition.SpeciesManager;
import com.yu1745.chemicaladdon.composition.parity.GasExchange;
import com.yu1745.chemicaladdon.composition.parity.Kernel;
import com.yu1745.chemicaladdon.fluid.Mixture;
import com.yu1745.chemicaladdon.fluid.Miscibility;
import com.yu1745.chemicaladdon.fluid.Temperature;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;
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
 *   <li><b>气液传质</b>：有限气相、水相与固相共同求平衡，设备限制每拍双向交换总量。</li>
 * </ul>
 *
 * <p>mB 只表示 Forge 的运输体积；RAW 的 {@code referenceMb} 使抽样按比例
 * 缩放。pH、络合和相平衡均由内核处理，本类不直接修改其派生显示域。
 */
public final class PhysicalSteps {

	private PhysicalSteps() {}

	static int headspaceMb(ReactorTank tank) {
		int volume = tank.getTankCapacity(0);
		for (FluidStack stack : tank.getFluids()) {
			if (!Miscibility.isGas(stack)) volume -= stack.getAmount();
		}
		return Math.max(0, volume);
	}

	private static void exchangeGas(ReactorTank tank, boolean open, int temperatureC, int capMb, double[] heatJ) {
		if (capMb <= 0) return;
		FluidStack liquid = tank.getFluids().stream().filter(Mixture::isMixture).findFirst().orElseThrow();
		Map<String, Fluid> fluids = new TreeMap<>();
		Map<String, Integer> inventory = new TreeMap<>();
		for (Species species : SpeciesManager.all()) {
			if (species.phase() != Species.Phase.GAS) continue;
			String formula = species.engineFormula();
			if (!GasExchange.supported(formula)) continue;
			Fluid fluid = ForgeRegistries.FLUIDS.getValue(species.id());
			if (fluid == null || !Miscibility.isGas(new FluidStack(fluid, 1))) continue;
			if (fluids.putIfAbsent(formula, fluid) != null) throw new IllegalStateException("Ambiguous gas " + formula);
			inventory.put(formula, 0);
		}
		int totalGas = 0;
		Map<String, FluidStack> existing = new TreeMap<>();
		for (FluidStack stack : tank.getFluids()) {
			if (!Miscibility.isGas(stack)) continue;
			totalGas += stack.getAmount();
			Species species = SpeciesManager.get(ForgeRegistries.FLUIDS.getKey(stack.getFluid()));
			if (species == null || species.engineFormula() == null) continue;
			String formula = species.engineFormula();
			if (fluids.get(formula) != stack.getFluid()) continue;
			if (existing.put(formula, stack) != null) throw new IllegalStateException("Duplicate gas stack " + formula);
			inventory.put(formula, stack.getAmount());
		}
		double volume = headspaceMb(tank) / 1000d;
		if (open) {
			double dryAtm = Math.max(0.02, 1 - waterVapourAtm(temperatureC));
			volume = Math.max(volume, Math.max(totalGas, capMb) / 1000d * GasExchange.molarVolumeAtOneAtm(temperatureC) / dryAtm);
		}
		var kernel = Kernel.get();
		var actual = Mixture.engineSolution(liquid).scale(kernel, liquid.getAmount());
		var result = GasExchange.solve(kernel, actual, inventory, volume, temperatureC, capMb);
		if (result.absorbedMb().isEmpty()) return;
		FluidStack next = liquid.copy();
		next.setAmount(result.liquid().referenceMb());
		Mixture.setEngineSolution(next, result.liquid());
		var updated = new ArrayList<>(tank.getFluids());
		updated.set(updated.indexOf(liquid), next);
		double heat = 0;
		for (var entry : new TreeMap<>(result.absorbedMb()).entrySet()) {
			String formula = entry.getKey();
			int remaining = inventory.get(formula) - entry.getValue();
			FluidStack old = existing.get(formula);
			if (remaining == 0) updated.remove(old);
			else {
				FluidStack gas = old == null ? new FluidStack(fluids.get(formula), remaining) : old.copy();
				gas.setAmount(remaining);
				Temperature.set(gas, temperatureC);
				if (old == null) updated.add(gas);
				else updated.set(updated.indexOf(old), gas);
			}
			heat += entry.getValue() / 1000d * ABSORPTION_HEAT_J_PER_MOL.getOrDefault(formula, 0d);
		}
		tank.replacePhases(updated);
		if (heatJ != null) heatJ[0] += heat;
	}

	/** Water vapour pressure (atm, Antoine, 1–100 °C). */
	static double waterVapourAtm(double tempC) {
		double t = Math.max(1, Math.min(100, tempC));
		return Math.pow(10, 8.07131 - 1730.63 / (233.426 + t)) / 760.0;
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
			openVessel && temperature >= MaterialUnits.WATER_BOILING_C ? MaterialUnits.EVAPORATION_RATE_MB : 0,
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
		// very concentrated brines (bittern) may not converge in one big step; try smaller ones
		// a failed solve is slow, so back off quickly instead of trying every size down to 1 mB
		for (int tries = 0; ventedMb >= 1 && tries < 4; tries++, ventedMb /= 4) {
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
	 * @param gasCapMb shared limit on gas exchanged per step ({@link #gasTransferCapMb})
	 */
	public static void apply(ReactorTank tank, boolean openVessel, @Nullable IItemHandler items,
			double stirring, @Nullable long[] ventedQuanta, int temperature, int boilOffMb, int gasCapMb) {
		apply(tank, openVessel, items, stirring, ventedQuanta, temperature, boilOffMb, gasCapMb, null);
	}

	/**
	 * Heat released when a gas dissolves (J per mol, positive = warms the liquid).
	 * SO3 hydrating to sulfuric acid is the big one: a bucket's worth heats a
	 * bucket of water by over 50 °C (plans/processes.md P6).
	 */
	public static final java.util.Map<String, Double> ABSORPTION_HEAT_J_PER_MOL = java.util.Map.of(
		"SO3", 227_800.0, "NH3", 34_180.0, "SO2", 26_000.0, "CO2", 19_400.0, "Cl2", 23_000.0, "HCl", 74_800.0);

	/** Heat released when a fed solid reacts with the water (J per mol): slaking quicklime is the classic one. */
	public static final java.util.Map<String, Double> SOLID_FEED_HEAT_J_PER_MOL = java.util.Map.of(
		"chemicaladdon:quicklime", 65_200.0);

	/** @return whether undissolved gas escaped through the open top */
	public static boolean apply(ReactorTank tank, boolean openVessel, @Nullable IItemHandler items,
			double stirring, @Nullable long[] ventedQuanta, int temperature, int boilOffMb, int gasCapMb,
			@Nullable double[] heatJ) {
		boolean rawlessMixture = tank.getFluids().stream()
			.anyMatch(stack -> Mixture.isMixture(stack) && Mixture.engineSolution(stack) == null);
		if (rawlessMixture) {
			// There is intentionally no compatibility chemistry. A malformed
			// mixture is rejected rather than reconstructed from its display tags.
			com.yu1745.chemicaladdon.ChemicalAddon.LOGGER.error(
				"Rejected PhysicalSteps invocation containing a raw-less mixture");
			return false;
		}
		// Empty vessels and gas/oil-only contents have no aqueous physical step.
		if (!tank.containsEngineBackedMixture()) return false;
		// Every physical mutation below is a native transaction or a solid-ledger
		// update; no display-domain chemistry is reconstructed here.
			if (boilOffMb > 0) {
				int ventedMb = evaporate(tank, boilOffMb);
				if (ventedQuanta != null) ventedQuanta[0] += (long) ventedMb * Chemistry.QUANTA_PER_MB;
			}
			boolean escaped = false;
			try {
				exchangeGas(tank, openVessel, temperature, gasCapMb, heatJ);
				if (openVessel) {
					for (FluidStack gas : tank.getFluids()) {
						if (!Miscibility.isGas(gas)) continue;
						gas.shrink(Math.max(1, (int) Math.round(gas.getAmount() * OPEN_GAS_LOSS_PER_STEP)));
						escaped = true;
					}
					tank.pruneEmpty();
				}
			} catch (RuntimeException ex) {
				com.yu1745.chemicaladdon.ChemicalAddon.LOGGER.warn("Native gas exchange rejected: {}", ex.getMessage());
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
								solid.toString(), item.getItem() == grain ? 1d / MaterialUnits.GRAINS_PER_ITEM : 1d,
								com.yu1745.chemicaladdon.composition.parity.KernelSolutionState.SolidLocation.SEDIMENT));
							Mixture.setEngineSolution(liquid, actual.withSolids(nextSolids));
							items.extractItem(slot, 1, false);
							if (heatJ != null) {
								heatJ[0] += (item.getItem() == grain ? 1d / MaterialUnits.GRAINS_PER_ITEM : 1d)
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
			return escaped;
	}

}
