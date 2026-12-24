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

	/** P5 from ammoniated brine to clean bicarbonate: carbonated in the tower, pumped into the filter, off as grains. */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 150)
	public static void towerSlurryIsPumpedIntoTheFilter(GameTestHelper helper) {
		var tower = TowerGameTests.buildTower(helper, 9, java.util.Set.of(3, 6), java.util.Set.of(1, 2));
		IFluidHandler sides = tower.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH).orElseThrow(AssertionError::new);
		Runnable brine = () -> sides.fill(GameTestFixtures.declared(.1, Map.of("NaCl", .5, "NH3", .5), 100), FluidAction.EXECUTE);
		BlockPos core = new BlockPos(6, 2, 2);
		var filter = filter(helper, core, 64);
		// the pump sits between tower and filter; cogwheels beside it bring in the drive
		helper.setBlock(new BlockPos(5, 2, 2), com.simibubi.create.AllBlocks.MECHANICAL_PUMP.getDefaultState().setValue(BlockStateProperties.FACING, Direction.EAST));
		for (int z = 3; z <= 5; z++)
			helper.setBlock(new BlockPos(5, 2, z), com.simibubi.create.AllBlocks.COGWHEEL.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
		IFluidHandler port = back(helper, core);
		var soda = new net.minecraft.resources.ResourceLocation(ChemicalAddon.MODID, "sodium_bicarbonate");
		int[] gas = {0};
		java.util.function.BooleanSupplier carbonate = () -> {
			if (tower.getTank().getFluids().stream().filter(com.yu1745.chemicaladdon.fluid.Miscibility::isGas).mapToInt(FluidStack::getAmount).sum() < 2000)
				gas[0] += sides.fill(new FluidStack(com.yu1745.chemicaladdon.registry.AllFluids.CARBON_DIOXIDE.get().getSource(), 1000), FluidAction.EXECUTE);
			// the trays do the carbonating, each some 185 mB of gas a second: brine only trickles in, and not before they are full of gas
			if (helper.getTick() % SECOND == 0 && tower.getStages().size() == 3 && tower.topTank().getTotalAmount() - liquid(tower.topTank()) > 5000) brine.run();
			return GameTestFixtures.solids(tower.getTank()).getOrDefault(soda, 0) > 1500;
		};
		int[] liquor = {0};
		GameTestFixtures.waitFor(helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(carbonate.getAsBoolean(), gas[0] + " mB gas, crystals: " + tower.getStages().stream().map(stage -> GameTestFixtures.solids(stage.tank) + " in " + stage.tank.getFluids().stream().map(fluid -> fluid.getFluid().getFluidType() + " " + fluid.getAmount()).toList() + " of " + stage.tank.getTankCapacity(0)).toList()))
			.thenExecute(() -> motor(helper, new BlockPos(6, 2, 5), Direction.WEST, 128)), () -> {
				carbonate.getAsBoolean();
				port.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);
				liquor[0] += port.drain(Integer.MAX_VALUE, FluidAction.EXECUTE).getAmount();
				return out(helper, AllItems.SODIUM_BICARBONATE_GRAIN.get()) >= 32 && liquor[0] >= 2000;
			})
			.thenExecute(() -> helper.assertTrue(filter.getStatus() != DrumFilterBlockEntity.Status.NO_WASH, "still running"))
			.thenSucceed();
	}

	/** The lime kiln's gas, drawn off its feed end by a pump, carbonates the brine: no bottled carbon dioxide anywhere. */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 150)
	public static void kilnGasCarbonatesTheTower(GameTestHelper helper) {
		var tower = TowerGameTests.buildTower(helper, 9, java.util.Set.of(3, 6), java.util.Set.of(1, 2));
		IFluidHandler sides = tower.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH).orElseThrow(AssertionError::new);
		for (int i = 0; i < 7; i++) {
			BlockPos section = new BlockPos(2 + i, 4, 9);
			helper.setBlock(section, AllBlocks.ROTARY_KILN.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
			if (i < 2) continue;
			helper.setBlock(section.below(2), com.simibubi.create.AllBlocks.BLAZE_BURNER.get().defaultBlockState().setValue(BlazeBurnerBlock.HEAT_LEVEL, HeatLevel.KINDLED));
			((BlazeBurnerBlockEntity) helper.getBlockEntity(section.below(2))).isCreative = true;
		}
		helper.setBlock(new BlockPos(3, 4, 11), com.simibubi.create.AllBlocks.COGWHEEL.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
		motor(helper, new BlockPos(2, 4, 11), Direction.EAST, 16);
		// kiln at z 8-10, tower wall at z 4: pump on the kiln, two pipes to the tower
		BlockPos pump = new BlockPos(2, 4, 7);
		for (int z = 5; z <= 6; z++)
			helper.setBlock(new BlockPos(2, 4, z), com.simibubi.create.AllBlocks.GLASS_FLUID_PIPE.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z));
		helper.setBlock(pump, com.simibubi.create.AllBlocks.MECHANICAL_PUMP.getDefaultState().setValue(BlockStateProperties.FACING, Direction.NORTH));
		helper.setBlock(pump.east(), com.simibubi.create.AllBlocks.COGWHEEL.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z));
		motor(helper, new BlockPos(3, 4, 6), Direction.SOUTH, 256);
		var kiln = (RotaryKilnBlockEntity) helper.getBlockEntity(new BlockPos(2, 4, 9));
		var feed = kiln.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElseThrow(AssertionError::new);
		var soda = new net.minecraft.resources.ResourceLocation(ChemicalAddon.MODID, "sodium_bicarbonate");
		int[] stone = {0};
		GameTestFixtures.waitFor(helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(kiln.getTemperature() == 900, kiln.getTemperature() + " °C, " + kiln.getStatus())), () -> {
				if (stone[0] < 64) stone[0] += 1 - feed.insertItem(0, new net.minecraft.world.item.ItemStack(AllItems.LIMESTONE.get()), false).getCount();
				if (helper.getTick() % SECOND == 0 && tower.getStages().size() == 3 && tower.topTank().getTotalAmount() - liquid(tower.topTank()) > 5000)
					sides.fill(GameTestFixtures.declared(.1, Map.of("NaCl", .5, "NH3", .5), 100), FluidAction.EXECUTE);
				return GameTestFixtures.solids(tower.getTank()).getOrDefault(soda, 0) > 500;
			})
			.thenExecute(() -> helper.assertTrue(out(helper, AllItems.QUICKLIME.get()) > 0, "and the kiln gives quicklime"))
			.thenSucceed();
	}

	private static int liquid(com.yu1745.chemicaladdon.reactor.ReactorTank tank) {
		return tank.getFluids().stream().filter(fluid -> !com.yu1745.chemicaladdon.fluid.Miscibility.isGas(fluid)).mapToInt(FluidStack::getAmount).sum();
	}
}
