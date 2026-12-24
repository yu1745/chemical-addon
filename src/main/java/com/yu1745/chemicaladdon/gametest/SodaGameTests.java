package com.yu1745.chemicaladdon.gametest;

import java.util.Map;

import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock.HeatLevel;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlockEntity;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.composition.parity.KernelSolutionState;
import com.yu1745.chemicaladdon.fluid.Mixture;
import com.yu1745.chemicaladdon.reactor.DrumFilterBlockEntity;
import com.yu1745.chemicaladdon.reactor.RotaryKilnBlockEntity;
import com.yu1745.chemicaladdon.registry.AllBlocks;
import com.yu1745.chemicaladdon.registry.AllItems;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** P5: from bicarbonate slurry to soda ash. */
@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class SodaGameTests {

	private static final int SECOND = 20;

	/** Filter emptying towards +X, its shaft driven from the north. */
	private static DrumFilterBlockEntity filter(GameTestHelper helper, BlockPos core, int rpm) {
		helper.setBlock(core, AllBlocks.DRUM_FILTER.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
		motor(helper, core.north(2), Direction.SOUTH, rpm);
		return (DrumFilterBlockEntity) helper.getBlockEntity(core);
	}

	private static void motor(GameTestHelper helper, BlockPos pos, Direction facing, int rpm) {
		helper.setBlock(pos, com.simibubi.create.AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(BlockStateProperties.FACING, facing));
		((SmartBlockEntity) helper.getBlockEntity(pos)).getBehaviour(ScrollValueBehaviour.TYPE).setValue(rpm);
	}

	private static IFluidHandler back(GameTestHelper helper, BlockPos core) {
		return helper.getBlockEntity(core.north().above()).getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.WEST).orElseThrow(AssertionError::new);
	}

	private static FluidStack slurry(double crystals, int mb) {
		return GameTestFixtures.declaredSolid(mb / 1000d, Map.of("NaCl", 1d), mb, "chemicaladdon:sodium_bicarbonate", crystals,
			KernelSolutionState.SolidLocation.SUSPENDED);
	}

	private static int out(GameTestHelper helper, Item item) {
		return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(BlockPos.ZERO)).expandTowards(15, 10, 15)).stream()
			.filter(e -> e.getItem().is(item)).mapToInt(e -> e.getItem().getCount()).sum();
	}

	/** Every crystal comes off as grains, all the salt and water leave as filtrate, and it waits when it has to. */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 60)
	public static void drumFilterPartsCrystalsFromLiquor(GameTestHelper helper) {
		BlockPos core = new BlockPos(4, 2, 7);
		var filter = filter(helper, core, 128);
		IFluidHandler port = back(helper, core);
		port.fill(slurry(2.5, 2000), FluidAction.EXECUTE);
		double[] salt = {0};
		int[] water = {0};
		GameTestFixtures.waitFor(helper.startSequence().thenIdle(20)
			.thenExecute(() -> {
				helper.assertTrue(filter.getStatus() == DrumFilterBlockEntity.Status.NO_WASH, "needs wash water: " + filter.getStatus());
				helper.assertTrue(out(helper, AllItems.SODIUM_BICARBONATE_GRAIN.get()) == 0, "no crystals unwashed");
				port.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);
			})
			.thenIdle(80)
			.thenExecute(() -> helper.assertTrue(filter.getStatus() == DrumFilterBlockEntity.Status.FILTRATE_FULL, "waits for the filtrate to go: " + filter.getStatus())),
			() -> {
				FluidStack got = port.drain(Integer.MAX_VALUE, FluidAction.EXECUTE);
				if (!got.isEmpty()) {
					var state = Mixture.engineSolution(got);
					helper.assertTrue(state.solids().isEmpty(), "clear filtrate");
					salt[0] += state.elementTotals().get("Cl") * got.getAmount() / state.referenceMb();
					water[0] += got.getAmount();
				}
				return water[0] == 2250;
			})
			.thenExecute(() -> {
				helper.assertTrue(out(helper, AllItems.SODIUM_BICARBONATE_GRAIN.get()) == 40, "grains " + out(helper, AllItems.SODIUM_BICARBONATE_GRAIN.get()));
				helper.assertTrue(Math.abs(salt[0] - 1) < 1e-6, "all the salt is in the filtrate: " + salt[0]);
			})
			.thenSucceed();
	}

	/** The filter empties straight into a kiln, which turns two bicarbonate into one soda ash. */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 90)
	public static void filteredBicarbonateBecomesSodaAsh(GameTestHelper helper) {
		BlockPos core = new BlockPos(1, 7, 5);
		filter(helper, core, 64);
		for (int i = 0; i < 4; i++) {
			BlockPos section = new BlockPos(4 + i, 4, 5);
			helper.setBlock(section, AllBlocks.ROTARY_KILN.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
			helper.setBlock(section.below(2), com.simibubi.create.AllBlocks.BLAZE_BURNER.get().defaultBlockState().setValue(BlazeBurnerBlock.HEAT_LEVEL, HeatLevel.KINDLED));
			((BlazeBurnerBlockEntity) helper.getBlockEntity(section.below(2))).isCreative = true;
		}
		helper.setBlock(new BlockPos(5, 4, 7), com.simibubi.create.AllBlocks.COGWHEEL.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
		motor(helper, new BlockPos(4, 4, 7), Direction.EAST, 16);
		var kiln = (RotaryKilnBlockEntity) helper.getBlockEntity(new BlockPos(4, 4, 5));
		IFluidHandler port = back(helper, core);
		GameTestFixtures.waitFor(helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(kiln.getTemperature() >= 300, kiln.getTemperature() + " °C"))
			.thenExecute(() -> {
				port.fill(slurry(4, 2000), FluidAction.EXECUTE);
				port.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);
			}), () -> {
				port.drain(Integer.MAX_VALUE, FluidAction.EXECUTE);
				return out(helper, AllItems.SODA_ASH_GRAIN.get()) == 32;
			})
			.thenExecute(() -> helper.assertTrue(out(helper, AllItems.SODIUM_BICARBONATE_GRAIN.get()) == 0, "nothing raw"))
			.thenSucceed();
	}
}
