package com.yu1745.chemicaladdon.gametest;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.yu1745.chemicaladdon.fluid.Mixture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import java.util.Map;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.reactor.ReactorControllerBlockEntity;
import com.yu1745.chemicaladdon.registry.AllBlocks;
import com.yu1745.chemicaladdon.registry.AllFluids;
import com.yu1745.chemicaladdon.registry.AllItems;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Solvay loop (plans/processes.md P5): ammonia recovery and the soda ash / CaCl2 consumers. */
@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class SolvayGameTests {

	/** Mother liquor (NH4Cl) + slaked lime, heated in a sealed still: ammonia comes back as gas, CaCl2 stays. */
	@GameTest(template = "empty_15", timeoutTicks = 20 * 60)
	public static void limeReleasesAmmoniaFromMotherLiquor(GameTestHelper helper) {
		var still = GameTestFixtures.buildStirredReactor(helper, AllBlocks.VESSEL_STEEL.get().defaultBlockState());
		still.getTank().fill(GameTestFixtures.declared(1.0, Map.of("NH4Cl", 2.0), 1000), FluidAction.EXECUTE);
		still.getItems().setStackInSlot(0, new ItemStack(AllItems.SLAKED_LIME.get(), 1));
		still.setPinnedTemperature(95);
		var ammonia = new FluidStack(AllFluids.AMMONIA.get().getSource(), 500);
		int[] collected = {0};
		GameTestFixtures.waitFor(helper.startSequence(), () -> {
			collected[0] += still.getTank().drain(ammonia, FluidAction.EXECUTE).getAmount();
			return collected[0] >= 500;
		}).thenSucceed();
	}

	/** P5, the loop closed: the filter's liquor and slaked lime in a still, its ammonia piped into fresh brine. */
	@GameTest(template = "empty_15", timeoutTicks = 20 * 120)
	public static void ammoniaReturnsFromStillToBrine(GameTestHelper helper) {
		var still = GameTestFixtures.buildStirredReactor(helper, AllBlocks.VESSEL_STEEL.get().defaultBlockState());
		// two buckets of brine that have taken up 4 mol of ammonia and 1 mol of carbon dioxide, a litre each
		still.getTank().fill(GameTestFixtures.declared(2.0, Map.of("NH4Cl", 4.0, "NaCl", 4.0, "NaHCO3", 1.0), 7000), FluidAction.EXECUTE);
		still.getItems().setStackInSlot(0, new ItemStack(AllItems.SLAKED_LIME.get(), 3));
		still.setPinnedTemperature(95);
		// the pump sits on the still above the liquor, so only gas follows, and feeds the distributor under the brine
		var fresh = GameTestFixtures.buildReactor5x5x5WithGasAt(helper, 7, 0, 7, 3, 2, Direction.EAST);
		fresh.getTank().fill(GameTestFixtures.declared(18.0, Map.of("NaCl", 72.0), 18000), FluidAction.EXECUTE);
		BlockPos pump = new BlockPos(5, 3, 2), cog = pump.south();
		helper.setBlock(pump, com.simibubi.create.AllBlocks.MECHANICAL_PUMP.getDefaultState().setValue(BlockStateProperties.FACING, Direction.EAST));
		helper.setBlock(pump.east(), com.simibubi.create.AllBlocks.GLASS_FLUID_PIPE.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
		helper.setBlock(cog, com.simibubi.create.AllBlocks.COGWHEEL.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
		helper.setBlock(cog.east(), com.simibubi.create.AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(BlockStateProperties.FACING, Direction.WEST));
		((SmartBlockEntity) helper.getBlockEntity(cog.east())).getBehaviour(ScrollValueBehaviour.TYPE).setValue(128);
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(nitrogen(fresh) >= 2,
				nitrogen(fresh) + " mol over, still " + contents(still) + " pH " + still.getPh() + ", brine " + contents(fresh)))
			.thenExecute(() -> {
				helper.assertTrue(Math.abs(total(still, "Cl") - 8) < 1e-6, "the liquor stays behind: " + total(still, "Cl") + " mol Cl");
				helper.assertTrue(nitrogen(fresh) + nitrogen(still) <= 4.001, "no ammonia out of nothing");
			})
			.thenSucceed();
	}

	private static String contents(ReactorControllerBlockEntity vessel) {
		return vessel.getTank().getFluids().stream().map(f -> f.getFluid().getFluidType() + " " + f.getAmount()).toList() + " " + nitrogen(vessel) + " mol N, lime left " + vessel.getItems().getStackInSlot(0).getCount();
	}

	private static double total(ReactorControllerBlockEntity vessel, String element) {
		return vessel.getTank().getFluids().stream().filter(Mixture::isMixture).map(Mixture::engineSolution).filter(java.util.Objects::nonNull)
			.mapToDouble(state -> state.elementTotals().getOrDefault(element, 0d)).sum();
	}

	/** Mol of dissolved ammonia and ammonium. */
	private static double nitrogen(ReactorControllerBlockEntity vessel) {
		return vessel.getTank().getFluids().stream().filter(Mixture::isMixture).map(Mixture::engineSolution).filter(java.util.Objects::nonNull)
			.mapToDouble(state -> state.elementTotals().entrySet().stream().filter(e -> e.getKey().startsWith("N") && !e.getKey().startsWith("Na")).mapToDouble(Map.Entry::getValue).sum()).sum();
	}

	/** L5 alkali pulping: logs cooked in hot caustic liquor come out as paper. */
	@GameTest(template = "empty_15", timeoutTicks = 20 * 60)
	public static void hotCausticPulpsLogsIntoPaper(GameTestHelper helper) {
		ReactorControllerBlockEntity digester = GameTestFixtures.buildReactor5x5x5Of(helper, AllBlocks.VESSEL_STEEL.get().defaultBlockState());
		digester.getTank().fill(GameTestFixtures.declared(1.0, Map.of("NaOH", 1.0), 1000), FluidAction.EXECUTE);
		digester.getItems().setStackInSlot(0, new ItemStack(Blocks.OAK_LOG, 2));
		digester.setPinnedTemperature(90);
		GameTestFixtures.waitFor(helper.startSequence(), () -> {
			for (int i = 0; i < digester.getItems().getSlots(); i++) {
				if (digester.getItems().getStackInSlot(i).is(net.minecraft.world.item.Items.PAPER)) return true;
			}
			return false;
		}).thenSucceed();
	}
}
