package com.yu1745.chemicaladdon.gametest;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.composition.parity.EngineBridge;
import com.yu1745.chemicaladdon.composition.parity.Kernel;
import com.yu1745.chemicaladdon.composition.parity.KernelSolutionState;
import com.yu1745.chemicaladdon.composition.parity.PhaseBridge;
import com.yu1745.chemicaladdon.composition.parity.TickDriver;
import com.yu1745.chemicaladdon.fluid.Mixture;
import com.yu1745.chemicaladdon.item.MixedResidueItem;
import com.yu1745.chemicaladdon.reactor.ReactorTank;
import com.yu1745.chemicaladdon.reactor.SpillLogic;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Conservation tests for RAW/solid separation transactions. */
@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class NativeSeparationGameTests {
	@GameTest(template = "empty_15", timeoutTicks = 200)
	public static void proportionalCopySlurryDrawConservesActualSolid(GameTestHelper helper) {
		FluidStack copied = GameTestFixtures.declaredSolid(2, Map.of("NaCl", .1), 2000,
			"chemicaladdon:sodium_bicarbonate", 2, KernelSolutionState.SolidLocation.SUSPENDED);
		copied.setAmount(1000); // NBT reference remains 2000: pipe-copy case
		ReactorTank tank = new ReactorTank(2000, () -> {}); tank.fill(copied, FluidAction.EXECUTE);
		FluidStack beforeStack = tank.getFluids().get(0);
		double before = solidMol(beforeStack); NativeInventory beforeInventory = inventory(beforeStack);
		FluidStack out = tank.drainSlurryZone(500, FluidAction.EXECUTE);
		helper.assertTrue(out.getAmount() == 500, "requested total output volume");
		helper.assertTrue(Math.abs(before - solidMol(out) - solidMol(tank.getFluids().get(0))) < 1e-9,
			"out + remaining actual solid inventory is conserved");
		assertInventory(helper, beforeInventory, inventory(out), inventory(tank.getFluids().get(0)),
			"slurry draw preserves native liquor");
		helper.succeed();
	}

	@GameTest(template = "empty_15", timeoutTicks = 200)
	public static void wetCakePayloadRejoinsLiquorAndSolidWithoutLoss(GameTestHelper helper) {
		ReactorTank tank = new ReactorTank(2000, () -> {});
		FluidStack copied = GameTestFixtures.declaredSolid(2, Map.of("NaCl", .1), 2000,
			"chemicaladdon:sodium_bicarbonate", 2, KernelSolutionState.SolidLocation.SUSPENDED);
		copied.setAmount(1000); // Create-style proportional copy: RAW reference remains 2000 mB.
		tank.fill(copied, FluidAction.EXECUTE);
		FluidStack beforeStack = tank.getFluids().get(0);
		double before = solidMol(beforeStack); NativeInventory beforeInventory = inventory(beforeStack); List<ItemStack> cakes = new ArrayList<>();
		tank.extractSolids(cakes::add, false);
		ItemStack cake = cakes.get(0); double cakeMol = MixedResidueItem.engineSolids(cake).stream().mapToDouble(KernelSolutionState.SolidPhase::mol).sum();
		helper.assertTrue(Math.abs(before - cakeMol - solidMol(tank.getFluids().get(0))) < 1e-9, "cake solid ledger is conserved");
		KernelSolutionState liquor = MixedResidueItem.engineLiquor(cake);
		helper.assertTrue(liquor != null, "wet cake carries exact mother-liquor RAW");
		assertInventory(helper, beforeInventory, inventory(liquor), inventory(tank.getFluids().get(0)),
			"wet cake liquor preserves native water and Na/Cl totals");
		helper.succeed();
	}

	@GameTest(template = "empty_15", timeoutTicks = 200)
	public static void nativeWashDilutesCakeAndConservesRawInventory(GameTestHelper helper) {
		ReactorTank source = new ReactorTank(2000, () -> {});
		ReactorTank wash = new ReactorTank(2000, () -> {});
		ReactorTank filtrate = new ReactorTank(2000, () -> {});
		source.fill(GameTestFixtures.declaredSolid(1, Map.of("NaCl", .1), 1000,
			"chemicaladdon:sodium_bicarbonate", 1, KernelSolutionState.SolidLocation.SUSPENDED), FluidAction.EXECUTE);
		wash.fill(new FluidStack(net.minecraft.world.level.material.Fluids.WATER, 1000), FluidAction.EXECUTE);
		NativeInventory beforeSource = inventory(source.getFluids().get(0));
		NativeInventory beforeWash = inventory(wash.getFluids().get(0));
		List<ItemStack> cakes = new ArrayList<>();
		source.extractSolids(cakes::add, false, wash, filtrate);
		helper.assertTrue(cakes.size() == 1, "native press emits one wet cake");
		NativeInventory cake = inventory(MixedResidueItem.engineLiquor(cakes.get(0)));
		helper.assertTrue(cake.naMol() < beforeSource.naMol() * .31,
			"one pore-volume wash substantially dilutes retained cake sodium");
		NativeInventory sourceAfter = inventory(source.getFluids().get(0));
		NativeInventory washAfter = inventory(wash.getFluids().get(0));
		NativeInventory filtrateAfter = inventory(filtrate.getFluids().get(0));
		helper.assertTrue(close(beforeSource.waterKg() + beforeWash.waterKg(),
			cake.waterKg() + sourceAfter.waterKg() + washAfter.waterKg() + filtrateAfter.waterKg())
			&& close(beforeSource.naMol(), cake.naMol() + sourceAfter.naMol() + washAfter.naMol() + filtrateAfter.naMol()),
			"native wash conserves total water and sodium across cake/source/wash/filtrate");
		double cakeSolid = MixedResidueItem.engineSolids(cakes.get(0)).stream().mapToDouble(KernelSolutionState.SolidPhase::mol).sum();
		helper.assertTrue(close(1d, cakeSolid + solidMol(source.getFluids().get(0))
			+ solidMol(wash.getFluids().get(0)) + solidMol(filtrate.getFluids().get(0))),
			"native wash conserves solid inventory without leaking cake solids into filtrate");
		helper.succeed();
	}

	@GameTest(template = "empty_15", timeoutTicks = 200)
	public static void nativeWashWithoutFiltrateLeavesWashAndCakeLiquorUntouched(GameTestHelper helper) {
		ReactorTank source = new ReactorTank(2000, () -> {});
		ReactorTank wash = new ReactorTank(2000, () -> {});
		source.fill(GameTestFixtures.declaredSolid(1, Map.of("NaCl", .1), 1000,
			"chemicaladdon:sodium_bicarbonate", 1, KernelSolutionState.SolidLocation.SUSPENDED), FluidAction.EXECUTE);
		wash.fill(new FluidStack(net.minecraft.world.level.material.Fluids.WATER, 1000), FluidAction.EXECUTE);
		NativeInventory washBefore = inventory(wash.getFluids().get(0));
		List<ItemStack> cakes = new ArrayList<>();
		source.extractSolids(cakes::add, false, wash, null);
		helper.assertTrue(cakes.size() == 1, "dry filtration may still produce its unwashed cake");
		NativeInventory washAfter = inventory(wash.getFluids().get(0));
		NativeInventory cake = inventory(MixedResidueItem.engineLiquor(cakes.get(0)));
		helper.assertTrue(close(washBefore.waterKg(), washAfter.waterKg()) && close(washBefore.naMol(), washAfter.naMol()),
			"missing filtrate leaves native wash inventory untouched");
		helper.assertTrue(cake.naMol() > .02,
			"without a filtrate transaction the original salty pore liquor remains on the cake");
		helper.succeed();
	}

	@GameTest(template = "empty_15", timeoutTicks = 200)
	public static void nativeSpillQueuePreservesRawInventory(GameTestHelper helper) {
		FluidStack copied = GameTestFixtures.declaredSolid(2, Map.of("NaCl", .1), 2000,
			"chemicaladdon:sodium_bicarbonate", 1, KernelSolutionState.SolidLocation.SUSPENDED);
		copied.setAmount(750);
		NativeInventory before = inventory(copied);
		List<FluidStack> pending = SpillLogic.queueFluids(List.of(copied));
		helper.assertTrue(pending.size() == 1 && pending.get(0).getAmount() == 750,
			"sub-bucket native spill remains queued as one RAW batch");
		helper.assertTrue(Mixture.engineSolution(pending.get(0)) != null, "spill queue retains RAW state");
		assertInventory(helper, before, inventory(pending.get(0)), new NativeInventory(0, 0, 0),
			"spill queue preserves native water and Na/Cl totals");
		helper.succeed();
	}

	private static void assertNativePhase(GameTestHelper helper, String species, String expectedPhase) {
		var def = PhaseBridge.def(new net.minecraft.resources.ResourceLocation(ChemicalAddon.MODID, species));
		helper.assertTrue(def != null && expectedPhase.equals(def.phaseName()) && def.equation() == null,
			"species " + species + " uses the database native phase " + expectedPhase);
	}

	private static double solidMol(FluidStack stack) {
		KernelSolutionState state = Mixture.engineSolution(stack);
		if (state == null) return 0;
		var q = Kernel.get(); synchronized (q) {
			return state.atAmount(q, stack.getAmount()).solids().stream().mapToDouble(KernelSolutionState.SolidPhase::mol).sum();
		}
	}

	private static double solidMol(FluidStack stack, String speciesId) {
		KernelSolutionState state = Mixture.engineSolution(stack);
		if (state == null) return 0;
		var q = Kernel.get(); synchronized (q) {
			return state.atAmount(q, stack.getAmount()).solids().stream()
				.filter(s -> speciesId.equals(s.speciesId())).mapToDouble(KernelSolutionState.SolidPhase::mol).sum();
		}
	}

	private static double solidMol(KernelSolutionState state, String speciesId, KernelSolutionState.SolidLocation location) {
		return state.solids().stream().filter(s -> speciesId.equals(s.speciesId()) && s.location() == location)
			.mapToDouble(KernelSolutionState.SolidPhase::mol).sum();
	}

	private static Map<String, Double> nativeTotals(KernelSolutionState state, String... components) {
		var q = Kernel.get(); synchronized (q) {
			return EngineBridge.derive(q, state, List.of(components), List.of()).totalMol();
		}
	}

	private record NativeInventory(double waterKg, double naMol, double clMol) {}

	private static NativeInventory inventory(FluidStack stack) {
		KernelSolutionState state = Mixture.engineSolution(stack);
		if (state == null) return new NativeInventory(0, 0, 0);
		var q = Kernel.get(); synchronized (q) { return inventory(state.atAmount(q, stack.getAmount())); }
	}

	private static NativeInventory inventory(KernelSolutionState state) {
		var q = Kernel.get(); synchronized (q) {
			EngineBridge.DerivedSolution view = EngineBridge.derive(q, state, List.of("Na", "Cl"), List.of());
			return new NativeInventory(view.waterKg(), view.totalMol().getOrDefault("Na", Double.NaN),
				view.totalMol().getOrDefault("Cl", Double.NaN));
		}
	}

	private static void assertInventory(GameTestHelper helper, NativeInventory before, NativeInventory first,
			NativeInventory second, String message) {
		helper.assertTrue(close(before.waterKg(), first.waterKg() + second.waterKg()), message + " water");
		helper.assertTrue(close(before.naMol(), first.naMol() + second.naMol()), message + " Na");
		helper.assertTrue(close(before.clMol(), first.clMol() + second.clMol()), message + " Cl");
	}

	private static boolean close(double left, double right) {
		return Double.isFinite(left) && Double.isFinite(right) && Math.abs(left - right) < 1e-8;
	}
}
