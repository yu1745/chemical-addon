package com.yu1745.chemicaladdon.gametest;

import java.util.Map;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.reactor.ReactorControllerBlockEntity;
import com.yu1745.chemicaladdon.registry.AllBlocks;
import com.yu1745.chemicaladdon.registry.AllFluids;
import com.yu1745.chemicaladdon.registry.AllItems;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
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
		var still = GameTestFixtures.buildStirredReactor(helper, AllBlocks.VESSEL_STEEL.get().defaultBlockState());
		still.getTank().fill(GameTestFixtures.declared(1.0, Map.of("NH4Cl", 2.0), 1000), FluidAction.EXECUTE);
		still.getItems().setStackInSlot(0, new ItemStack(AllItems.SLAKED_LIME.get(), 1));
		still.setPinnedTemperature(95);
		var ammonia = new FluidStack(AllFluids.AMMONIA.get().getSource(), 500);
		int[] collected = {0};
		GameTestFixtures.waitFor(helper.startSequence(), () -> {
			collected[0] += still.getTank().drain(ammonia, FluidAction.EXECUTE).getAmount();
			return collected[0] >= 500;
		}).thenSucceed();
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
}
