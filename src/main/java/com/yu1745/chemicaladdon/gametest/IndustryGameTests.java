package com.yu1745.chemicaladdon.gametest;

import static com.yu1745.chemicaladdon.gametest.GameTestFixtures.buildBasin;
import static com.yu1745.chemicaladdon.gametest.GameTestFixtures.buildReactor5x5x5;
import static com.yu1745.chemicaladdon.gametest.GameTestFixtures.buildReactor5x5x5WithGasAt;
import static com.yu1745.chemicaladdon.gametest.GameTestFixtures.declared;

import java.util.Map;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.fluid.Mixture;
import com.yu1745.chemicaladdon.composition.parity.KernelSolutionState.SolidLocation;
import com.yu1745.chemicaladdon.composition.parity.KernelSolutionState.SolidPhase;
import com.yu1745.chemicaladdon.reactor.AbstractBaumeGaugeBlockEntity;
import com.yu1745.chemicaladdon.reactor.DrumFlakerBlockEntity;
import com.yu1745.chemicaladdon.reactor.ElectrolyzerBlockEntity;
import com.yu1745.chemicaladdon.reactor.ReactorTank;
import com.yu1745.chemicaladdon.reactor.SprayerBlockEntity;
import com.yu1745.chemicaladdon.registry.AllBlocks;
import com.yu1745.chemicaladdon.registry.AllFluids;
import com.yu1745.chemicaladdon.registry.AllGameplayItems;
import com.yu1745.chemicaladdon.registry.AllItems;
import com.yu1745.chemicaladdon.source.AcidSynthesizerBlockEntity;
import com.yu1745.chemicaladdon.source.SeawaterIntakeBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

