package com.yu1745.chemicaladdon.gametest;

import java.util.Map;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.reactor.ReactorControllerBlockEntity;
import com.yu1745.chemicaladdon.registry.AllItems;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Saltpeter (plans/near-term.md 原料来源 · 硝石): crude niter converted with KCl, then cooled to crystallise KNO3. */
@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class NiterGameTests {

	private static final ResourceLocation SALTPETER = new ResourceLocation(ChemicalAddon.MODID, "potassium_nitrate");

	@GameTest(template = "empty_15")
	public static void everyVillageHousePoolOffersANiterYard(GameTestHelper helper) {
		var pools = helper.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.TEMPLATE_POOL);
		for (String village : new String[] { "plains", "desert", "savanna", "snowy", "taiga" }) {
			var pool = pools.get(new ResourceLocation("minecraft", "village/" + village + "/houses"));
			helper.assertTrue(pool != null && com.yu1745.chemicaladdon.source.VillageNiterYards.offers(pool),
				village + " villages can build a niter yard");
		}
		var template = helper.getLevel().getStructureManager().get(new ResourceLocation(ChemicalAddon.MODID, "village/niter_yard"));
		helper.assertTrue(template.isPresent(), "the niter yard structure loads");
		helper.succeed();
	}

	@GameTest(template = "empty_15")
	public static void niterBedRotsFeedIntoACrustAShovelScrapesOff(GameTestHelper helper) {
		var pos = new net.minecraft.core.BlockPos(2, 2, 2);
		helper.setBlock(pos, com.yu1745.chemicaladdon.registry.AllBlocks.NITER_BED.get().defaultBlockState());
		var player = helper.makeMockPlayer();
		var abs = helper.absolutePos(pos);
		var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(abs),
			net.minecraft.core.Direction.UP, abs, false);
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(net.minecraft.world.item.Items.ROTTEN_FLESH, 8));
		for (int i = 0; i < 5; i++) {
			helper.getLevel().getBlockState(abs).use(helper.getLevel(), player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
		}
		helper.assertBlockProperty(pos, com.yu1745.chemicaladdon.source.NiterBedBlock.FEED, 4);
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(net.minecraft.world.item.Items.IRON_SHOVEL));
		helper.getLevel().getBlockState(abs).use(helper.getLevel(), player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
		helper.assertItemEntityNotPresent(AllItems.CRUDE_NITER.get(), pos.above(), 2);
		for (int i = 0; i < 4; i++) {
			com.yu1745.chemicaladdon.source.NiterBedBlock.rot(helper.getLevel(), abs);
		}
		helper.assertBlockProperty(pos, com.yu1745.chemicaladdon.source.NiterBedBlock.CRUST, 4);
		helper.getLevel().getBlockState(abs).use(helper.getLevel(), player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
		helper.assertItemEntityPresent(AllItems.CRUDE_NITER.get(), pos.above(), 2);
		helper.assertBlockProperty(pos, com.yu1745.chemicaladdon.source.NiterBedBlock.CRUST, 0);
		helper.succeed();
	}

	/** The old saltpeter works: crude niter + plant ash → chalk drops, saltpeter stays in the hot liquor. */
	@GameTest(template = "empty_15", timeoutTicks = 20 * 90)
	public static void plantAshConvertsCrudeNiterAndChalkDrops(GameTestHelper helper) {
		for (String id : new String[] { "smoking/plant_ash_from_leaves", "smoking/plant_ash_from_kelp" }) {
			helper.assertTrue(helper.getLevel().getRecipeManager().byKey(new ResourceLocation(ChemicalAddon.MODID, id)).isPresent(),
				"recipe " + id + " loads");
		}
		ReactorControllerBlockEntity be = GameTestFixtures.buildReactor5x5x5(helper);
		be.setPinnedTemperature(80);
		be.getTank().fill(GameTestFixtures.declared(1.0, Map.of(), 1000), FluidAction.EXECUTE);
		be.getItems().setStackInSlot(0, new ItemStack(AllItems.CRUDE_NITER.get(), 1));
		be.getItems().setStackInSlot(1, new ItemStack(AllItems.PLANT_ASH.get(), 1));
		var chalk = new ResourceLocation(ChemicalAddon.MODID, "limestone");
		GameTestFixtures.waitFor(helper.startSequence(), () -> be.getItems().getStackInSlot(0).isEmpty()
				&& be.getItems().getStackInSlot(1).isEmpty() && GameTestFixtures.solids(be.getTank()).containsKey(chalk))
			.thenIdle(40)
			.thenExecute(() -> {
				be.setPinnedTemperature(20);
				ChemicalAddon.LOGGER.info("[niter] ash conversion {}", GameTestFixtures.solids(be.getTank()));
			})
			.thenIdle(100)
			.thenExecute(() -> {
				var solids = GameTestFixtures.solids(be.getTank());
				ChemicalAddon.LOGGER.info("[niter] ash conversion cold {}", solids);
				helper.assertTrue(solids.getOrDefault(SALTPETER, 0) > 0, "cooling the converted liquor gives saltpeter: " + solids);
			})
			.thenSucceed();
	}

	@GameTest(template = "empty_15", timeoutTicks = 20 * 90)
	public static void hotConversionLiquorGrowsSaltpeterOnCooling(GameTestHelper helper) {
		ReactorControllerBlockEntity be = GameTestFixtures.buildReactor5x5x5(helper);
		be.setPinnedTemperature(80);
		be.getTank().fill(GameTestFixtures.declared(1.0, Map.of("KCl", 3.0), 1000), FluidAction.EXECUTE);
		be.getItems().setStackInSlot(0, new ItemStack(AllItems.CRUDE_NITER.get(), 1));
		be.getItems().setStackInSlot(1, new ItemStack(AllItems.CRUDE_NITER.get(), 1));
		GameTestFixtures.waitFor(helper.startSequence(), () -> be.getItems().getStackInSlot(0).isEmpty()
				&& be.getItems().getStackInSlot(1).isEmpty())
			.thenIdle(60)
			.thenExecute(() -> {
				var solids = GameTestFixtures.solids(be.getTank());
				ChemicalAddon.LOGGER.info("[niter] hot {}", solids);
				helper.assertFalse(solids.containsKey(SALTPETER), "hot liquor holds the saltpeter: " + solids);
				be.setPinnedTemperature(20);
			})
			.thenWaitUntil(() -> {
				var solids = GameTestFixtures.solids(be.getTank());
				helper.assertTrue(solids.getOrDefault(SALTPETER, 0) > 0, "cooling crystallises saltpeter: " + solids);
			})
			.thenIdle(40)
			.thenExecute(() -> ChemicalAddon.LOGGER.info("[niter] cold {}", GameTestFixtures.solids(be.getTank())))
			.thenSucceed();
	}
}
