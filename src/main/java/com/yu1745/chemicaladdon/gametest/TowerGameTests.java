package com.yu1745.chemicaladdon.gametest;

import java.util.Map;
import java.util.Set;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.fluid.Temperature;
import com.yu1745.chemicaladdon.reactor.TowerControllerBlockEntity;
import com.yu1745.chemicaladdon.registry.AllBlocks;
import com.yu1745.chemicaladdon.registry.AllFluids;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** L4 segmented tower (plans/near-term.md, L4 积木式分段塔). */
@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class TowerGameTests {

	@GameTest(template = "empty_15")
	public static void traysDivideTheTowerIntoStages(GameTestHelper helper) {
		TowerControllerBlockEntity tower = buildTower(helper, 9, Set.of(3, 6), Set.of());
		var stages = tower.getStages();
		helper.assertTrue(stages.size() == 3, "two tray layers make three stages (got " + stages.size() + ")");
		helper.assertTrue(tower.stageCapacity(stages.get(0)) == 27000 && tower.stageCapacity(stages.get(1)) == 18000
			&& tower.stageCapacity(stages.get(2)) == 18000, "capacity = 3x3 interior x stage height x 1000 mB");
		helper.assertTrue(tower.getTank().getTankCapacity(0) == 27000, "the vessel tank is the bottom stage");
		helper.succeed();
	}

	@GameTest(template = "empty_15", timeoutTicks = 20 * 30)
	public static void liquidFedAtTheTopOverflowsDown(GameTestHelper helper) {
		TowerControllerBlockEntity tower = buildTower(helper, 9, Set.of(3, 6), Set.of());
		IFluidHandler port = port(helper, tower);
		int filled = port.fill(GameTestFixtures.declared(12.0, Map.of(), 12000), FluidAction.EXECUTE);
		helper.assertTrue(filled == 12000, "the top stage takes the feed");
		helper.assertTrue(tower.getTank().getTotalAmount() == 0, "nothing goes straight to the bottom");
		GameTestFixtures.waitFor(helper.startSequence(), () -> tower.getTank().getTotalAmount() >= 12000 - 2 * 900)
			.thenExecute(() -> helper.assertTrue(tower.getStages().get(2).tank.getTotalAmount() <= 900
				&& tower.getStages().get(1).tank.getTotalAmount() <= 900, "upper stages keep only a shallow holdup"))
			.thenSucceed();
	}

	@GameTest(template = "empty_15", timeoutTicks = 20 * 30)
	public static void insolubleGasRisesToTheTop(GameTestHelper helper) {
		TowerControllerBlockEntity tower = buildTower(helper, 9, Set.of(3, 6), Set.of());
		IFluidHandler port = port(helper, tower);
		port.fill(new FluidStack(AllFluids.HYDROGEN.get().getSource(), 500), FluidAction.EXECUTE);
		helper.assertTrue(gas(tower.getTank()) == 500, "gas enters the bottom stage");
		GameTestFixtures.waitFor(helper.startSequence(), () -> gas(tower.topTank()) == 500)
			.thenExecute(() -> {
				FluidStack out = port.drain(new FluidStack(AllFluids.HYDROGEN.get().getSource(), 500), FluidAction.EXECUTE);
				helper.assertTrue(out.getAmount() == 500, "gas is drawn off the top");
			})
			.thenSucceed();
	}

	@GameTest(template = "empty_15", timeoutTicks = 20 * 60)
	public static void jacketCoolsItsStage(GameTestHelper helper) {
		TowerControllerBlockEntity tower = buildTower(helper, 9, Set.of(3, 6), Set.of(4, 5));
		helper.assertTrue(tower.getStages().get(1).jacket && !tower.getStages().get(2).jacket, "jacket sits on stage 2");
		for (int s = 1; s <= 2; s++) {
			var stack = GameTestFixtures.declared(1.0, Map.of(), 1000);
			Temperature.set(stack, 80);
			tower.getStages().get(s).tank.fill(stack, FluidAction.EXECUTE);
		}
		GameTestFixtures.waitFor(helper.startSequence(), () -> tower.getStages().get(1).temperature() <= 30)
			.thenExecute(() -> helper.assertTrue(tower.getStages().get(2).temperature() >= 60,
				"the unjacketed stage stays hot (" + tower.getStages().get(2).temperature() + " °C)"))
			.thenSucceed();
	}

	/** Solvay carbonation: ammoniated brine down the tower, CO2 up from the bottom, sodium bicarbonate comes out. */
	@GameTest(template = "empty_15", timeoutTicks = 20 * 120)
	public static void carbonatingAmmoniatedBrineGivesBicarbonate(GameTestHelper helper) {
		TowerControllerBlockEntity tower = buildTower(helper, 9, Set.of(3, 6), Set.of(1, 2));
		IFluidHandler port = port(helper, tower);
		port.fill(GameTestFixtures.declared(1.0, Map.of("NaCl", 5.0, "NH3", 5.0), 1000), FluidAction.EXECUTE);
		var soda = new net.minecraft.resources.ResourceLocation(ChemicalAddon.MODID, "sodium_bicarbonate");
		GameTestFixtures.waitFor(helper.startSequence(), () -> {
				if (gas(tower.getTank()) < 2000) {
					port.fill(new FluidStack(AllFluids.CARBON_DIOXIDE.get().getSource(), 1000), FluidAction.EXECUTE);
				}
				return tower.getStages().stream().anyMatch(s -> GameTestFixtures.solids(s.tank).getOrDefault(soda, 0) > 0);
			})
			.thenSucceed();
	}

	/** Assembled shells round their four vertical corner columns off; a breach squares them again. */
	@GameTest(template = "empty_15")
	public static void cornersChamferWhileAssembled(GameTestHelper helper) {
		TowerControllerBlockEntity tower = buildTower(helper, 4, Set.of(), Set.of());
		var chamfer = com.yu1745.chemicaladdon.reactor.VesselCasingBlock.CHAMFER;
		helper.assertTrue(helper.getBlockState(new BlockPos(4, 3, 4)).getValue(chamfer) == 1, "south-east corner");
		helper.assertTrue(helper.getBlockState(new BlockPos(0, 3, 0)).getValue(chamfer) == 3, "north-west corner");
		helper.assertTrue(helper.getBlockState(new BlockPos(0, 1, 4)).getValue(chamfer) == 2, "floor corners too");
		helper.assertTrue(helper.getBlockState(new BlockPos(2, 3, 4)).getValue(chamfer) == 0, "wall middle stays square");
		helper.setBlock(new BlockPos(2, 3, 4), net.minecraft.world.level.block.Blocks.AIR);
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(!tower.isAssembled(), "a hole in the wall breaks the tower");
			helper.assertTrue(helper.getBlockState(new BlockPos(4, 3, 4)).getValue(chamfer) == 0, "corners square up again");
			helper.succeed();
		});
	}

	@GameTest(template = "empty_15")
	public static void towerRecipesLoad(GameTestHelper helper) {
		for (String id : java.util.List.of("crafting/tower_controller", "crafting/tower_tray", "crafting/tower_jacket")) {
			helper.assertTrue(helper.getLevel().getRecipeManager()
				.byKey(new net.minecraft.resources.ResourceLocation(ChemicalAddon.MODID, id)).isPresent(), "recipe " + id + " loads");
		}
		helper.succeed();
	}

	private static int gas(com.yu1745.chemicaladdon.reactor.ReactorTank tank) {
		return tank.getFluids().stream().filter(com.yu1745.chemicaladdon.fluid.Miscibility::isGas)
			.mapToInt(FluidStack::getAmount).sum();
	}

	private static IFluidHandler port(GameTestHelper helper, TowerControllerBlockEntity tower) {
		return tower.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH).orElseThrow(IllegalStateException::new);
	}

	/** 5x5 steel tower with {@code rings} interior layers, tray layers and jacketed wall rings (ring 0 = lowest). */
	static TowerControllerBlockEntity buildTower(GameTestHelper helper, int rings, Set<Integer> trays, Set<Integer> jackets) {
		BlockState steel = AllBlocks.VESSEL_STEEL.get().defaultBlockState();
		BlockState jacket = AllBlocks.TOWER_JACKET.get().defaultBlockState();
		BlockState tray = AllBlocks.TOWER_TRAY.get().defaultBlockState();
		int top = 2 + rings;
		for (int x = 0; x <= 4; x++) for (int y = 1; y <= top; y++) for (int z = 0; z <= 4; z++) {
			boolean wall = x == 0 || x == 4 || z == 0 || z == 4;
			int ring = y - 2;
			if (y == 1 || y == top) {
				helper.setBlock(new BlockPos(x, y, z), steel);
			} else if (wall) {
				if (!(x == 2 && y == 2 && z == 0)) {
					helper.setBlock(new BlockPos(x, y, z), jackets.contains(ring) ? jacket : steel);
				}
			} else if (trays.contains(ring)) {
				helper.setBlock(new BlockPos(x, y, z), tray);
			}
		}
		helper.setBlock(new BlockPos(2, 2, 0), AllBlocks.TOWER_CONTROLLER.get().defaultBlockState());
		TowerControllerBlockEntity be = (TowerControllerBlockEntity) helper.getBlockEntity(new BlockPos(2, 2, 0));
		helper.assertTrue(be.tryAssemble().ok(), "the tower assembles");
		return be;
	}
}
