package com.yu1745.chemicaladdon.gametest;

import java.util.Map;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.reactor.ReactorControllerBlockEntity;
import com.yu1745.chemicaladdon.registry.AllBlocks;
import com.yu1745.chemicaladdon.registry.AllFluids;
import com.yu1745.chemicaladdon.registry.AllItems;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** L4 Solvay loop (plans/near-term.md, 核心产线 L4): ammonia recovery and the soda ash / CaCl2 consumers. */
@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class SolvayGameTests {

	/** Mother liquor (NH4Cl) + slaked lime, heated in a sealed still: ammonia comes back as gas, CaCl2 stays. */
	@GameTest(template = "empty_15", timeoutTicks = 20 * 60)
	public static void limeReleasesAmmoniaFromMotherLiquor(GameTestHelper helper) {
		ReactorControllerBlockEntity still = GameTestFixtures.buildReactor5x5x5Of(helper, AllBlocks.VESSEL_STEEL.get().defaultBlockState());
		still.getTank().fill(GameTestFixtures.declared(1.0, Map.of("NH4Cl", 2.0), 1000), FluidAction.EXECUTE);
		still.getItems().setStackInSlot(0, new ItemStack(AllItems.SLAKED_LIME.get(), 1));
		still.setPinnedTemperature(95);
		GameTestFixtures.waitFor(helper.startSequence(), () -> {
			return gasMb(still) >= 500;
		}).thenSucceed();
	}

	@GameTest(template = "empty_15")
	public static void calciumChlorideThawsSnowAndIce(GameTestHelper helper) {
		helper.setBlock(new BlockPos(3, 1, 3), Blocks.ICE);
		helper.setBlock(new BlockPos(4, 1, 3), Blocks.SNOW_BLOCK);
		helper.setBlock(new BlockPos(5, 2, 3), Blocks.SNOW);
		int thawed = com.yu1745.chemicaladdon.item.DeIcingSalt.melt(helper.getLevel(), helper.absolutePos(new BlockPos(4, 1, 3)));
		helper.assertTrue(thawed == 3, "ice, snow block and snow layer all thaw (got " + thawed + ")");
		helper.assertBlockPresent(Blocks.WATER, new BlockPos(3, 1, 3));
		helper.succeed();
	}

	@GameTest(template = "empty_15", timeoutTicks = 400)
	public static void saltedPatchStaysIceFree(GameTestHelper helper) {
		BlockPos centre = new BlockPos(4, 1, 4);
		var salted = com.yu1745.chemicaladdon.item.DeIcingSalt.Salted.of(helper.getLevel());
		salted.add(helper.absolutePos(centre), helper.getLevel().getGameTime() + 1000);
		helper.setBlock(new BlockPos(5, 1, 4), Blocks.ICE);
		GameTestFixtures.waitFor(helper.startSequence(), () -> helper.getBlockState(new BlockPos(5, 1, 4)).is(Blocks.WATER))
			.thenSucceed();
	}

	@GameTest(template = "empty_15")
	public static void sodaGlassRecipeLoads(GameTestHelper helper) {
		helper.assertTrue(helper.getLevel().getRecipeManager()
			.byKey(new ResourceLocation(ChemicalAddon.MODID, "mixing/soda_glass")).isPresent(), "soda glass recipe loads");
		helper.assertTrue(helper.getLevel().getRecipeManager()
			.byKey(new ResourceLocation(ChemicalAddon.MODID, "crafting/chemical_glass_pane")).isPresent(), "glass pane recipe loads");
		helper.succeed();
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

	private static int gasMb(ReactorControllerBlockEntity be) {
		return be.getTank().getFluids().stream().filter(f -> f.getFluid().isSame(AllFluids.AMMONIA.get().getSource()))
			.mapToInt(FluidStack::getAmount).sum();
	}
}