/** Whole process lines with real pumps, belts and generators, plus the machines they turn on (P1–P3). */
@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class IndustryGameTests {

	private static final int SECOND = 20;

	private static void motor(GameTestHelper helper, BlockPos at, Direction facing, int rpm) {
		helper.setBlock(at, com.simibubi.create.AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(BlockStateProperties.FACING, facing));
		((SmartBlockEntity) helper.getBlockEntity(at)).getBehaviour(ScrollValueBehaviour.TYPE).setValue(rpm);
	}

	/** Eastward pump with its cogwheel and motor above or below it. */
	private static void pump(GameTestHelper helper, BlockPos at, boolean driveAbove) {
		helper.setBlock(at, com.simibubi.create.AllBlocks.MECHANICAL_PUMP.getDefaultState().setValue(BlockStateProperties.FACING, Direction.EAST));
		BlockPos cog = driveAbove ? at.above() : at.below();
		helper.setBlock(cog, com.simibubi.create.AllBlocks.COGWHEEL.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
		if (driveAbove) motor(helper, cog.east(), Direction.WEST, 64);
		else motor(helper, cog.west(), Direction.EAST, 64);
	}

	/** a pipe open on exactly these two sides */
	private static net.minecraft.world.level.block.state.BlockState bend(Direction one, Direction other) {
		var state = com.simibubi.create.AllBlocks.FLUID_PIPE.getDefaultState();
		for (Direction side : Direction.values()) {
			state = state.setValue(net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(side), side == one || side == other);
		}
		return state;
	}

	private static IFluidHandler port(GameTestHelper helper, BlockPos at, Direction side) {
		return helper.getBlockEntity(at).getCapability(ForgeCapabilities.FLUID_HANDLER, side).orElseThrow(AssertionError::new);
	}

	private static int loose(GameTestHelper helper, Item item) {
		var area = new AABB(helper.absolutePos(BlockPos.ZERO)).expandTowards(15, 10, 15).inflate(2);
		return helper.getLevel().getEntitiesOfClass(ItemEntity.class, area).stream()
			.filter(e -> e.getItem().is(item)).mapToInt(e -> e.getItem().getCount()).sum();
	}

	private static double mol(FluidStack stack, String element) {
		var state = stack.isEmpty() ? null : Mixture.engineSolution(stack);
		return state == null ? 0 : state.elementTotals().getOrDefault(element, 0d) * stack.getAmount() / state.referenceMb();
	}

	private static double mol(ReactorTank tank, String element) {
		return tank.getFluids().stream().filter(Mixture::isMixture).mapToDouble(f -> mol(f, element)).sum();
	}

	// -------------------------------------------------------------------- P1

	/** A pond that is topped up all the time still reaches the setpoint, settles its crystals and lets a batch go. */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 60)
	public static void fullPondReleasesWhileItIsFed(GameTestHelper helper) {
		var pond = buildBasin(helper, BlockPos.ZERO, 7, 1);
		pond.openSkyForTest(1);
		helper.setBlock(new BlockPos(6, 2, 0), AllBlocks.BAUME_GAUGE_PANEL.get().defaultBlockState()
			.setValue(DirectionalBlock.FACING, Direction.NORTH));
		((SmartBlockEntity) helper.getBlockEntity(new BlockPos(6, 2, 0))).getBehaviour(ScrollValueBehaviour.TYPE).setValue(12);
		pond.getTank().fill(declared(25, Map.of("NaCl", 25 * 5.4, "CaSO4", 25 * .06), 25000), FluidAction.EXECUTE);
		helper.onEachTick(() -> pond.getTank().fill(SeawaterIntakeBlockEntity.seawater(10), FluidAction.EXECUTE));
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(pond.getClearLayer().getAmount() > 20000,
			"batch " + pond.getClearLayer().getAmount() + " mB at " + pond.getBaume() + " °Bé, suspended " + pond.suspendedMb()
				+ ", bed " + pond.sedimentMb() + ", " + pond.getSun())).thenSucceed();
	}

	/** The hydrometer reads the same strength in a bucket and in the largest pond. */
	@GameTest(template = "empty_15")
	public static void baumeDoesNotDependOnPondSize(GameTestHelper helper) {
		var bucket = new ReactorTank(1000, () -> {});
		var lake = new ReactorTank(700_000, () -> {});
		FluidStack brine = declared(1, Map.of("NaCl", 5.5), 1000);
		bucket.fill(brine.copy(), FluidAction.EXECUTE);
		brine.setAmount(676_000);
		lake.fill(brine, FluidAction.EXECUTE);
		int small = AbstractBaumeGaugeBlockEntity.baumeOf(bucket), large = AbstractBaumeGaugeBlockEntity.baumeOf(lake);
		helper.assertTrue(small == large && small > 20, small + " °Bé in a bucket, " + large + " in a 15x15x4 pond");
		helper.succeed();
	}

	/** A salt bed with a tenth of gypsum in it is raked off whole; a half-and-half bed is not. */
	@GameTest(template = "empty_15")
	public static void rakeTakesMostlySaltBeds(GameTestHelper helper) {
		var good = buildBasin(helper, BlockPos.ZERO, 5, 1);
		var bad = buildBasin(helper, new BlockPos(6, 0, 0), 5, 1);
		good.getTank().fill(bed(4.5, .5), FluidAction.EXECUTE);
		bad.getTank().fill(bed(2.5, 2.5), FluidAction.EXECUTE);
		for (int x = 2; x <= 4; x++) for (int z = 2; z <= 4; z++) {
			good.rakeCell(helper.absolutePos(new BlockPos(x, 2, z)), Direction.EAST);
			bad.rakeCell(helper.absolutePos(new BlockPos(6 + x, 2, z)), Direction.EAST);
		}
		int raw = loose(helper, AllGameplayItems.RAW_SALT.get());
		helper.assertTrue(raw >= 33 && raw <= 36, "4.5 mol of salt is 36 lumps: " + raw);
		helper.assertTrue(good.sedimentMb() < 500, "the gypsum left with it: " + good.sedimentMb());
		helper.assertTrue(bad.sedimentMb() == 5000, "a mixed bed stays put: " + bad.sedimentMb());
		helper.succeed();
	}

	private static FluidStack bed(double saltMol, double gypsumMol) {
		return Mixture.fromDeclaredComposition(1, Map.of("NaCl", 6d), 1000, 25, java.util.List.of(
			new SolidPhase(ChemicalAddon.MODID + ":rock_salt", saltMol, SolidLocation.SEDIMENT),
			new SolidPhase(ChemicalAddon.MODID + ":gypsum", gypsumMol, SolidLocation.SEDIMENT)));
	}

	// -------------------------------------------------------------------- P2

	/**
	 * Salt dissolves in a reactor, a pump feeds the brine to a cell powered by a Crafts & Additions
	 * alternator, a second pump takes the liquor to a drum, and caustic soda falls off the blade.
	 */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 150)
	public static void saltBecomesCausticSodaOnGeneratedPower(GameTestHelper helper) {
		var alternator = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("createaddition", "alternator"));
		if (alternator == null || alternator == net.minecraft.world.level.block.Blocks.AIR) {
			helper.succeed(); // Crafts & Additions is optional
			return;
		}
		var reactor = buildReactor5x5x5(helper);
		reactor.getTank().fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);
		for (int slot = 0; slot < Math.min(4, reactor.getItems().getSlots()); slot++)
			reactor.getItems().insertItem(slot, new ItemStack(AllItems.ROCK_SALT.get(), 1), false);
		BlockPos cellAt = new BlockPos(6, 4, 2), drumAt = new BlockPos(8, 3, 2);
		helper.setBlock(cellAt, AllBlocks.ELECTROLYZER.get().defaultBlockState());
		var cell = (ElectrolyzerBlockEntity) helper.getBlockEntity(cellAt);
		for (int i = 0; i < 7; i++) cell.addPlate();
		motor(helper, cellAt.north(2), Direction.SOUTH, 256);
		helper.setBlock(cellAt.north(), alternator.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.NORTH));
		helper.setBlock(cellAt.below(), com.simibubi.create.AllBlocks.FLUID_PIPE.getDefaultState());
		helper.setBlock(drumAt.below(), AllBlocks.HYDROGEN_BURNER.get().defaultBlockState());
		helper.setBlock(drumAt, AllBlocks.DRUM_FLAKER.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
		var drum = (DrumFlakerBlockEntity) helper.getBlockEntity(drumAt);
		motor(helper, drumAt.north(), Direction.SOUTH, 128);
		pump(helper, drumAt.west(), false);
		IFluidHandler burner = port(helper, drumAt.below(), Direction.EAST);
		helper.onEachTick(() -> {
			// the cell's own hydrogen heats the drum; its chlorine is led away
			burner.fill(port(helper, cellAt, Direction.UP).drain(20, FluidAction.EXECUTE), FluidAction.EXECUTE);
			port(helper, cellAt, Direction.UP).drain(4000, FluidAction.EXECUTE);
			port(helper, cellAt, Direction.SOUTH).drain(4000, FluidAction.EXECUTE);
		});
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(mol(reactor.getTank(), "Na") > 3.9, "salt dissolves: " + mol(reactor.getTank(), "Na")))
			.thenExecute(() -> pump(helper, cellAt.west(), true))
			.thenWaitUntil(() -> {
				int caustic = loose(helper, AllItems.CAUSTIC_SODA_GRAIN.get());
				helper.assertTrue(caustic >= 16, "caustic grains " + caustic + "; reactor " + reactor.getTank().getTotalAmount()
					+ " mB, cell " + cell.getStatus() + " " + cell.getTank().getTotalAmount() + " mB, converted " + cell.conversion()
					+ ", FE " + cell.getEnergy().getEnergyStored() + ", drum " + drum.getStatus() + " " + drum.getTank().getTotalAmount());
			}).thenSucceed();
	}

	// -------------------------------------------------------------------- P3

	private static SprayerBlockEntity sprayer(GameTestHelper helper, BlockPos at) {
		helper.setBlock(at, AllBlocks.SPRAYER.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_AXIS, Direction.Axis.Z));
		motor(helper, at.north(), Direction.SOUTH, 128);
		return (SprayerBlockEntity) helper.getBlockEntity(at);
	}

	private static net.minecraftforge.items.IItemHandler depot(GameTestHelper helper, BlockPos at, ItemStack stack) {
		helper.setBlock(at, com.simibubi.create.AllBlocks.DEPOT.getDefaultState());
		var items = helper.getBlockEntity(at).getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElseThrow(AssertionError::new);
		helper.assertTrue(items.insertItem(0, stack, false).isEmpty(), "the depot takes the items");
		return items;
	}

	private static boolean holds(net.minecraftforge.items.IItemHandler items, Item item, int count) {
		int n = 0;
		for (int i = 0; i < items.getSlots(); i++) if (items.getStackInSlot(i).is(item)) n += items.getStackInSlot(i).getCount();
		return n == count;
	}

	/** Bleach whitens wool and acid brightens copper; each leaves the other's work and plain brine does nothing. */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 20)
	public static void sprayerBleachesWoolAndPicklesCopper(GameTestHelper helper) {
		var bleach = sprayer(helper, new BlockPos(2, 3, 3));
		var acid = sprayer(helper, new BlockPos(5, 3, 3));
		var brine = sprayer(helper, new BlockPos(8, 3, 3));
		bleach.getTank().fill(declared(1, Map.of("NaOCl", 1d), 1000), FluidAction.EXECUTE);
		acid.getTank().fill(declared(1, Map.of("HCl", 1d), 1000), FluidAction.EXECUTE);
		brine.getTank().fill(declared(1, Map.of("NaCl", 1d), 1000), FluidAction.EXECUTE);
		var wool = depot(helper, new BlockPos(2, 1, 3), new ItemStack(Items.RED_WOOL, 16));
		var copper = depot(helper, new BlockPos(5, 1, 3), new ItemStack(Items.OXIDIZED_COPPER, 16));
		var dyed = depot(helper, new BlockPos(8, 1, 3), new ItemStack(Items.BLUE_WOOL, 16));
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(holds(wool, Items.WHITE_WOOL, 16) && holds(copper, Items.COPPER_BLOCK, 16),
				"bleach " + bleach.getStatus() + ", acid " + acid.getStatus()))
			.thenExecute(() -> {
				helper.assertTrue(holds(dyed, Items.BLUE_WOOL, 16) && brine.getStatus() == SprayerBlockEntity.Status.WEAK, "brine neither bleaches nor pickles");
				int left = bleach.getTank().getTotalAmount();
				helper.assertTrue(left >= 670 && left <= 690, "16 items use 0.32 mol of bleach: " + left + " mB left");
			}).thenSucceed();
	}

	/** Spent liquor from the ammonia still thaws the ground around; plain brine does not, and built snow stays. */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 40)
	public static void sprayerThawsSnowAndIce(GameTestHelper helper) {
		var works = sprayer(helper, new BlockPos(3, 4, 5));
		var brine = sprayer(helper, new BlockPos(11, 4, 5));
		works.getTank().fill(declared(1, Map.of("CaCl2", 1d, "NaCl", 1d), 1000), FluidAction.EXECUTE);
		brine.getTank().fill(declared(1, Map.of("NaCl", 2d), 1000), FluidAction.EXECUTE);
		var ground = net.minecraft.world.level.block.Blocks.STONE;
		for (int x : new int[] {2, 3, 4, 10, 11, 12}) for (int z = 4; z <= 6; z++) {
			helper.setBlock(new BlockPos(x, 1, z), ground);
			helper.setBlock(new BlockPos(x, 2, z), net.minecraft.world.level.block.Blocks.SNOW);
		}
		helper.setBlock(new BlockPos(3, 2, 7), net.minecraft.world.level.block.Blocks.SNOW_BLOCK);
		helper.setBlock(new BlockPos(3, 1, 3), net.minecraft.world.level.block.Blocks.ICE);
		helper.startSequence().thenWaitUntil(() -> {
			for (int x = 2; x <= 4; x++) for (int z = 4; z <= 6; z++) helper.assertBlockNotPresent(net.minecraft.world.level.block.Blocks.SNOW, new BlockPos(x, 2, z));
			helper.assertBlockNotPresent(net.minecraft.world.level.block.Blocks.ICE, new BlockPos(3, 1, 3));
		}).thenExecute(() -> {
			helper.assertBlockPresent(net.minecraft.world.level.block.Blocks.SNOW_BLOCK, new BlockPos(3, 2, 7));
			helper.assertBlockPresent(net.minecraft.world.level.block.Blocks.SNOW, new BlockPos(11, 2, 5));
			int left = works.getTank().getTotalAmount();
			helper.assertTrue(left >= 480 && left <= 520, "ten blocks use half a mol: " + left + " mB left");
		}).thenSucceed();
	}

	/** Weathered copper rides past a machine full of bleach instead of jamming its belt. */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 30)
	public static void sprayerLetsOtherWorkThrough(GameTestHelper helper) {
		BlockPos start = new BlockPos(3, 1, 0), end = new BlockPos(3, 1, 6);
		var bleach = sprayer(helper, new BlockPos(3, 3, 3));
		bleach.getTank().fill(declared(1, Map.of("NaOCl", 1d), 1000), FluidAction.EXECUTE);
		com.simibubi.create.content.kinetics.belt.item.BeltConnectorItem.createBelts(helper.getLevel(), helper.absolutePos(start), helper.absolutePos(end));
		motor(helper, start.east(), Direction.WEST, 32);
		helper.startSequence().thenIdle(5).thenExecute(() -> {
			for (int z : new int[] {1, 5}) {
				BlockPos p = helper.absolutePos(new BlockPos(3, 2, z));
				helper.getLevel().addFreshEntity(new ItemEntity(helper.getLevel(), p.getX() + .5, p.getY() + .1, p.getZ() + .5, new ItemStack(Items.OXIDIZED_COPPER, 4), 0, 0, 0));
			}
		}).thenIdle(20).thenWaitUntil(() -> helper.assertTrue(loose(helper, Items.OXIDIZED_COPPER) == 8, "copper off the belt " + loose(helper, Items.OXIDIZED_COPPER)))
			.thenExecute(() -> helper.assertTrue(bleach.getTank().getTotalAmount() == 1000, "no bleach wasted")).thenSucceed();
	}

	private static void placeFurnace(GameTestHelper helper, BlockPos at) {
		var state = AllBlocks.ACID_SYNTHESIZER.get().defaultBlockState();
		helper.setBlock(at, state);
		helper.setBlock(at.above(), state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
	}

	/**
	 * Pumped acid pickles copper. A furnace outruns a sprayer, so it goes out full; once the sprayer has used
	 * enough acid it lights again by itself.
	 */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 60)
	public static void acidFurnaceFeedsSprayerAndRelights(GameTestHelper helper) {
		BlockPos at = new BlockPos(3, 5, 3), spray = new BlockPos(5, 4, 3);
		placeFurnace(helper, at);
		var furnace = (AcidSynthesizerBlockEntity) helper.getBlockEntity(at);
		// gas through the upper block, as pipes to the chamber would bring it
		IFluidHandler in = port(helper, at.above(), Direction.UP);
		helper.onEachTick(() -> {
			in.fill(new FluidStack(AllFluids.HYDROGEN.get().getSource(), 100), FluidAction.EXECUTE);
			in.fill(new FluidStack(AllFluids.CHLORINE.get().getSource(), 100), FluidAction.EXECUTE);
			in.fill(new FluidStack(Fluids.WATER, 100), FluidAction.EXECUTE);
		});
		helper.setBlock(at.below(), com.simibubi.create.AllBlocks.FLUID_PIPE.getDefaultState()
			.setValue(BlockStateProperties.UP, true).setValue(BlockStateProperties.EAST, true).setValue(BlockStateProperties.DOWN, false)
			.setValue(BlockStateProperties.WEST, false).setValue(BlockStateProperties.NORTH, false).setValue(BlockStateProperties.SOUTH, false));
		var sprayer = sprayer(helper, spray);
		pump(helper, spray.west(), false);
		BlockPos depotAt = spray.below(2);
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(furnace.getStatus() == AcidSynthesizerBlockEntity.Status.FULL
				&& sprayer.getTank().getTotalAmount() > 1900 && !helper.getBlockState(at.above()).getValue(BlockStateProperties.LIT),
				furnace.getStatus() + " " + furnace.getAcid().getAmount() + ", sprayer " + sprayer.getTank().getTotalAmount()))
			.thenExecute(() -> depot(helper, depotAt, new ItemStack(Items.OXIDIZED_COPPER, 64)))
			.thenWaitUntil(() -> helper.assertTrue(furnace.getStatus() == AcidSynthesizerBlockEntity.Status.BURNING
				&& helper.getBlockState(at.above()).getValue(BlockStateProperties.LIT), "relights: " + furnace.getStatus()))
			.thenWaitUntil(() -> helper.assertTrue(holds(helper.getBlockEntity(depotAt).getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP)
				.orElseThrow(AssertionError::new), Items.COPPER_BLOCK, 64), "copper is clean"))
			.thenSucceed();
	}

	/** The tower comes down as one block and gives back one item, whichever half is broken. */
	@GameTest(template = "empty_15")
	public static void acidFurnaceBreaksWhole(GameTestHelper helper) {
		for (int upper = 0; upper < 2; upper++) {
			BlockPos at = new BlockPos(3 + 5 * upper, 2, 3);
			placeFurnace(helper, at);
			helper.getLevel().destroyBlock(helper.absolutePos(at.above(upper)), true);
			helper.assertBlockPresent(net.minecraft.world.level.block.Blocks.AIR, at);
			helper.assertBlockPresent(net.minecraft.world.level.block.Blocks.AIR, at.above());
		}
		int items = loose(helper, AllBlocks.ACID_SYNTHESIZER.get().asItem());
		helper.assertTrue(items == 2, "one item each: " + items);
		helper.succeed();
	}

	/** H2 + Cl2 → 2 HCl: every chlorine burnt is in the acid, and the acid is an acid. */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 20)
	public static void acidFurnaceTurnsBothGasesIntoAcid(GameTestHelper helper) {
		BlockPos at = new BlockPos(3, 2, 3);
		placeFurnace(helper, at);
		var furnace = (AcidSynthesizerBlockEntity) helper.getBlockEntity(at);
		IFluidHandler in = port(helper, at, Direction.NORTH);
		in.fill(new FluidStack(AllFluids.HYDROGEN.get().getSource(), 600), FluidAction.EXECUTE);
		in.fill(new FluidStack(AllFluids.CHLORINE.get().getSource(), 600), FluidAction.EXECUTE);
		in.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);
		helper.assertTrue(port(helper, at, Direction.NORTH).drain(100, FluidAction.SIMULATE).isEmpty(), "nothing leaves by the sides");
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(furnace.getAcid().getAmount() == 400, "acid " + furnace.getAcid().getAmount()))
			.thenExecute(() -> {
				FluidStack acid = port(helper, at, Direction.DOWN).drain(1000, FluidAction.EXECUTE);
				helper.assertTrue(Math.abs(mol(acid, "Cl") - 1.2) < 1e-6, "0.6 mol of Cl2 gives 1.2 mol of HCl: " + mol(acid, "Cl"));
				helper.assertTrue(furnace.getStatus() != AcidSynthesizerBlockEntity.Status.BURNING || furnace.getAcid().isEmpty(), "it stops without gas");
			}).thenSucceed();
	}

	/** Chlorine blown into caustic soda makes bleach; a pump takes it to a sprayer over a belt, and dyed wool leaves white. */
	@GameTest(template = "empty_15", timeoutTicks = SECOND * 60)
	public static void chlorineAndCausticBleachWoolOnABelt(GameTestHelper helper) {
		var reactor = buildReactor5x5x5WithGasAt(helper, 0, 0, 1, 2, 0, Direction.SOUTH);
		reactor.getTank().fill(declared(10, Map.of("NaOH", 8d), 10000), FluidAction.EXECUTE);
		IFluidHandler gas = port(helper, new BlockPos(1, 2, 0), Direction.NORTH);
		var blown = new int[1];
		helper.onEachTick(() -> {
			if (blown[0] < 3000) blown[0] += gas.fill(new FluidStack(AllFluids.CHLORINE.get().getSource(), 50), FluidAction.EXECUTE);
		});
		BlockPos at = new BlockPos(8, 4, 3);
		var sprayer = sprayer(helper, at);
		BlockPos start = new BlockPos(8, 2, 0), end = new BlockPos(8, 2, 6);
		com.simibubi.create.content.kinetics.belt.item.BeltConnectorItem.createBelts(helper.getLevel(), helper.absolutePos(start), helper.absolutePos(end));
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(mol(reactor.getTank(), "Hyp") > 2.5, "active chlorine " + mol(reactor.getTank(), "Hyp") + " after " + blown[0] + " mB"))
			.thenExecute(() -> {
				FluidStack made = reactor.getTank().getFluids().stream().filter(Mixture::isMixture).findFirst().orElseThrow();
				helper.assertTrue(made.getDisplayName().toString().contains("mixture.chemicaladdon.bleach"), "named " + made.getDisplayName());
				// chlorine still lies over the bleach, so the pump sits at the bottom ring and a riser lifts the liquor,
				// whose composition goes on changing while it travels
				BlockPos low = new BlockPos(5, 2, 3);
				var straight = com.simibubi.create.AllBlocks.GLASS_FLUID_PIPE.getDefaultState();
				helper.setBlock(low.east(), straight.setValue(BlockStateProperties.AXIS, Direction.Axis.X));
				helper.setBlock(low.east(2), bend(Direction.WEST, Direction.UP));
				helper.setBlock(low.east(2).above(), straight.setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
				helper.setBlock(low.east(2).above(2), bend(Direction.DOWN, Direction.EAST));
				pump(helper, low, true);
				motor(helper, start.east(), Direction.WEST, 32);
			})
			.thenIdle(5)
			.thenExecute(() -> {
				// whichever way the belt turns, both halves carry wool past the sprayer or off the end
				for (Item dyed : new Item[] {Items.RED_WOOL, Items.LIME_WOOL, Items.PURPLE_WOOL}) {
					for (int z : new int[] {1, 5}) {
						BlockPos p = helper.absolutePos(new BlockPos(8, 3, z));
						helper.getLevel().addFreshEntity(new ItemEntity(helper.getLevel(), p.getX() + .5, p.getY() + .1, p.getZ() + .5, new ItemStack(dyed, 4), 0, 0, 0));
					}
				}
			})
			.thenWaitUntil(() -> {
				int white = loose(helper, Items.WHITE_WOOL);
				helper.assertTrue(white >= 8, "white wool " + white + "; sprayer " + sprayer.getStatus() + " " + sprayer.getTank().getTotalAmount() + " mB");
			}).thenSucceed();
	}
}
