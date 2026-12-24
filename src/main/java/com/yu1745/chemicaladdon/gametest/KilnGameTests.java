package com.yu1745.chemicaladdon.gametest;

import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock.HeatLevel;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlockEntity;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.reactor.RotaryKilnBlock;
import com.yu1745.chemicaladdon.reactor.RotaryKilnBlockEntity;
import com.yu1745.chemicaladdon.registry.AllBlocks;
import com.yu1745.chemicaladdon.registry.AllItems;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** P4: the rotary kiln. */
@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class KilnGameTests {

	private static final int SECOND = 20;

	/** Kiln along +X with its feed end at x=2; burners two below the axis. */
	private static RotaryKilnBlockEntity kiln(GameTestHelper helper, int length, HeatLevel flame, int burners, int rpm) {
		for (int i = 0; i < length; i++) {
			helper.setBlock(new BlockPos(2 + i, 4, 4), AllBlocks.ROTARY_KILN.get().defaultBlockState()
				.setValue(RotaryKilnBlock.HORIZONTAL_FACING, Direction.EAST));
			if (i < length - burners) continue;
			BlockPos burner = new BlockPos(2 + i, 2, 4);
			helper.setBlock(burner, com.simibubi.create.AllBlocks.BLAZE_BURNER.get().defaultBlockState().setValue(BlazeBurnerBlock.HEAT_LEVEL, flame));
			((BlazeBurnerBlockEntity) helper.getBlockEntity(burner)).isCreative = true;
		}
		drive(helper, new BlockPos(3, 4, 6), rpm);
		return (RotaryKilnBlockEntity) helper.getBlockEntity(new BlockPos(2, 4, 4));
	}

	/** A cogwheel beside a ring gear, its shaft along X, with its own motor. */
	private static void drive(GameTestHelper helper, BlockPos cog, int rpm) {
		helper.setBlock(cog, com.simibubi.create.AllBlocks.COGWHEEL.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
		helper.setBlock(cog.west(), com.simibubi.create.AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(BlockStateProperties.FACING, Direction.EAST));
		((SmartBlockEntity) helper.getBlockEntity(cog.west())).getBehaviour(ScrollValueBehaviour.TYPE).setValue(rpm);
	}

	private static void feed(GameTestHelper helper, int count) {
		var port = helper.getBlockEntity(new BlockPos(2, 4, 4)).getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElseThrow(AssertionError::new);
		helper.assertTrue(port.insertItem(0, new ItemStack(AllItems.LIMESTONE.get(), count), false).isEmpty(), "the feed end takes limestone");
		helper.assertTrue(!port.insertItem(0, new ItemStack(net.minecraft.world.item.Items.DIRT), false).isEmpty(), "and nothing it cannot burn");
	}

	private static int out(GameTestHelper helper, Item item) {
		return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(BlockPos.ZERO)).expandTowards(15, 10, 15)).stream()
			.filter(e -> e.getItem().is(item)).mapToInt(e -> e.getItem().getCount()).sum();
	}

	/** Bones and flesh, dry-distilled at a mild heat: the ammonia that starts the soda works. */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 90)
	public static void bonesAndFleshGiveAmmonia(GameTestHelper helper) {
		var kiln = kiln(helper, 5, HeatLevel.KINDLED, 3, 8);
		var port = helper.getBlockEntity(new BlockPos(2, 4, 4)).getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElseThrow(AssertionError::new);
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(kiln.getTemperature() >= 450, kiln.getTemperature() + " °C, " + kiln.getStatus()))
			.thenExecute(() -> port.insertItem(0, new ItemStack(net.minecraft.world.item.Items.BONE, 4), false))
			.thenWaitUntil(() -> helper.assertTrue(out(helper, net.minecraft.world.item.Items.BLACK_DYE) == 4, "bone black " + out(helper, net.minecraft.world.item.Items.BLACK_DYE) + ", raw " + out(helper, net.minecraft.world.item.Items.BONE) + ", inside " + kiln.getParcels().size() + ", " + kiln.getTemperature() + " °C " + strays(helper)))
			.thenExecute(() -> port.insertItem(0, new ItemStack(net.minecraft.world.item.Items.ROTTEN_FLESH, 4), false))
			.thenWaitUntil(() -> helper.assertTrue(out(helper, net.minecraft.world.item.Items.CHARCOAL) == 2, "charcoal " + kiln.getStatus()))
			.thenExecute(() -> helper.assertTrue(kiln.getGas().getFluidInTank(0).getFluid() == com.yu1745.chemicaladdon.registry.AllFluids.AMMONIA.get().getSource()
				&& kiln.getGas().getTotalAmount() == 3000, "ammonia: " + kiln.getGas().getTotalAmount()))
			.thenSucceed();
	}

	/** Five ordinary flames are enough for lime, and every carbon dioxide molecule is accounted for. */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 90)
	public static void longKilnBurnsLimeOnOrdinaryFlames(GameTestHelper helper) {
		var kiln = kiln(helper, 7, HeatLevel.KINDLED, 5, 16);
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(kiln.getTemperature() == 900, kiln.getTemperature() + " °C, " + kiln.getStatus()))
			.thenExecute(() -> feed(helper, 16))
			.thenWaitUntil(() -> helper.assertTrue(out(helper, AllItems.QUICKLIME.get()) == 16, "quicklime " + out(helper, AllItems.QUICKLIME.get()) + ", raw " + out(helper, AllItems.LIMESTONE.get()) + ", inside " + kiln.getParcels().size() + ", gas " + kiln.getGas().getTotalAmount() + "+" + kiln.getVentedMb() + ", " + kiln.getStatus() + " " + kiln.getTemperature() + " °C " + strays(helper)))
			.thenExecute(() -> {
				helper.assertTrue(out(helper, AllItems.LIMESTONE.get()) == 0, "nothing raw");
				helper.assertTrue(kiln.getGas().getTotalAmount() + kiln.getVentedMb() == 16000 && kiln.getVentedMb() == 12000,
					"16 mol of gas: " + kiln.getGas().getTotalAmount() + " kept, " + kiln.getVentedMb() + " up the stack");
			}).thenSucceed();
	}

	/** Driven too fast, the same kiln throws raw stone. */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 90)
	public static void hastyKilnGivesRawStone(GameTestHelper helper) {
		var kiln = kiln(helper, 3, HeatLevel.SEETHING, 3, 64);
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(kiln.getTemperature() >= 900, kiln.getTemperature() + " °C"))
			.thenExecute(() -> feed(helper, 8))
			.thenWaitUntil(() -> helper.assertTrue(out(helper, AllItems.LIMESTONE.get()) == 8 && kiln.getStatus() == RotaryKilnBlockEntity.Status.RAW,
				"raw stone " + out(helper, AllItems.LIMESTONE.get()) + ", " + kiln.getStatus()))
			.thenSucceed();
	}

	/** Breaking any part of the body takes the machine down and gives it back once. */
	@GameTest(template = "empty_15")
	public static void largeMachineBreaksWhole(GameTestHelper helper) {
		BlockPos core = new BlockPos(4, 3, 6);
		helper.setBlock(core, AllBlocks.ROD_MILL.get().defaultBlockState().setValue(RotaryKilnBlock.HORIZONTAL_FACING, Direction.EAST));
		helper.assertBlockPresent(AllBlocks.LARGE_CASING.get(), new BlockPos(6, 4, 7));
		helper.getLevel().destroyBlock(helper.absolutePos(new BlockPos(6, 4, 7)), true);
		for (BlockPos p : BlockPos.betweenClosed(4, 2, 5, 6, 4, 7)) helper.assertBlockPresent(net.minecraft.world.level.block.Blocks.AIR, p);
		helper.assertTrue(out(helper, AllBlocks.ROD_MILL.get().asItem()) == 1, "one item back");
		helper.succeed();
	}

	/** Rock to lumps in the rod mill, lumps to sixteen grains each in the ball mill; neither takes the other's work. */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 60)
	public static void millsBreakRockAndGrindLumps(GameTestHelper helper) {
		BlockPos rod = new BlockPos(3, 3, 3), ball = new BlockPos(3, 3, 9);
		for (BlockPos core : new BlockPos[] {rod, ball}) {
			helper.setBlock(core, (core == rod ? AllBlocks.ROD_MILL : AllBlocks.BALL_MILL).get().defaultBlockState()
				.setValue(RotaryKilnBlock.HORIZONTAL_FACING, Direction.EAST));
			drive(helper, core.south(2), 64);
		}
		// a hopper or chute works through the body round the feed end
		var rodFeed = helper.getBlockEntity(rod.above()).getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElseThrow(AssertionError::new);
		var ballFeed = helper.getBlockEntity(ball.above()).getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElseThrow(AssertionError::new);
		ItemStack lump = new ItemStack(AllItems.LIMESTONE.get(), 8), rock = new ItemStack(net.minecraft.world.item.Items.CALCITE, 8);
		helper.assertTrue(rodFeed.insertItem(0, lump, true).getCount() == 8 && ballFeed.insertItem(0, rock, true).getCount() == 8, "each mill has its own work");
		helper.assertTrue(rodFeed.insertItem(0, rock, false).isEmpty() && ballFeed.insertItem(0, lump, false).isEmpty(), "both take their feed");
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(out(helper, AllItems.LIMESTONE.get()) == 16
			&& out(helper, AllItems.LIMESTONE_GRAIN.get()) == 128, out(helper, AllItems.LIMESTONE.get()) + " lumps, " + out(helper, AllItems.LIMESTONE_GRAIN.get()) + " grains"))
			.thenSucceed();
	}

	/** P4 from rock to slaked lime: rod mill, straight down into the kiln, then a fan blowing through water. */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 120)
	public static void rockBecomesSlakedLime(GameTestHelper helper) {
		BlockPos mill = new BlockPos(1, 8, 4);
		helper.setBlock(mill, AllBlocks.ROD_MILL.get().defaultBlockState().setValue(RotaryKilnBlock.HORIZONTAL_FACING, Direction.EAST));
		drive(helper, mill.south(2), 64);
		for (int i = 0; i < 7; i++) {
			BlockPos section = new BlockPos(4 + i, 4, 4);
			helper.setBlock(section, AllBlocks.ROTARY_KILN.get().defaultBlockState().setValue(RotaryKilnBlock.HORIZONTAL_FACING, Direction.EAST));
			if (i < 2) continue;
			helper.setBlock(section.below(2), com.simibubi.create.AllBlocks.BLAZE_BURNER.get().defaultBlockState().setValue(BlazeBurnerBlock.HEAT_LEVEL, HeatLevel.KINDLED));
			((BlazeBurnerBlockEntity) helper.getBlockEntity(section.below(2))).isCreative = true;
		}
		drive(helper, new BlockPos(7, 4, 6), 16);
		var kiln = (RotaryKilnBlockEntity) helper.getBlockEntity(new BlockPos(4, 4, 4));
		// the fan stands beside the mouth and blows the lime against a wall
		BlockPos fan = new BlockPos(11, 2, 8);
		for (int x = 10; x <= 12; x++) for (int z = 3; z <= 7; z++) helper.setBlock(new BlockPos(x, 1, z), net.minecraft.world.level.block.Blocks.GLASS);
		for (int x = 11; x <= 12; x++) for (int y = 2; y <= 3; y++) helper.setBlock(new BlockPos(x, y, 3), net.minecraft.world.level.block.Blocks.GLASS);
		for (int z = 4; z <= 7; z++) for (int y = 2; y <= 3; y++) helper.setBlock(new BlockPos(12, y, z), net.minecraft.world.level.block.Blocks.GLASS);
		helper.setBlock(new BlockPos(11, 2, 6), net.minecraft.world.level.block.Blocks.OAK_SIGN); // holds the water back, lets the air by
		helper.setBlock(new BlockPos(10, 2, 7), net.minecraft.world.level.block.Blocks.GLASS);
		helper.setBlock(fan.north(), net.minecraft.world.level.block.Blocks.WATER);
		helper.setBlock(fan, com.simibubi.create.AllBlocks.ENCASED_FAN.getDefaultState().setValue(BlockStateProperties.FACING, Direction.NORTH));
		helper.setBlock(fan.south(), com.simibubi.create.AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(BlockStateProperties.FACING, Direction.NORTH));
		((SmartBlockEntity) helper.getBlockEntity(fan.south())).getBehaviour(ScrollValueBehaviour.TYPE).setValue(-256);
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(kiln.getTemperature() == 900, kiln.getTemperature() + " °C"))
			.thenExecute(() -> {
				var feed = helper.getBlockEntity(mill.above()).getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElseThrow(AssertionError::new);
				helper.assertTrue(feed.insertItem(0, new ItemStack(net.minecraft.world.item.Items.CALCITE, 8), false).isEmpty(), "calcite goes in");
			})
			.thenWaitUntil(() -> helper.assertTrue(out(helper, AllItems.SLAKED_LIME.get()) == 16, "slaked lime " + out(helper, AllItems.SLAKED_LIME.get())
				+ ", quicklime " + out(helper, AllItems.QUICKLIME.get()) + ", stone " + out(helper, AllItems.LIMESTONE.get()) + ", kiln " + kiln.getStatus()
				+ " " + strays(helper)))
			.thenSucceed();
	}

	/** Loose items anywhere near, with positions relative to the test. */
	static String strays(GameTestHelper helper) {
		BlockPos zero = helper.absolutePos(BlockPos.ZERO);
		return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(zero).inflate(60)).stream()
			.map(e -> e.getItem() + String.format("@%.1f,%.1f,%.1f", e.getX() - zero.getX(), e.getY() - zero.getY(), e.getZ() - zero.getZ())).toList().toString();
	}
}
