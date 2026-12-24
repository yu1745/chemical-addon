package com.yu1745.chemicaladdon.gametest;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.reactor.BucketElevatorBlockEntity;
import com.yu1745.chemicaladdon.reactor.SectionBlock;
import com.yu1745.chemicaladdon.reactor.VibratingScreenBlockEntity;
import com.yu1745.chemicaladdon.registry.AllBlocks;
import com.yu1745.chemicaladdon.registry.AllItems;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;

/** P4: bucket elevator, jaw crusher and vibrating screen. */
@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class SolidsHandlingGameTests {

	private static final int SECOND = 20;

	/** A motor on a shaft running along Z, north of the machine. */
	private static void drive(GameTestHelper helper, BlockPos motor, int rpm) {
		helper.setBlock(motor, com.simibubi.create.AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(BlockStateProperties.FACING, Direction.SOUTH));
		((SmartBlockEntity) helper.getBlockEntity(motor)).getBehaviour(ScrollValueBehaviour.TYPE).setValue(rpm);
	}

	private static void set(GameTestHelper helper, BlockPos pos, Block machine) {
		helper.setBlock(pos, machine.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
	}

	private static IItemHandler port(GameTestHelper helper, BlockPos pos) {
		return helper.getBlockEntity(pos).getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElseThrow(AssertionError::new);
	}

	private static int loose(GameTestHelper helper, Item item, int x1, int y1, int x2, int y2) {
		return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(new BlockPos(x1, y1, 0))).minmax(new AABB(helper.absolutePos(new BlockPos(x2, y2, 14))))).stream()
			.filter(e -> e.getItem().is(item)).mapToInt(e -> e.getItem().getCount()).sum();
	}

	/** Eight sections driven at the foot lift everything and throw it out at the front of the top one. */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 40)
	public static void bucketElevatorLiftsItems(GameTestHelper helper) {
		for (int i = 7; i >= 0; i--) set(helper, new BlockPos(5, 1 + i, 5), AllBlocks.BUCKET_ELEVATOR.get());
		for (int x = 6; x <= 8; x++) for (int z = 4; z <= 6; z++) helper.setBlock(new BlockPos(x, 6, z), Blocks.GLASS);
		drive(helper, new BlockPos(5, 1, 4), 64);
		var foot = (BucketElevatorBlockEntity) helper.getBlockEntity(new BlockPos(5, 1, 5));
		helper.startSequence()
			.thenIdle(5)
			.thenExecute(() -> {
				helper.assertTrue(helper.getBlockState(new BlockPos(5, 4, 5)).getValue(SectionBlock.FRONT) && !helper.getBlockState(new BlockPos(5, 8, 5)).getValue(SectionBlock.FRONT), "sections know their neighbours");
				helper.assertTrue(((BucketElevatorBlockEntity) helper.getBlockEntity(new BlockPos(5, 8, 5))).getSpeed() == foot.getSpeed() && foot.getSpeed() != 0, "the top turns with the foot");
				helper.assertTrue(port(helper, new BlockPos(5, 1, 5)).insertItem(0, new ItemStack(AllItems.LIMESTONE.get(), 32), false).isEmpty(), "the foot takes items");
				helper.assertTrue(!helper.getBlockEntity(new BlockPos(5, 4, 5)).getCapability(ForgeCapabilities.ITEM_HANDLER).isPresent(), "only the foot does");
				helper.setBlock(new BlockPos(4, 0, 5), Blocks.GLASS);
				helper.spawnItem(Items.GRAVEL, 4.8f, 1.3f, 5.5f); // lies against the foot
			})
			.thenWaitUntil(() -> helper.assertTrue(loose(helper, AllItems.LIMESTONE.get(), 6, 7, 9, 9) == 32 && loose(helper, Items.GRAVEL, 6, 7, 9, 9) == 1,
				loose(helper, AllItems.LIMESTONE.get(), 6, 7, 9, 9) + " lumps up, " + foot.getParcels().size() + " parcels on the way, blocked " + foot.isBlocked() + " " + KilnGameTests.strays(helper)))
			.thenSucceed();
	}

	/** Taking a section out drops what the elevator held, and nothing is lost. */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 20)
	public static void brokenElevatorDropsItsLoad(GameTestHelper helper) {
		for (int i = 0; i < 6; i++) set(helper, new BlockPos(5, 1 + i, 5), AllBlocks.BUCKET_ELEVATOR.get());
		drive(helper, new BlockPos(5, 6, 4), 32);
		helper.startSequence()
			.thenIdle(5)
			.thenExecute(() -> port(helper, new BlockPos(5, 1, 5)).insertItem(0, new ItemStack(AllItems.LIMESTONE.get(), 32), false))
			.thenIdle(40)
			.thenExecute(() -> helper.getLevel().destroyBlock(helper.absolutePos(new BlockPos(5, 1, 5)), false))
			.thenWaitUntil(() -> helper.assertTrue(loose(helper, AllItems.LIMESTONE.get(), 0, 1, 14, 9) == 32, loose(helper, AllItems.LIMESTONE.get(), 0, 1, 14, 9) + " lumps"))
			.thenSucceed();
	}

	/** Whole rock in at the top; only certain results come out, and lumps or wool are refused. */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 60)
	public static void jawCrusherBreaksRock(GameTestHelper helper) {
		BlockPos core = new BlockPos(5, 3, 5);
		set(helper, core, AllBlocks.JAW_CRUSHER.get());
		drive(helper, core.north(2), 128);
		var feed = port(helper, core.above());
		for (Item refused : new Item[] {AllItems.LIMESTONE.get(), Items.WHITE_WOOL, Items.DIRT})
			helper.assertTrue(!feed.insertItem(0, new ItemStack(refused), true).isEmpty(), refused + " is refused");
		helper.assertTrue(feed.insertItem(0, new ItemStack(Items.CALCITE, 8), false).isEmpty(), "calcite goes in");
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(loose(helper, AllItems.LIMESTONE.get(), 7, 1, 10, 4) == 16, loose(helper, AllItems.LIMESTONE.get(), 0, 0, 14, 9) + " lumps"))
			.thenExecute(() -> {
				helper.assertTrue(loose(helper, Items.BONE_MEAL, 0, 0, 14, 9) == 0, "no by-products");
				helper.assertTrue(feed.insertItem(0, new ItemStack(Items.COBBLESTONE, 8), false).isEmpty(), "cobblestone goes in");
			})
			.thenWaitUntil(() -> helper.assertTrue(loose(helper, Items.GRAVEL, 7, 1, 10, 4) == 8, loose(helper, Items.GRAVEL, 0, 0, 14, 9) + " gravel"))
			.thenSucceed();
	}

	/** Grains through the mesh, lumps off the end; with a filter, the named item goes through instead. */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 60)
	public static void vibratingScreenPartsGrainsFromLumps(GameTestHelper helper) {
		for (int i = 0; i < 4; i++) set(helper, new BlockPos(3 + i, 4, 5), AllBlocks.VIBRATING_SCREEN.get());
		for (int y = 1; y <= 3; y++) for (int z = 3; z <= 7; z++) helper.setBlock(new BlockPos(7, y, z), Blocks.GLASS); // keeps the two heaps apart
		for (int x = 8; x <= 9; x++) for (int z = 4; z <= 6; z++) helper.setBlock(new BlockPos(x, 3, z), Blocks.GLASS);
		drive(helper, new BlockPos(3, 4, 4), 64);
		var screen = (VibratingScreenBlockEntity) helper.getBlockEntity(new BlockPos(3, 4, 5));
		var feed = port(helper, new BlockPos(3, 4, 5));
		helper.startSequence()
			.thenIdle(5)
			.thenExecute(() -> {
				feed.insertItem(0, new ItemStack(AllItems.LIMESTONE_GRAIN.get(), 32), false);
				helper.spawnItem(AllItems.LIMESTONE.get(), 3.5f, 5.2f, 5.5f);
			})
			.thenWaitUntil(() -> helper.assertTrue(loose(helper, AllItems.LIMESTONE_GRAIN.get(), 2, 0, 7, 3) == 32 && loose(helper, AllItems.LIMESTONE.get(), 7, 4, 10, 5) == 1,
				loose(helper, AllItems.LIMESTONE_GRAIN.get(), 2, 0, 7, 3) + " grains below, " + loose(helper, AllItems.LIMESTONE.get(), 7, 4, 10, 5) + " lumps in front, " + screen.getParcels().size() + " on the deck " + KilnGameTests.strays(helper)))
			.thenExecute(() -> {
				screen.getFilter().setFilter(new ItemStack(AllItems.QUICKLIME.get()));
				feed.insertItem(0, new ItemStack(AllItems.QUICKLIME.get(), 16), false);
			})
			.thenIdle(40)
			.thenExecute(() -> feed.insertItem(0, new ItemStack(AllItems.LIMESTONE.get(), 15), false))
			.thenWaitUntil(() -> helper.assertTrue(loose(helper, AllItems.QUICKLIME.get(), 2, 0, 7, 3) == 16 && loose(helper, AllItems.LIMESTONE.get(), 7, 4, 10, 5) == 16,
				loose(helper, AllItems.QUICKLIME.get(), 2, 0, 7, 3) + " quicklime below, " + loose(helper, AllItems.LIMESTONE.get(), 7, 4, 10, 5) + " lumps in front"))
			.thenSucceed();
	}

	/** Set against each other the three hand their load on without a belt. */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 60)
	public static void crusherElevatorAndScreenChain(GameTestHelper helper) {
		BlockPos crusher = new BlockPos(2, 2, 5);
		set(helper, crusher, AllBlocks.JAW_CRUSHER.get());
		for (int y = 1; y <= 6; y++) set(helper, new BlockPos(4, y, 5), AllBlocks.BUCKET_ELEVATOR.get());
		for (int x = 5; x <= 7; x++) set(helper, new BlockPos(x, 5, 5), AllBlocks.VIBRATING_SCREEN.get());
		drive(helper, crusher.north(2), 128);
		drive(helper, new BlockPos(4, 1, 4), 64);
		drive(helper, new BlockPos(5, 5, 4), 64);
		port(helper, crusher.above()).insertItem(0, new ItemStack(Items.CALCITE, 16), false);
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(loose(helper, AllItems.LIMESTONE.get(), 8, 0, 11, 5) == 32, KilnGameTests.strays(helper)))
			.thenSucceed();
	}
}
