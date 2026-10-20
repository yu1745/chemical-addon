package com.yu1745.chemicaladdon.gametest;

import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlockEntity;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.reactor.ReactorControllerBlockEntity;
import com.yu1745.chemicaladdon.registry.AllBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Vessel heat and gas balance in the world (VesselThermal, PhysicalSteps): burners, boiling, degassing. */
@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class HeatGameTests {

	@GameTest(template = "empty_15", timeoutTicks = 20 * 90)
	public static void burnerBoilsAnOpenPotAndSteamCarriesWaterOff(GameTestHelper helper) {
		ReactorControllerBlockEntity be = openCopperPot(helper);
		placeBurner(helper, new BlockPos(2, 0, 2), BlazeBurnerBlock.HeatLevel.SEETHING);
		be.getTank().fill(new FluidStack(Fluids.WATER, 1500), FluidAction.EXECUTE);
		int[] start = new int[1];
		GameTestFixtures.waitFor(helper.startSequence(), be::isBoiling)
			.thenExecute(() -> {
				helper.assertTrue(be.getTemperature() == 100, "an open boiling pot sits at 100 °C (got " + be.getTemperature() + ")");
				start[0] = be.getTank().getTotalAmount();
			})
			.thenIdle(20 * 5)
			.thenExecute(() -> helper.assertTrue(be.getTank().getTotalAmount() < start[0],
				"boiling carries water off (" + start[0] + " -> " + be.getTank().getTotalAmount() + " mB)"))
			.thenSucceed();
	}

	@GameTest(template = "empty_15", timeoutTicks = 20 * 30)
	public static void unheatedPotStaysAtAmbient(GameTestHelper helper) {
		ReactorControllerBlockEntity be = openCopperPot(helper);
		be.getTank().fill(new FluidStack(Fluids.WATER, 1500), FluidAction.EXECUTE);
		helper.runAfterDelay(20 * 10, () -> {
			helper.assertTrue(be.getTemperature() <= 25 && !be.isBoiling(),
				"no burner, no heating (got " + be.getTemperature() + " °C)");
			helper.succeed();
		});
	}

	@GameTest(template = "empty_15", timeoutTicks = 20 * 30)
	public static void acidOnBicarbonateFizzesCarbonDioxideIntoTheHeadspace(GameTestHelper helper) {
		ReactorControllerBlockEntity be = GameTestFixtures.buildReactor5x5x5(helper);
		be.getTank().fill(GameTestFixtures.declared(1.0, java.util.Map.of("HCl", 1.0, "NaHCO3", 0.5), 1000),
			FluidAction.EXECUTE);
		GameTestFixtures.waitFor(helper.startSequence(), () -> be.getTank().getFluids().stream()
				.anyMatch(f -> f.getFluid().isSame(com.yu1745.chemicaladdon.registry.AllFluids.CARBON_DIOXIDE.get().getSource())
					&& f.getAmount() > 0))
			.thenSucceed();
	}

	/** Open-topped 3×3 copper pot two layers deep, controller on the north wall, floor at y=1. */
	private static ReactorControllerBlockEntity openCopperPot(GameTestHelper helper) {
		BlockState copper = AllBlocks.VESSEL_COPPER.get().defaultBlockState();
		for (int x = 1; x <= 3; x++) for (int z = 1; z <= 3; z++) {
			helper.setBlock(new BlockPos(x, 1, z), copper);
			for (int y = 2; y <= 3; y++) {
				boolean interior = x == 2 && z == 2;
				helper.setBlock(new BlockPos(x, y, z), interior ? Blocks.AIR.defaultBlockState() : copper);
			}
		}
		helper.setBlock(new BlockPos(2, 2, 1), AllBlocks.REACTOR_CONTROLLER.get().defaultBlockState());
		ReactorControllerBlockEntity be = (ReactorControllerBlockEntity) helper.getBlockEntity(new BlockPos(2, 2, 1));
		helper.assertTrue(be.tryAssemble().ok() && be.isOpen(), "an open copper pot should assemble");
		return be;
	}

	private static void placeBurner(GameTestHelper helper, BlockPos pos, BlazeBurnerBlock.HeatLevel level) {
		helper.setBlock(pos, com.simibubi.create.AllBlocks.BLAZE_BURNER.get().defaultBlockState()
			.setValue(BlazeBurnerBlock.HEAT_LEVEL, level));
		if (helper.getBlockEntity(pos) instanceof BlazeBurnerBlockEntity burner) {
			burner.isCreative = true;
		}
	}
}
