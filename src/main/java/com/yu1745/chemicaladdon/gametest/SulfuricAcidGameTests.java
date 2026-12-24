package com.yu1745.chemicaladdon.gametest;


import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlockEntity;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.reactor.CatalystTrayBlockEntity;
import com.yu1745.chemicaladdon.reactor.FurnaceControllerBlockEntity;
import com.yu1745.chemicaladdon.registry.AllBlocks;
import com.yu1745.chemicaladdon.registry.AllFluids;
import com.yu1745.chemicaladdon.registry.AllItems;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** sulfuric acid (plans/processes.md P6): sulfur → SO₂ / SO₃ in the kiln, SO₃ into water. */
@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class SulfuricAcidGameTests {

	@GameTest(template = "empty_15", timeoutTicks = 20 * 60)
	public static void sulfurBurnsToDioxideWithoutCatalyst(GameTestHelper helper) {
		FurnaceControllerBlockEntity kiln = buildKiln(helper, false);
		kiln.getItems().setStackInSlot(0, new ItemStack(AllItems.SULFUR.get(), 2));
		GameTestFixtures.waitFor(helper.startSequence(), () -> gasMb(kiln, AllFluids.SULFUR_DIOXIDE.get().getSource()) >= 1000)
			.thenExecute(() -> helper.assertTrue(gasMb(kiln, AllFluids.SULFUR_TRIOXIDE.get().getSource()) == 0,
				"no catalyst, no SO3"))
			.thenSucceed();
	}

	@GameTest(template = "empty_15", timeoutTicks = 20 * 60)
	public static void vanadiumTrayTurnsTheKilnIntoAContactConverter(GameTestHelper helper) {
		FurnaceControllerBlockEntity kiln = buildKiln(helper, true);
		kiln.getItems().setStackInSlot(0, new ItemStack(AllItems.SULFUR.get(), 2));
		// below 450 °C the converter is cold and the first charge still burns to SO2 on the way up
		GameTestFixtures.waitFor(helper.startSequence(), () -> gasMb(kiln, AllFluids.SULFUR_TRIOXIDE.get().getSource()) >= 1000)
			.thenSucceed();
	}

	/** Sulfur dioxide pumped in turns to trioxide over the tray; what has not turned yet cannot be drawn off. */
	@GameTest(template = "empty_15", timeoutTicks = 20 * 60)
	public static void trayConvertsPipedSulfurDioxide(GameTestHelper helper) {
		FurnaceControllerBlockEntity kiln = buildKiln(helper, true);
		var port = helper.getBlockEntity(new BlockPos(3, 4, 2)).getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.FLUID_HANDLER, Direction.EAST)
			.orElseThrow(AssertionError::new);
		var execute = net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
		helper.assertTrue(port.fill(new FluidStack(AllFluids.SULFUR_DIOXIDE.get().getSource(), 2000), execute) == 2000, "takes the gas");
		int[] made = {0};
		GameTestFixtures.waitFor(helper.startSequence(), () -> {
			FluidStack out = port.drain(1000, execute);
			helper.assertTrue(out.isEmpty() || out.getFluid().isSame(AllFluids.SULFUR_TRIOXIDE.get().getSource()), "only trioxide comes out");
			return (made[0] += out.getAmount()) == 2000;
		}).thenSucceed();
	}

	/** P6 in one line: pyrite in the hearth roaster, gas over the catalyst, trioxide into water. */
	@GameTest(template = "empty_15", timeoutTicks = 20 * 150)
	public static void pyriteBecomesSulfuricAcid(GameTestHelper helper) {
		buildKiln(helper, true);
		BlockPos core = new BlockPos(2, 5, 6);
		helper.setBlock(core, AllBlocks.HEARTH_ROASTER.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
		helper.setBlock(core.below(4), com.simibubi.create.AllBlocks.BLAZE_BURNER.get().defaultBlockState().setValue(BlazeBurnerBlock.HEAT_LEVEL, BlazeBurnerBlock.HeatLevel.KINDLED));
		((BlazeBurnerBlockEntity) helper.getBlockEntity(core.below(4))).isCreative = true;
		motor(helper, core.above(), Direction.DOWN, 20);
		var kettle = GameTestFixtures.buildReactor5x5x5WithGasAt(helper, 5, 0, 5, 3, 2, Direction.EAST);
		kettle.getTank().fill(new FluidStack(net.minecraft.world.level.material.Fluids.WATER, 18000), net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
		pump(helper, new BlockPos(2, 5, 4), Direction.NORTH);
		cog(helper, new BlockPos(2, 6, 4), Direction.Axis.Z);
		motor(helper, new BlockPos(2, 6, 5), Direction.NORTH, 64);
		pump(helper, new BlockPos(4, 3, 2), Direction.EAST);
		for (int y = 4; y <= 6; y++) cog(helper, new BlockPos(4, y, 2), Direction.Axis.X);
		motor(helper, new BlockPos(5, 6, 2), Direction.WEST, 64);
		var ore = helper.getBlockEntity(core.south()).getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElseThrow(AssertionError::new);
		helper.assertTrue(ore.insertItem(0, new ItemStack(AllItems.PYRITE.get(), 4), false).isEmpty(), "takes the pyrite");
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(sulfur(kettle) > 4 && kettle.getPh() < 2,
			sulfur(kettle) + " mol of sulfur in the kettle, pH " + kettle.getPh())).thenSucceed();
	}

	private static double sulfur(com.yu1745.chemicaladdon.vessel.VesselBlockEntity vessel) {
		return vessel.getTank().getFluids().stream().filter(com.yu1745.chemicaladdon.fluid.Mixture::isMixture).map(com.yu1745.chemicaladdon.fluid.Mixture::engineSolution)
			.filter(java.util.Objects::nonNull).mapToDouble(state -> state.elementTotals().getOrDefault("S", 0d)).sum();
	}

	private static void pump(GameTestHelper helper, BlockPos at, Direction facing) {
		helper.setBlock(at, com.simibubi.create.AllBlocks.MECHANICAL_PUMP.getDefaultState().setValue(BlockStateProperties.FACING, facing));
	}

	private static void cog(GameTestHelper helper, BlockPos at, Direction.Axis axis) {
		helper.setBlock(at, com.simibubi.create.AllBlocks.COGWHEEL.getDefaultState().setValue(BlockStateProperties.AXIS, axis));
	}

	private static void motor(GameTestHelper helper, BlockPos at, Direction facing, int rpm) {
		helper.setBlock(at, com.simibubi.create.AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(BlockStateProperties.FACING, facing));
		((com.simibubi.create.foundation.blockEntity.SmartBlockEntity) helper.getBlockEntity(at))
			.getBehaviour(com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour.TYPE).setValue(rpm);
	}

	/** Sulfur from coal and magma, pyrite from iron ore (crushing wheels), pyrite roasting back to iron. */
	@GameTest(template = "empty_15")
	public static void sulfurSourceRecipesLoad(GameTestHelper helper) {
		var recipes = helper.getLevel().getRecipeManager();
		for (String id : java.util.List.of("chemicaladdon:crushing/coal_sulfur", "chemicaladdon:crushing/magma_sulfur",
			"chemicaladdon:calcination/pyrite_roasting", "chemicaladdon:calcination/sulfur_contact")) {
			helper.assertTrue(recipes.byKey(new net.minecraft.resources.ResourceLocation(id)).isPresent(), "recipe " + id + " loads");
		}
		var ironOre = recipes.byKey(new net.minecraft.resources.ResourceLocation("create:crushing/iron_ore")).orElseThrow();
		helper.assertTrue(ironOre instanceof com.simibubi.create.content.processing.recipe.ProcessingRecipe<?> p
			&& p.getRollableResults().stream().anyMatch(r -> r.getStack().is(AllItems.PYRITE.get())),
			"crushing iron ore yields pyrite (our override of Create's recipe wins)");
		helper.succeed();
	}

	static int gasMb(com.yu1745.chemicaladdon.vessel.VesselBlockEntity vessel, Fluid fluid) {
		return vessel.getTank().getFluids().stream().filter(f -> f.getFluid().isSame(fluid)).mapToInt(FluidStack::getAmount).sum();
	}

	/** 3×3×5 copper kiln at x 1..3, seething burner under the hearth, optional loaded vanadium tray in the north wall. */
	static FurnaceControllerBlockEntity buildKiln(GameTestHelper helper, boolean tray) {
		BlockState brick = AllBlocks.VESSEL_COPPER.get().defaultBlockState();
		for (int x = 1; x <= 3; x++) {
			for (int z = 1; z <= 3; z++) {
				helper.setBlock(new BlockPos(x, 2, z), brick);
				helper.setBlock(new BlockPos(x, 6, z), brick);
				for (int y = 3; y <= 5; y++) {
					if (x != 2 || z != 2) {
						helper.setBlock(new BlockPos(x, y, z), brick);
					}
				}
			}
		}
		helper.setBlock(new BlockPos(2, 3, 1), AllBlocks.FURNACE_CONTROLLER.get().defaultBlockState());
		if (tray) {
			helper.setBlock(new BlockPos(2, 4, 1), AllBlocks.CATALYST_TRAY.get().defaultBlockState()
				.setValue(BlockStateProperties.FACING, Direction.SOUTH));
		}
		BlockPos burner = new BlockPos(2, 1, 2);
		helper.setBlock(burner, com.simibubi.create.AllBlocks.BLAZE_BURNER.get().defaultBlockState()
			.setValue(BlazeBurnerBlock.HEAT_LEVEL, BlazeBurnerBlock.HeatLevel.SEETHING));
		if (helper.getBlockEntity(burner) instanceof BlazeBurnerBlockEntity b) {
			b.isCreative = true;
		}
		FurnaceControllerBlockEntity kiln = (FurnaceControllerBlockEntity) helper.getBlockEntity(new BlockPos(2, 3, 1));
		helper.assertTrue(kiln.tryAssemble().ok(), "the kiln assembles");
		if (tray) {
			CatalystTrayBlockEntity t = (CatalystTrayBlockEntity) helper.getBlockEntity(new BlockPos(2, 4, 1));
			t.getCatalysts().insertItem(0, new ItemStack(AllItems.VANADIUM_PENTOXIDE.get(), 1), false);
			helper.assertTrue(kiln.hasCatalyst(), "the loaded tray is on the kiln");
		}
		return kiln;
	}
}
