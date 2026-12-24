package com.yu1745.chemicaladdon.gametest;

import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock.HeatLevel;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlockEntity;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.reactor.HearthRoasterBlockEntity;
import com.yu1745.chemicaladdon.registry.AllBlocks;
import com.yu1745.chemicaladdon.registry.AllItems;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** P6: the multiple hearth roaster. */
@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class RoasterGameTests {

	private static final int SECOND = 20;
	private static final BlockPos CORE = new BlockPos(5, 6, 5), BURNER = CORE.below(4);

	private static HearthRoasterBlockEntity roaster(GameTestHelper helper, int rpm) {
		helper.setBlock(CORE, AllBlocks.HEARTH_ROASTER.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
		helper.setBlock(BURNER, com.simibubi.create.AllBlocks.BLAZE_BURNER.get().defaultBlockState().setValue(BlazeBurnerBlock.HEAT_LEVEL, HeatLevel.KINDLED));
		((BlazeBurnerBlockEntity) helper.getBlockEntity(BURNER)).isCreative = true;
		helper.setBlock(CORE.above(), com.simibubi.create.AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(BlockStateProperties.FACING, Direction.DOWN));
		((SmartBlockEntity) helper.getBlockEntity(CORE.above())).getBehaviour(ScrollValueBehaviour.TYPE).setValue(rpm);
		return (HearthRoasterBlockEntity) helper.getBlockEntity(CORE);
	}

	private static void feed(GameTestHelper helper, int count) {
		var port = helper.getBlockEntity(CORE.north()).getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElseThrow(AssertionError::new);
		helper.assertTrue(port.insertItem(0, new ItemStack(AllItems.PYRITE.get(), count), false).isEmpty(), "takes pyrite");
		helper.assertTrue(!port.insertItem(0, new ItemStack(AllItems.LIMESTONE.get()), false).isEmpty(), "but not limestone");
	}

	private static int out(GameTestHelper helper, Item item) {
		return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(new BlockPos(7, 0, 3))).expandTowards(5, 5, 5)).stream()
			.filter(e -> e.getItem().is(item)).mapToInt(e -> e.getItem().getCount()).sum();
	}

	/** Lit from below, it goes on by itself when the flame is taken away, and stays in balance. */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 60)
	public static void roasterKeepsItselfAlight(GameTestHelper helper) {
		var roaster = roaster(helper, 20);
		helper.assertBlockPresent(AllBlocks.LARGE_COLUMN_CASING.get(), new BlockPos(6, 3, 6));
		feed(helper, 7);
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(roaster.getGas().getTotalAmount() > 0, roaster.getStatus() + " " + roaster.getTemperature() + " °C"))
			.thenExecute(() -> helper.setBlock(BURNER, Blocks.AIR))
			.thenWaitUntil(() -> helper.assertTrue(out(helper, com.simibubi.create.AllItems.CRUSHED_IRON.get()) == 7,
				out(helper, com.simibubi.create.AllItems.CRUSHED_IRON.get()) + " cinder, " + roaster.getLumps().size() + " inside, " + roaster.getStatus() + " " + roaster.getTemperature() + " °C"))
			.thenExecute(() -> {
				helper.assertTrue(out(helper, AllItems.PYRITE.get()) == 0, "nothing raw");
				helper.assertTrue(roaster.getGas().getTotalAmount() == 14000, "two sulfur dioxide each: " + roaster.getGas().getTotalAmount());
			})
			.thenSucceed();
	}

	/** Too fast, ore drops out raw; broken anywhere, the whole tower comes down and gives one item back. */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 60)
	public static void hastyRoasterDropsRawOre(GameTestHelper helper) {
		var roaster = roaster(helper, 64);
		feed(helper, 2);
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(out(helper, AllItems.PYRITE.get()) == 2, roaster.getStatus() + " " + roaster.getTemperature() + " °C"))
			.thenExecute(() -> helper.getLevel().destroyBlock(helper.absolutePos(new BlockPos(6, 3, 6)), true))
			.thenExecute(() -> {
				for (BlockPos p : BlockPos.betweenClosed(4, 3, 4, 6, 6, 6)) helper.assertBlockPresent(Blocks.AIR, p);
				int machines = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(CORE)).inflate(6)).stream()
					.filter(e -> e.getItem().is(AllBlocks.HEARTH_ROASTER.get().asItem())).mapToInt(e -> e.getItem().getCount()).sum();
				helper.assertTrue(machines == 1, "one item back, not " + machines);
			})
			.thenSucceed();
	}
}
