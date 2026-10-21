package com.yu1745.chemicaladdon.gametest;

import javax.annotation.Nullable;

import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlockEntity;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.reactor.CatalystTrayBlockEntity;
import com.yu1745.chemicaladdon.reactor.FurnaceControllerBlockEntity;
import com.yu1745.chemicaladdon.reactor.ReactorControllerBlockEntity;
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
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** L2 sulfuric acid (plans/near-term.md, 核心产线 L2): sulfur → SO₂ / SO₃ in the kiln, SO₃ into water. */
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

	@GameTest(template = "empty_15", timeoutTicks = 20 * 30)
	public static void sulfurTrioxideMakesWaterStronglyAcid(GameTestHelper helper) {
		ReactorControllerBlockEntity be = GameTestFixtures.buildReactor5x5x5(helper);
		be.getTank().fill(GameTestFixtures.declared(1.0, java.util.Map.of(), 1000), FluidAction.EXECUTE);
		be.getTank().fill(new FluidStack(AllFluids.SULFUR_TRIOXIDE.get().getSource(), 200), FluidAction.EXECUTE);
		GameTestFixtures.waitFor(helper.startSequence(),
				() -> gasMb(be, AllFluids.SULFUR_TRIOXIDE.get().getSource()) == 0 && be.getPh() <= 1)
			.thenSucceed();
	}

	@GameTest(template = "empty_15", timeoutTicks = 20 * 40)
	public static void absorbingSulfurTrioxideHeatsTheAcid(GameTestHelper helper) {
		ReactorControllerBlockEntity be = GameTestFixtures.buildReactor5x5x5(helper);
		be.getTank().fill(GameTestFixtures.declared(1.0, java.util.Map.of(), 1000), FluidAction.EXECUTE);
		be.getTank().fill(new FluidStack(AllFluids.SULFUR_TRIOXIDE.get().getSource(), 300), FluidAction.EXECUTE);
		int[] peak = new int[1];
		GameTestFixtures.waitFor(helper.startSequence(), () -> {
				peak[0] = Math.max(peak[0], be.getTemperature());
				return gasMb(be, AllFluids.SULFUR_TRIOXIDE.get().getSource()) == 0;
			})
			.thenIdle(20)
			.thenExecute(() -> {
				peak[0] = Math.max(peak[0], be.getTemperature());
				helper.assertTrue(peak[0] >= 30, "0.3 mol SO3 into a bucket of water heats it well above ambient (peak "
					+ peak[0] + " °C)");
			})
			.thenSucceed();
	}

	/** Roasted copper (CuO) dissolves in sulfuric acid: the start of the copper sulfate route. */
	@GameTest(template = "empty_15", timeoutTicks = 20 * 30)
	public static void copperOxideDissolvesInSulfuricAcid(GameTestHelper helper) {
		ReactorControllerBlockEntity be = GameTestFixtures.buildReactor5x5x5(helper);
		be.getTank().fill(GameTestFixtures.declared(1.0, java.util.Map.of("H2SO4", 1.0), 1000), FluidAction.EXECUTE);
		be.getItems().setStackInSlot(0, new ItemStack(AllItems.COPPER_OXIDE.get()));
		var cuo = new net.minecraft.resources.ResourceLocation(ChemicalAddon.MODID, "copper_oxide");
		boolean[] fed = new boolean[1];
		GameTestFixtures.waitFor(helper.startSequence(), () -> {
				fed[0] |= GameTestFixtures.solids(be.getTank()).containsKey(cuo);
				return be.getItems().getStackInSlot(0).isEmpty() && !GameTestFixtures.solids(be.getTank()).containsKey(cuo);
			})
			.thenSucceed();
	}

	@GameTest(template = "empty_15", timeoutTicks = 20 * 60)
	public static void copperSulfateCrystallisesFromAnEvaporatingPool(GameTestHelper helper) {
		helper.getLevel().setDayTime(1000);
		helper.getLevel().setWeatherParameters(6000, 0, false, false);
		var pool = GameTestFixtures.buildBasin(helper, BlockPos.ZERO, 7, 1);
		pool.openSkyForTest();
		pool.getTank().fill(GameTestFixtures.declared(1.0, java.util.Map.of("CuSO4", 1.0), 1000), FluidAction.EXECUTE);
		var blue = new net.minecraft.resources.ResourceLocation(ChemicalAddon.MODID, "copper_sulfate");
		GameTestFixtures.waitFor(helper.startSequence(), () -> GameTestFixtures.solids(pool.getTank()).containsKey(blue))
			.thenSucceed();
	}

	@GameTest(template = "empty_15")
	public static void copperSulfateAgesCopperOneStage(GameTestHelper helper) {
		BlockPos pos = new BlockPos(2, 2, 2);
		helper.setBlock(pos, net.minecraft.world.level.block.Blocks.COPPER_BLOCK.defaultBlockState());
		helper.assertTrue(com.yu1745.chemicaladdon.item.CopperPatina.age(helper.getLevel(), helper.absolutePos(pos)), "fresh copper ages");
		helper.assertBlockPresent(net.minecraft.world.level.block.Blocks.EXPOSED_COPPER, pos);
		helper.setBlock(pos, net.minecraft.world.level.block.Blocks.WAXED_COPPER_BLOCK.defaultBlockState());
		helper.assertFalse(com.yu1745.chemicaladdon.item.CopperPatina.age(helper.getLevel(), helper.absolutePos(pos)), "wax protects copper");
		helper.succeed();
	}

	@GameTest(template = "empty_15", timeoutTicks = 20 * 60)
	public static void boneAshAcidulatesToGypsumAndSuperphosphate(GameTestHelper helper) {
		ReactorControllerBlockEntity be = GameTestFixtures.buildReactor5x5x5(helper);
		be.getTank().fill(GameTestFixtures.declared(1.0, java.util.Map.of("H2SO4", 1.0), 1000), FluidAction.EXECUTE);
		be.getItems().setStackInSlot(0, new ItemStack(AllItems.BONE_ASH.get()));
		var gypsum = new net.minecraft.resources.ResourceLocation(ChemicalAddon.MODID, "gypsum");
		var superphosphate = new net.minecraft.resources.ResourceLocation(ChemicalAddon.MODID, "superphosphate");
		GameTestFixtures.waitFor(helper.startSequence(), () -> {
				var solids = GameTestFixtures.solids(be.getTank());
				ChemicalAddon.LOGGER.info("[superphosphate] pH {} solids {}", be.getPh(), solids);
				return solids.containsKey(gypsum) && solids.containsKey(superphosphate);
			})
			.thenSucceed();
	}

	/**
	 * Wet process: excess acid takes the bone ash apart and only gypsum drops; the
	 * clear phosphoric liquor, limed in a second pool, gives superphosphate pure
	 * enough to rake out as items.
	 */
	@GameTest(template = "empty_15", timeoutTicks = 20 * 120)
	public static void wetProcessGivesPureSuperphosphate(GameTestHelper helper) {
		var gypsum = new net.minecraft.resources.ResourceLocation(ChemicalAddon.MODID, "gypsum");
		var superphosphate = new net.minecraft.resources.ResourceLocation(ChemicalAddon.MODID, "superphosphate");
		var ashId = new net.minecraft.resources.ResourceLocation(ChemicalAddon.MODID, "bone_ash");
		ReactorControllerBlockEntity be = GameTestFixtures.buildReactor5x5x5(helper);
		be.getTank().fill(GameTestFixtures.declared(5.0, java.util.Map.of("H2SO4", 4.9), 5000), FluidAction.EXECUTE);
		be.getItems().setStackInSlot(0, new ItemStack(AllItems.BONE_ASH.get()));
		FluidStack[] liquor = new FluidStack[1];
		GameTestFixtures.waitFor(helper.startSequence(), () -> {
				var solids = GameTestFixtures.solids(be.getTank());
				return be.getItems().getStackInSlot(0).isEmpty() && solids.containsKey(gypsum) && !solids.containsKey(ashId);
			})
			.thenIdle(40)
			.thenExecute(() -> {
				var solids = GameTestFixtures.solids(be.getTank());
				ChemicalAddon.LOGGER.info("[wet] digest pH {} solids {}", be.getPh(), solids);
				helper.assertFalse(solids.containsKey(superphosphate), "excess acid keeps the phosphate dissolved: " + solids);
				// settle and decant (a settling pool or filter press in the world): the clear
				// phosphoric liquor goes on, the gypsum stays
				be.getTank().settleSuspended(Long.MAX_VALUE, FluidAction.EXECUTE);
				liquor[0] = be.getTank().decantClear(Integer.MAX_VALUE, FluidAction.EXECUTE);
				ChemicalAddon.LOGGER.info("[wet] liquor {} mB, clear available {}", liquor[0].getAmount(), be.getTank().clearLiquidAvailable());
				be.getTank().clear();
				be.getTank().fill(liquor[0], FluidAction.EXECUTE);
				be.getTank().fill(GameTestFixtures.declared(0.5, java.util.Map.of("Ca(OH)2", 2.0), 500), FluidAction.EXECUTE);
			})
			.thenWaitUntil(() -> {
				var solids = GameTestFixtures.solids(be.getTank());
				helper.assertTrue(solids.getOrDefault(superphosphate, 0) > 0, "liming drops superphosphate: " + solids);
			})
			.thenIdle(40)
			.thenExecute(() -> {
				var solids = GameTestFixtures.solids(be.getTank());
				ChemicalAddon.LOGGER.info("[wet] limed pH {} solids {}", be.getPh(), solids);
				int total = solids.values().stream().mapToInt(Integer::intValue).sum();
				helper.assertTrue(solids.getOrDefault(superphosphate, 0) >= 0.95 * total,
					"near-stoichiometric acid and lime give rakeable superphosphate: " + solids);
			})
			.thenSucceed();
	}

	/** Sulfur from coal and magma, pyrite from iron ore (crushing wheels), pyrite roasting back to iron. */
	@GameTest(template = "empty_15")
	public static void sulfurSourceRecipesLoad(GameTestHelper helper) {
		var recipes = helper.getLevel().getRecipeManager();
		for (String id : java.util.List.of("chemicaladdon:crushing/coal_sulfur", "chemicaladdon:crushing/magma_sulfur",
			"chemicaladdon:calcination/pyrite_roasting", "chemicaladdon:calcination/sulfur_contact",
			"chemicaladdon:calcination/copper_roasting", "chemicaladdon:mixing/black_powder")) {
			helper.assertTrue(recipes.byKey(new net.minecraft.resources.ResourceLocation(id)).isPresent(), "recipe " + id + " loads");
		}
		var ironOre = recipes.byKey(new net.minecraft.resources.ResourceLocation("create:crushing/iron_ore")).orElseThrow();
		helper.assertTrue(ironOre instanceof com.simibubi.create.content.processing.recipe.ProcessingRecipe<?> p
			&& p.getRollableResults().stream().anyMatch(r -> r.getStack().is(AllItems.PYRITE.get())),
			"crushing iron ore yields pyrite (our override of Create's recipe wins)");
		helper.succeed();
	}

	private static int gasMb(com.yu1745.chemicaladdon.vessel.VesselBlockEntity vessel, Fluid fluid) {
		return vessel.getTank().getFluids().stream().filter(f -> f.getFluid().isSame(fluid)).mapToInt(FluidStack::getAmount).sum();
	}

	/** 3×3×5 copper kiln at x 1..3, seething burner under the hearth, optional loaded vanadium tray in the north wall. */
	private static FurnaceControllerBlockEntity buildKiln(GameTestHelper helper, boolean tray) {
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
