package com.yu1745.chemicaladdon.gametest;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.fluid.Mixture;
import com.yu1745.chemicaladdon.registry.AllBlocks;
import com.yu1745.chemicaladdon.source.SeawaterIntakeBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** L1 seawater intake (plans/near-term.md, 核心产线 L1). */
@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class SeawaterGameTests {

	@GameTest(template = "empty_15", timeoutTicks = 20 * 10)
	public static void intakeOnlyDrawsSeawaterInTheSea(GameTestHelper helper) {
		BlockPos pos = new BlockPos(2, 1, 2);
		helper.setBlock(pos, AllBlocks.SEAWATER_INTAKE.get().defaultBlockState());
		helper.setBlock(pos.east(), Blocks.WATER.defaultBlockState());
		SeawaterIntakeBlockEntity be = (SeawaterIntakeBlockEntity) helper.getBlockEntity(pos);
		boolean sea = helper.getLevel().getBiome(helper.absolutePos(pos)).is(BiomeTags.IS_OCEAN)
			|| helper.getLevel().getBiome(helper.absolutePos(pos)).is(BiomeTags.IS_BEACH);
		helper.runAfterDelay(45, () -> {
			var handler = be.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.UP).orElseThrow(IllegalStateException::new);
			var drained = handler.drain(500, FluidAction.EXECUTE);
			if (sea) {
				helper.assertTrue(be.getStatus() == SeawaterIntakeBlockEntity.Status.OK, "in the sea: " + be.getStatus());
				helper.assertTrue(Mixture.isMixture(drained) && drained.getAmount() > 0, "a pump draws seawater");
			} else {
				helper.assertTrue(be.getStatus() == SeawaterIntakeBlockEntity.Status.NOT_SEA, "inland: " + be.getStatus());
				helper.assertTrue(drained.isEmpty(), "inland water is not seawater");
			}
			helper.succeed();
		});
	}

	@GameTest(template = "empty_15", timeoutTicks = 20 * 30)
	public static void seawaterBoilsDownInAPot(GameTestHelper helper) {
		var sea = SeawaterIntakeBlockEntity.seawater(1000);
		helper.assertTrue(Mixture.isMixture(sea) && sea.getAmount() == 1000, "seawater is a native mixture");
		var be = GameTestFixtures.buildReactor5x5x5(helper);
		helper.assertTrue(be.getTank().fill(sea, FluidAction.EXECUTE) == 1000, "a vessel takes seawater");
		helper.succeed();
	}
}
