package com.yu1745.chemicaladdon.gametest;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.reactor.FurnaceControllerBlockEntity;
import com.yu1745.chemicaladdon.reactor.ReactorControllerBlockEntity;
import com.yu1745.chemicaladdon.registry.AllFluids;
import com.yu1745.chemicaladdon.registry.AllItems;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** L3 lime and coking (plans/near-term.md, 核心产线 L3): coal → coke + coal gas, quicklime slakes hot. */
@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class LimeGameTests {

	@GameTest(template = "empty_15", timeoutTicks = 20 * 90)
	public static void coalCokesIntoCokeAndCoalGas(GameTestHelper helper) {
		FurnaceControllerBlockEntity kiln = SulfuricAcidGameTests.buildKiln(helper, false);
		kiln.getItems().setStackInSlot(0, new ItemStack(net.minecraft.world.item.Items.COAL, 1));
		GameTestFixtures.waitFor(helper.startSequence(), () -> kiln.getItems().getStackInSlot(1).is(AllItems.COKE.get()))
			.thenExecute(() -> {
				helper.assertTrue(SulfuricAcidGameTests.gasMb(kiln, AllFluids.HYDROGEN.get().getSource()) > 0, "coal gas carries hydrogen");
				helper.assertTrue(SulfuricAcidGameTests.gasMb(kiln, AllFluids.AMMONIA.get().getSource()) > 0, "and ammonia");
			})
			.thenSucceed();
	}

	@GameTest(template = "empty_15")
	public static void cokeBurnsThreeTimesAsLongAsCoal(GameTestHelper helper) {
		int coke = ForgeHooks.getBurnTime(new ItemStack(AllItems.COKE.get()), null);
		int coal = ForgeHooks.getBurnTime(new ItemStack(net.minecraft.world.item.Items.COAL), null);
		helper.assertTrue(coke == 3 * coal, "coke " + coke + " vs coal " + coal);
		helper.succeed();
	}

	@GameTest(template = "empty_15", timeoutTicks = 20 * 40)
	public static void slakingQuicklimeHeatsTheWater(GameTestHelper helper) {
		ReactorControllerBlockEntity be = GameTestFixtures.buildReactor5x5x5(helper);
		be.getTank().fill(GameTestFixtures.declared(1.0, java.util.Map.of(), 1000), FluidAction.EXECUTE);
		be.getItems().setStackInSlot(0, new ItemStack(AllItems.QUICKLIME.get(), 1));
		int[] peak = new int[1];
		GameTestFixtures.waitFor(helper.startSequence(), () -> {
				peak[0] = Math.max(peak[0], be.getTemperature());
				return be.getItems().getStackInSlot(0).isEmpty() && peak[0] >= 30;
			})
			.thenExecute(() -> helper.assertTrue(be.getPh() >= 11, "slaked lime water is strongly basic (pH " + be.getPh() + ")"))
			.thenSucceed();
	}

	@GameTest(template = "empty_15")
	public static void limeRecipesLoad(GameTestHelper helper) {
		var recipes = helper.getLevel().getRecipeManager();
		for (String id : java.util.List.of("chemicaladdon:crushing/calcite_limestone", "chemicaladdon:crushing/dripstone_limestone",
			"chemicaladdon:crushing/create_limestone", "chemicaladdon:calcination/coal_coking",
			"chemicaladdon:calcination/limestone", "chemicaladdon:mixing/steel_casing")) {
			helper.assertTrue(recipes.byKey(new ResourceLocation(id)).isPresent(), "recipe " + id + " loads");
		}
		helper.succeed();
	}
}
