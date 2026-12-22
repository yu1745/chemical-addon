package com.yu1745.chemicaladdon.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.reactor.ReactorControllerBlockEntity;
import com.yu1745.chemicaladdon.reactor.SettlingBasinBlockEntity;
import com.yu1745.chemicaladdon.registry.AllItems;
import com.yu1745.chemicaladdon.source.SeawaterIntakeBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** L1 sea salt (plans/near-term.md, 核心产线 L1): crude brine purification. */
@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class SaltLineGameTests {

	private static final ResourceLocation LIMESTONE = new ResourceLocation(ChemicalAddon.MODID, "limestone");
	private static final ResourceLocation ROCK_SALT = new ResourceLocation(ChemicalAddon.MODID, "rock_salt");
	private static final ResourceLocation GYPSUM = new ResourceLocation(ChemicalAddon.MODID, "gypsum");
	private static final ResourceLocation POTASH = new ResourceLocation(ChemicalAddon.MODID, "potassium_chloride");
	private static final ResourceLocation BRUCITE = new ResourceLocation(ChemicalAddon.MODID, "magnesium_hydroxide");

	/**
	 * The whole manual L1 line: a concentrator pond takes seawater down to a fifth
	 * (gypsum drops out), its clear brine goes to a crystalliser pond, which grows
	 * rock salt; the bittern is drawn off before the potash comes, and a shovel
	 * rakes out pure rock salt.
	 */
	@GameTest(template = "empty_15", timeoutTicks = 20 * 200)
	public static void twoPondsTurnSeawaterIntoPureRockSalt(GameTestHelper helper) {
		helper.getLevel().setDayTime(1000);
		helper.getLevel().setWeatherParameters(6000, 0, false, false);
		SettlingBasinBlockEntity concentrator = GameTestFixtures.buildBasin(helper, BlockPos.ZERO, 7, 1);
		SettlingBasinBlockEntity crystalliser = GameTestFixtures.buildBasin(helper, new BlockPos(7, 0, 0), 7, 1);
		concentrator.openSkyForTest(16);
		crystalliser.openSkyForTest(4);
		concentrator.getTank().fill(SeawaterIntakeBlockEntity.seawater(6000), FluidAction.EXECUTE);
		GameTestFixtures.waitFor(helper.startSequence(), () -> concentrator.getTank().getTotalAmount() <= 1200)
			.thenExecute(() -> {
				var solids = GameTestFixtures.solids(concentrator.getTank());
				helper.assertTrue(concentrator.getSun() == SettlingBasinBlockEntity.Sun.SUNNY,
					"the open concentrator receives sunlight");
				helper.assertTrue(solids.getOrDefault(GYPSUM, 0) > 0 && !solids.containsKey(ROCK_SALT),
					"gypsum must crystallise before rock salt " + solids);
				moveClearLiquor(concentrator, crystalliser);
			})
			.thenWaitUntil(() -> {
				int salt = GameTestFixtures.solids(crystalliser.getTank()).getOrDefault(ROCK_SALT, 0);
				helper.assertTrue(salt >= 1500, "crystallising rock salt: " + GameTestFixtures.solids(crystalliser.getTank())
					+ ", sun " + crystalliser.getSun() + ", " + crystalliser.getTank().getTotalAmount() + " mB, "
					+ crystalliser.getBaume() + " °Bé");
			})
			.thenExecute(() -> {
				helper.assertFalse(GameTestFixtures.solids(crystalliser.getTank()).containsKey(POTASH),
					"rock salt is harvested before the bittern stage: " + GameTestFixtures.solids(crystalliser.getTank()));
				// draw off the bittern through the side overflow, then let the bed settle
				crystalliser.getTank().decantClear(Integer.MAX_VALUE, FluidAction.EXECUTE);
			})
			.thenIdle(60)
			.thenExecute(() -> {
				ChemicalAddon.LOGGER.info("[salt-line] bed {}", GameTestFixtures.solids(crystalliser.getTank()));
				List<ItemStack> raked = new ArrayList<>();
				crystalliser.scoopSediment(raked::add, raked::add);
				ChemicalAddon.LOGGER.info("[salt-line] raked {}", raked);
				helper.assertTrue(raked.stream().anyMatch(s -> s.is(AllItems.ROCK_SALT.get())),
					"the shovel brings out pure rock salt: " + raked);
			})
			.thenSucceed();
	}

	private static void moveClearLiquor(SettlingBasinBlockEntity from, SettlingBasinBlockEntity to) {
		var brine = from.getTank().decantClear(Integer.MAX_VALUE, FluidAction.EXECUTE);
		to.getTank().fill(brine, FluidAction.EXECUTE);
	}

	/** Every L1 product has a vanilla-facing consumer (plans/near-term.md: 产物都有消费端). */
	@GameTest(template = "empty_15")
	public static void saltLineProductsHaveConsumers(GameTestHelper helper) {
		var recipes = helper.getLevel().getRecipeManager();
		for (String id : List.of("mixing/salt_cured_leather", "mixing/gypsum_plaster", "mixing/potash_fertilizer", "mixing/compound_fertilizer")) {
			helper.assertTrue(recipes.byKey(new ResourceLocation(ChemicalAddon.MODID, id)).isPresent(), "recipe " + id + " loads");
		}
		helper.succeed();
	}

	@GameTest(template = "empty_15")
	public static void potashFertilizerGrowsSugarCaneThatBoneMealCannot(GameTestHelper helper) {
		BlockPos sand = new BlockPos(2, 1, 2);
		helper.setBlock(sand, net.minecraft.world.level.block.Blocks.SAND.defaultBlockState());
		helper.setBlock(sand.east(), net.minecraft.world.level.block.Blocks.WATER.defaultBlockState());
		helper.setBlock(sand.above(), net.minecraft.world.level.block.Blocks.SUGAR_CANE.defaultBlockState());
		boolean grew = com.yu1745.chemicaladdon.item.PotashFertilizerItem.grow(helper.getLevel(), helper.absolutePos(sand.above()));
		helper.assertTrue(grew, "potash fertilizer works on sugar cane");
		helper.assertBlockPresent(net.minecraft.world.level.block.Blocks.SUGAR_CANE, sand.above(2));
		helper.succeed();
	}

	/** Salt ore generates everywhere in the overworld, with an extra vein feature under desert, badlands and beaches. */
	@GameTest(template = "empty_15")
	public static void saltOreIsInOverworldGenerationAndRicherInDeserts(GameTestHelper helper) {
		var access = helper.getLevel().registryAccess();
		var biomes = access.registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
		var common = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.PLACED_FEATURE,
			new ResourceLocation(ChemicalAddon.MODID, "salt_ore"));
		var rich = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.PLACED_FEATURE,
			new ResourceLocation(ChemicalAddon.MODID, "salt_ore_rich"));
		java.util.function.BiPredicate<net.minecraft.resources.ResourceKey<net.minecraft.world.level.biome.Biome>,
			net.minecraft.resources.ResourceKey<net.minecraft.world.level.levelgen.placement.PlacedFeature>> has = (biome, feature) ->
			biomes.getOrThrow(biome).getGenerationSettings().features().stream()
				.anyMatch(step -> step.stream().anyMatch(h -> h.is(feature)));
		helper.assertTrue(has.test(net.minecraft.world.level.biome.Biomes.PLAINS, common), "plains carry salt ore");
		helper.assertTrue(!has.test(net.minecraft.world.level.biome.Biomes.PLAINS, rich), "plains have no rich veins");
		helper.assertTrue(has.test(net.minecraft.world.level.biome.Biomes.DESERT, rich), "deserts carry rich salt veins");
		helper.assertTrue(has.test(net.minecraft.world.level.biome.Biomes.BEACH, rich), "beaches carry rich salt veins");
		helper.succeed();
	}

	@GameTest(template = "empty_15")
	public static void noviceFishermenSellRockSalt(GameTestHelper helper) {
		var novice = net.minecraft.world.entity.npc.VillagerTrades.TRADES
			.get(net.minecraft.world.entity.npc.VillagerProfession.FISHERMAN).get(1);
		helper.assertTrue(java.util.Arrays.asList(novice).contains(com.yu1745.chemicaladdon.source.SaltTrades.FISHERMAN_SALT),
			"the novice fisherman offers rock salt");
		helper.succeed();
	}

	/** Crude sea-salt brine keeps some Ca and Mg; slaked lime drops the Mg, soda ash the Ca. */
	@GameTest(template = "empty_15", timeoutTicks = 20 * 30)
	public static void limeAndSodaAshStripCalciumAndMagnesiumFromCrudeBrine(GameTestHelper helper) {
		ReactorControllerBlockEntity be = GameTestFixtures.buildReactor5x5x5(helper);
		be.getTank().fill(GameTestFixtures.declared(1.0, Map.of("NaCl", 4.0, "CaSO4", 0.03, "MgCl2", 0.05), 1000),
			FluidAction.EXECUTE);
		be.getTank().fill(GameTestFixtures.declared(0.5, Map.of("Ca(OH)2", 0.02, "Na2CO3", 0.12), 500),
			FluidAction.EXECUTE);
		GameTestFixtures.waitFor(helper.startSequence(), () -> {
				var solids = GameTestFixtures.solids(be.getTank());
				return solids.containsKey(LIMESTONE) && solids.containsKey(BRUCITE);
			})
			.thenExecute(() -> ChemicalAddon.LOGGER.info("[brine] solids {}", GameTestFixtures.solids(be.getTank())))
			.thenSucceed();
	}
}
