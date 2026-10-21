package com.yu1745.chemicaladdon.gametest;

import java.util.Map;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.registry.AllBlocks;
import com.yu1745.chemicaladdon.registry.AllFluids;
import com.yu1745.chemicaladdon.source.EffluentOutfallBlockEntity;
import com.yu1745.chemicaladdon.source.EffluentOutfallBlockEntity.Verdict;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** L6 waste and by-products (plans/near-term.md, 核心产线 L6): the outfall and the gypsum board. */
@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class WasteGameTests {

	@GameTest(template = "empty_15")
	public static void outfallTakesOnlyClearNeutralLiquor(GameTestHelper helper) {
		BlockPos at = new BlockPos(4, 1, 4);
		helper.setBlock(at, AllBlocks.EFFLUENT_OUTFALL.get().defaultBlockState());
		EffluentOutfallBlockEntity outfall = (EffluentOutfallBlockEntity) helper.getBlockEntity(at);
		IFluidHandler in = outfall.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.UP)
			.orElseThrow(AssertionError::new);
		FluidStack brine = GameTestFixtures.declared(1.0, Map.of("NaCl", 1.0), 1000);
		helper.assertTrue(in.fill(brine, FluidAction.EXECUTE) == 1000 && outfall.getLastVerdict() == Verdict.OK,
			"neutral brine is discharged");
		helper.assertTrue(in.fill(GameTestFixtures.declared(1.0, Map.of("HCl", 0.5), 1000), FluidAction.EXECUTE) == 0
			&& outfall.getLastVerdict() == Verdict.ACIDIC, "acid is refused; got " + outfall.getLastVerdict());
		helper.assertTrue(in.fill(GameTestFixtures.declared(1.0, Map.of("NaOH", 0.5), 1000), FluidAction.EXECUTE) == 0
			&& outfall.getLastVerdict() == Verdict.ALKALINE, "caustic is refused; got " + outfall.getLastVerdict());
		helper.assertTrue(in.fill(new FluidStack(AllFluids.CHLORINE.get().getSource(), 100), FluidAction.EXECUTE) == 0
			&& outfall.getLastVerdict() == Verdict.GAS, "gas is refused");
		helper.assertTrue(in.fill(new FluidStack(Fluids.WATER, 500), FluidAction.EXECUTE) == 500
			&& outfall.getDisposedMb() == 1500, "plain water goes too; total " + outfall.getDisposedMb());
		helper.succeed();
	}

	@GameTest(template = "empty_15")
	public static void wasteRecipesLoad(GameTestHelper helper) {
		helper.assertTrue(helper.getLevel().getRecipeManager()
			.byKey(new ResourceLocation(ChemicalAddon.MODID, "crafting/gypsum_board")).isPresent(), "gypsum board recipe loads");
		helper.assertTrue(helper.getLevel().getRecipeManager()
			.byKey(new ResourceLocation(ChemicalAddon.MODID, "crafting/effluent_outfall")).isPresent(), "outfall recipe loads");
		for (String byProduct : new String[] { "crafting/gypsum_board_from_phosphogypsum", "mixing/epsom_fertilizer" }) {
			helper.assertTrue(helper.getLevel().getRecipeManager()
				.byKey(new ResourceLocation(ChemicalAddon.MODID, byProduct)).isPresent(), byProduct + " loads");
		}
		helper.succeed();
	}
}
