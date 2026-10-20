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
		java.util.Set.of("CO2", "NH3", "SO2", "Cl2", "H2", "O2", "H2S", "HCl");
	/** Phases sit.dat lacks for gases the game uses (phreeqc.dat values). */
	private static final String EXTRA_GAS_PHASES = "PHASES\nNH3(g)\n    NH3 = NH3\n    log_k 1.770\n    delta_h -34.18 kJ\n";

	/**
	 * How much of {@code offeredMb} (1 mB = 1 mmol) the liquid would dissolve in
	 * equilibrium with the pure gas at 1 atm; 0 when the database has no such gas
	 * phase (an unsupported gas never disappears into the liquid).
	 */
	static int dissolvableMb(com.yu1745.chemengine.kernel.IPhreeqc q,
			com.yu1745.chemicaladdon.composition.parity.KernelSolutionState actual, String formula, int offeredMb) {
		if (offeredMb <= 0 || !GAS_PHASES.contains(formula)) return 0;
		String phase = formula + "(g)";
		double offered = offeredMb / 1000d;
		q.clearReactants();
		var r = q.runRestored(actual.raw(), EXTRA_GAS_PHASES
			+ "EQUILIBRIUM_PHASES 1\n    " + phase + " 0 " + offered + "\n"
			+ "SELECTED_OUTPUT 1\n    -reset false\n"
			+ "USER_PUNCH 1\n    -headings left\n    -start\n    10 PUNCH EQUI(\"" + phase + "\")\n    -end\n"
			+ com.yu1745.chemengine.kernel.IPhreeqc.runtimeKnobsInline()
			+ "USE solution 1\nUSE equilibrium_phases 1\n");
		if (r.rowCount() == 0) return 0;
		double left = r.row(r.rowCount() - 1).dOr("left", offered);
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
			if (boilOffMb > 0 && !tank.getFluids().isEmpty()) {
				FluidStack stack = tank.getFluids().stream().filter(Mixture::isMixture).findFirst().orElse(null);
				if (stack == null) return;
				var state = Mixture.engineSolution(stack);
				if (state != null) try {
					var q = com.yu1745.chemicaladdon.composition.parity.Kernel.get();
					synchronized (q) {
						int ventedMb = Math.min(boilOffMb, stack.getAmount() - 1);
						if (ventedMb <= 0) return;
						var actual = state.scale(q, stack.getAmount());
						var solved = actual.evaporateWater(q, ventedMb / 1000d);
						var next = new com.yu1745.chemicaladdon.composition.parity.KernelSolutionState(
							solved.raw(), stack.getAmount() - ventedMb, solved.solids());
						stack.setAmount(stack.getAmount() - ventedMb);
						Mixture.setEngineSolution(stack, next);
						if (ventedQuanta != null) ventedQuanta[0] += (long) ventedMb * Chemistry.QUANTA_PER_MB;
					}
				} catch (RuntimeException ex) {
					com.yu1745.chemicaladdon.ChemicalAddon.LOGGER.warn("Native evaporation rejected: {}", ex.getMessage());
				}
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
						int dissolvable = dissolvableMb(q, actual, species.engineFormula(), Math.min(gas.getAmount(), gasCapMb));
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
					}
				} catch (RuntimeException ex) {
					com.yu1745.chemicaladdon.ChemicalAddon.LOGGER.warn("Native gas transfer rejected for {}: {}", id, ex.getMessage());
				}
			}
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
