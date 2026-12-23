package com.yu1745.chemicaladdon.gametest;

import static com.yu1745.chemicaladdon.gametest.GameTestFixtures.hasSpecies;
import static com.yu1745.chemicaladdon.gametest.GameTestFixtures.waitFor;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.item.MixedResidueItem;
import com.yu1745.chemicaladdon.fluid.Mixture;
import com.yu1745.chemicaladdon.reactor.FilterPressBlockEntity;
import com.yu1745.chemicaladdon.reactor.SettlingBasinBlockEntity;
import com.yu1745.chemicaladdon.registry.AllBlocks;
import java.util.ArrayList;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class BasinGameTests {

	private static final int TICKS = 20;

	// ------------------------------------------------------- settling basin (U3)
	// The basin had ZERO test coverage before U3 — and its hand-rolled validation
	// could never assemble at all (it required the controller's own cell to be
	// air, SettlingBasinBlockEntity pre-U3). These tests pin the unified template.

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 20)
	public static void basinAssemblesAndProxiesFluid(GameTestHelper helper) {
		SettlingBasinBlockEntity be = buildBasin(helper);
		helper.assertTrue(be.isAssembled(), "pool should assemble");
		helper.assertTrue(be.getTank().getTankCapacity(0) == 1000,
			"pool capacity is 1 bucket per interior block (3×3×1 = 1000)");
		helper.assertTrue(be.isOpen(), "pool is always open-topped");
		// the floor brick proxies FLUID_HANDLER to the pool tank (Create FluidTank
		// pattern; a side-less query — the UP face is deliberately excluded)
		BlockEntity floor = helper.getBlockEntity(new BlockPos(2, 1, 2));
		IFluidHandler handler = floor.getCapability(ForgeCapabilities.FLUID_HANDLER, null)
			.orElse(null);
		helper.assertTrue(handler != null, "floor brick should expose a fluid capability");
		if (handler != null) {
			handler.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);
		}
		helper.assertTrue(be.getTank().getTotalAmount() == 1000, "poured fluid lands in the pool tank");
		ArrayList<Component> goggles = new ArrayList<>();
		helper.assertTrue(be.addToGoggleTooltip(goggles, false) && goggles.size() >= 6,
			"assembled basin should expose its process readings through Create goggles");
		helper.succeed();
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 20)
	public static void basinSettlesSlurry(GameTestHelper helper) {
		SettlingBasinBlockEntity be = buildBasin(helper);
		// 施工包 C: gravity settling at the area flux — the slurry's suspended
		// solids migrate into the sludge BED (Sediment domain); the basin no longer
		// emits dry cake (plans/05 §1 — that is the filter press's job, fed by the
		// underflow port)
		FluidStack slurry = GameTestFixtures.declaredSolid(.7, Map.of(), 1000,
			"chemicaladdon:sodium_bicarbonate", .3, com.yu1745.chemicaladdon.composition.parity.KernelSolutionState.SolidLocation.SUSPENDED);
		be.getTank().fill(slurry, FluidAction.EXECUTE);
		waitFor(helper.startSequence()
				.thenIdle(TICKS),
			() -> be.suspendedMb() == 0 && be.sedimentMb() == 300)
			.thenExecute(() -> {
				helper.assertTrue(be.getItems().getStackInSlot(0).isEmpty(),
					"the basin emits no dry cake (plans/05 §1)");
				// the liquid stayed put — pore entrainment happens at the underflow
				// draw, not while the bed merely accumulates
				helper.assertTrue(hasSpecies(be.getTank(), "water", 700), "clear water should remain");
				ArrayList<Component> normal = new ArrayList<>();
				be.addToGoggleTooltip(normal, false);
				ArrayList<Component> assay = new ArrayList<>();
				ChemicalAddon.ASSAY_ON = true;
				try {
					be.addToGoggleTooltip(assay, false);
				} finally {
					ChemicalAddon.ASSAY_ON = false;
				}
				helper.assertTrue(assay.size() >= normal.size() + 2,
					"assay goggles should add a sludge-composition heading and species line");
			})
			.thenSucceed();
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 20)
	public static void basinScalesWithAreaAndDepth(GameTestHelper helper) {
		// 5×5×2: nine interior blocks → 18000 mB capacity, 1800 mB/step
		// clarification flux, 9000 mB bed capacity (plans/05 §2: 面积决定澄清
		// 能力，深度决定缓冲和底泥容量)
		SettlingBasinBlockEntity be = buildBasin(helper, 5, 2);
		helper.assertTrue(be.getTank().getTankCapacity(0) == 18000, "9 blocks × 2 rings × 1000 mB");
		helper.assertTrue(be.interiorArea() == 9, "interior footprint is 3×3 blocks");
		FluidStack slurry = GameTestFixtures.declaredSolid(3, Map.of(), 4800,
			"chemicaladdon:sodium_bicarbonate", 1.8, com.yu1745.chemicaladdon.composition.parity.KernelSolutionState.SolidLocation.SUSPENDED);
		be.getTank().fill(slurry, FluidAction.EXECUTE);
		waitFor(helper.startSequence()
				.thenIdle(TICKS),
			() -> be.suspendedMb() == 0)
			.thenExecute(() -> {
				// area flux 9 × 200 = 1800 mB of slurry/step: the 4800 mB load
				// takes three process steps rather than treating 1800 as solid volume
				helper.assertTrue(be.sedimentMb() == 1800, "the deep bed holds all settled solids");
				helper.assertTrue(be.getClearCreditMb() == be.getTank().clearLiquidAvailable(),
					"a fully settled basin exposes all physically drawable supernatant");
			})
			.thenSucceed();
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 40)
	public static void basinSludgeBedStallsAtCapacity(GameTestHelper helper) {
		// 5×5×1: bed capacity 4500 — feed more solids than the bed can hold and
		// settling stalls: nothing more can leave suspension until the underflow
		// runs (plans/05 §3 底泥：积累降低性能)
		SettlingBasinBlockEntity be = buildBasin(helper, 5, 1);
		helper.assertTrue(be.getTank().getTankCapacity(0) == 9000, "9 blocks × 1 ring × 1000 mB");
		FluidStack slurry = GameTestFixtures.declaredSolid(4, Map.of(), 9000,
			"chemicaladdon:sodium_bicarbonate", 5, com.yu1745.chemicaladdon.composition.parity.KernelSolutionState.SolidLocation.SUSPENDED);
		be.getTank().fill(slurry, FluidAction.EXECUTE);
		waitFor(helper.startSequence()
				.thenIdle(TICKS),
			() -> be.sedimentMb() == 4500)
			.thenExecute(() -> {
				helper.assertTrue(be.suspendedMb() == 500,
					"a full bed stalls settling — the surplus stays in suspension (got " + be.suspendedMb() + ")");
			})
			.thenSucceed();
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 40)
	public static void basinOverflowGivesOnlyClearLiquor(GameTestHelper helper) {
		// the fixture
		// parks in a STABLE state (bed at capacity stalls further settling), so
		// the poll has no timing window to miss.
		SettlingBasinBlockEntity be = buildBasin(helper, 5, 2);
		FluidStack slurry = GameTestFixtures.declaredSolid(4.5, Map.of(), 14500,
			"chemicaladdon:sodium_bicarbonate", 10, com.yu1745.chemicaladdon.composition.parity.KernelSolutionState.SolidLocation.SUSPENDED);
		be.getTank().fill(slurry, FluidAction.EXECUTE);
		IFluidHandler overflow = be.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH)
			.orElseThrow(() -> new GameTestAssertException("overflow capability missing"));
		// stable: the 9000 mB bed is full, 1000 mB of solids stay suspended
		waitFor(helper.startSequence()
				.thenIdle(TICKS),
			() -> be.suspendedMb() == 1000 && be.sedimentMb() == 9000)
			.thenExecute(() -> {
				// budgeted skim: within the standing supernatant (1500 mB) — clear
				FluidStack clean = overflow.drain(1000, FluidAction.EXECUTE);
				helper.assertTrue(!clean.isEmpty() && Mixture.deriveSuspendedAmounts(clean).isEmpty(),
					"a budgeted skim returns clear liquid (got " + Mixture.deriveSuspendedAmounts(clean) + ")");
				// asking for more than the supernatant never pulls solids along
				FluidStack rest = overflow.drain(18000, FluidAction.EXECUTE);
				helper.assertTrue(Mixture.deriveSuspendedAmounts(rest).isEmpty() && be.sedimentMb() == 9000 && be.suspendedMb() == 1000,
					"a greedy pump leaves suspension and bed alone (suspended " + be.suspendedMb() + ", bed " + be.sedimentMb() + ")");
				helper.assertTrue(overflow.drain(1000, FluidAction.EXECUTE).isEmpty(), "nothing clear is left to draw");
			})
			.thenSucceed();
	}

	/** With a Baumé gauge the pond holds weak liquor back, then releases one batch that later feed cannot change. */
	@GameTest(template = "empty_15", timeoutTicks = TICKS * 60)
	public static void gaugedPondReleasesConcentratedBatches(GameTestHelper helper) {
		SettlingBasinBlockEntity be = buildBasin(helper, 5, 1);
		helper.setBlock(new BlockPos(4, 2, 0), AllBlocks.BAUME_GAUGE_PANEL.get().defaultBlockState()
			.setValue(net.minecraft.world.level.block.DirectionalBlock.FACING, Direction.NORTH));
		be.getTank().fill(GameTestFixtures.declared(6, Map.of("NaCl", 24.0), 6000), FluidAction.EXECUTE); // 17 °Bé
		IFluidHandler side = be.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH)
			.orElseThrow(() -> new GameTestAssertException("side port missing"));
		waitFor(helper.startSequence().thenIdle(TICKS * 3), be::worksInBatches)
			.thenExecute(() -> {
				helper.assertTrue(be.getClearLayer().isEmpty() && side.drain(100, FluidAction.SIMULATE).isEmpty(),
					"weak brine is held back at " + be.getBaume() + " °Bé");
				be.openSkyForTest(4);
			})
			.thenWaitUntil(() -> helper.assertTrue(!be.getClearLayer().isEmpty(), "waiting for the batch, " + be.getBaume() + " °Bé"))
			.thenExecute(() -> {
				FluidStack first = side.drain(100, FluidAction.EXECUTE);
				helper.assertTrue(first.getAmount() == 100 && Mixture.baume(first) >= 24, "the batch is strong: " + Mixture.baume(first));
				int before = be.getContentsMb();
				int room = 9000 - before;
				helper.assertTrue(side.fill(com.yu1745.chemicaladdon.source.SeawaterIntakeBlockEntity.seawater(20000), FluidAction.EXECUTE) == room,
					"feed enters any time, up to the shared volume");
				FluidStack second = side.drain(100, FluidAction.EXECUTE);
				helper.assertTrue(second.isFluidEqual(first), "feed does not touch the finished batch");
				var saved = be.saveWithoutMetadata();
				var copy = new SettlingBasinBlockEntity(be.getBlockPos(), be.getBlockState());
				copy.load(saved);
				helper.assertTrue(copy.getClearLayer().isFluidStackIdentical(be.getClearLayer()), "the batch survives a reload");
				int total = be.getContentsMb();
				helper.setBlock(new BlockPos(1, 3, 1), Blocks.AIR.defaultBlockState());
				helper.setBlock(new BlockPos(1, 2, 2), Blocks.AIR.defaultBlockState());
				helper.assertTrue(!be.isAssembled() && be.getClearLayer().isEmpty() && total > 0, "a broken pond spills the batch with the rest");
			})
			.thenSucceed();
	}

	/** A real pump under the floor empties the sludge bed into a pot standing beside it. */
	@GameTest(template = "empty_15", timeoutTicks = TICKS * 60)
	public static void pumpDrawsSludgeFromThePondFloor(GameTestHelper helper) {
		SettlingBasinBlockEntity be = GameTestFixtures.buildBasin(helper, new BlockPos(0, 3, 0), 5, 1);
		be.getTank().fill(GameTestFixtures.declaredSolid(4.5, Map.of(), 9000, "chemicaladdon:limestone", 4.5,
			com.yu1745.chemicaladdon.composition.parity.KernelSolutionState.SolidLocation.SUSPENDED), FluidAction.EXECUTE);
		var pot = GameTestFixtures.buildReactor5x5x5(helper, 6, 1, false);
		BlockPos pump = new BlockPos(3, 3, 3);
		helper.setBlock(pump.below(), com.simibubi.create.AllBlocks.FLUID_PIPE.getDefaultState()
			.setValue(BlockStateProperties.UP, true).setValue(BlockStateProperties.EAST, true)
			.setValue(BlockStateProperties.DOWN, false).setValue(BlockStateProperties.WEST, false)
			.setValue(BlockStateProperties.NORTH, false).setValue(BlockStateProperties.SOUTH, false));
		for (int x = 1; x <= 2; x++) {
			helper.setBlock(pump.below().east(x), com.simibubi.create.AllBlocks.GLASS_FLUID_PIPE.getDefaultState()
				.setValue(BlockStateProperties.AXIS, Direction.Axis.X));
		}
		helper.setBlock(pump, com.simibubi.create.AllBlocks.MECHANICAL_PUMP.getDefaultState()
			.setValue(BlockStateProperties.FACING, Direction.DOWN));
		helper.setBlock(pump.north(), com.simibubi.create.AllBlocks.COGWHEEL.getDefaultState()
			.setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
		helper.setBlock(pump.north().below(), com.simibubi.create.AllBlocks.CREATIVE_MOTOR.getDefaultState()
			.setValue(BlockStateProperties.FACING, Direction.UP));
		helper.startSequence()
			.thenWaitUntil(() -> {
				long arrived = pot.getTank().suspendedUnits() + pot.getTank().sedimentUnits();
				helper.assertTrue(arrived >= 3000L * com.yu1745.chemicaladdon.composition.Chemistry.UNIT_PER_MB,
					"sludge in the pot: " + arrived / com.yu1745.chemicaladdon.composition.Chemistry.UNIT_PER_MB
						+ " mB, bed left " + be.sedimentMb() + " mB, pot " + pot.getTank().getTotalAmount() + " mB");
			})
			.thenExecute(() -> {
				int total = be.getContentsMb() + pot.getTank().getTotalAmount();
				helper.assertTrue(Math.abs(total - 9000) <= 5, "pumping keeps the volume: " + total);
				// stop the pump: whatever is still set aside returns to the bed
				helper.setBlock(pump.north().below(), Blocks.AIR.defaultBlockState());
			})
			.thenIdle(TICKS * 5)
			.thenExecute(() -> {
				helper.assertTrue(be.getTank().getTotalAmount() == be.getContentsMb(),
					"no sludge batch is left hanging: " + be.getTank().getTotalAmount() + " of " + be.getContentsMb());
				long solids = (pot.getTank().suspendedUnits() + pot.getTank().sedimentUnits()
					+ be.getTank().suspendedUnits() + be.getTank().sedimentUnits()) / com.yu1745.chemicaladdon.composition.Chemistry.UNIT_PER_MB;
				helper.assertTrue(Math.abs(solids - 4500) <= 10 && be.sedimentMb() > 0, "no solid is lost: " + solids
					+ " mB, bed " + be.sedimentMb() + " mB");
			})
			.thenSucceed();
	}

	/** Pipes, tanks and tooltips name a liquid by its main salt and strength. */
	@GameTest(template = "empty_15")
	public static void mixturesAreNamedBySaltAndStrength(GameTestHelper helper) {
		String brine = named(GameTestFixtures.declared(1, Map.of("NaCl", 5.0), 1000));
		helper.assertTrue(brine.contains("mixture.chemicaladdon.na_cl"), brine);
		String caustic = named(GameTestFixtures.declared(1, Map.of("NaOH", 5.0), 1000));
		helper.assertTrue(caustic.contains("mixture.chemicaladdon.na_oh"), caustic);
		String water = named(GameTestFixtures.declared(1, Map.of(), 1000));
		helper.assertTrue(water.contains("mixture.chemicaladdon.water"), water);
		helper.succeed();
	}

	private static String named(FluidStack stack) {
		return stack.getDisplayName().toString();
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 60)
	public static void basinUnderflowFeedsFilterPress(GameTestHelper helper) {
		// plans/05 §5 池→过滤机联线: the bottom port draws the bed as thickened
		// sludge (~50% solids, reslurried) and the filter press turns it into cake
		// + filtrate — the low-energy continuous pairing
		SettlingBasinBlockEntity be = buildBasin(helper, 5, 1);
		FluidStack slurry = GameTestFixtures.declaredSolid(4.5, Map.of(), 9000,
			"chemicaladdon:sodium_bicarbonate", 4.5, com.yu1745.chemicaladdon.composition.parity.KernelSolutionState.SolidLocation.SUSPENDED);
		be.getTank().fill(slurry, FluidAction.EXECUTE);
		// settle fully, then pull the underflow
		GameTestSequence seq = waitFor(helper.startSequence()
				.thenIdle(TICKS),
			() -> be.suspendedMb() == 0 && be.sedimentMb() == 4500);
		seq.thenExecute(() -> {
				IFluidHandler port = be.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.DOWN)
					.orElseThrow(() -> new GameTestAssertException("underflow capability missing"));
				// the press intake takes 4000 mB — draw the underflow in batches
				FluidStack batch1 = port.drain(4000, FluidAction.EXECUTE);
				int solids1 = Mixture.deriveSuspendedAmounts(batch1).values().stream().mapToInt(Integer::intValue).sum();
				helper.assertTrue(batch1.getAmount() == 4000 && solids1 == 2000,
					"the underflow is thickened sludge: 50% solids (got " + solids1 + ")");
                FilterPressGameTests.build(helper, new BlockPos(8, 2, 8), 1, Direction.EAST);
				FilterPressBlockEntity press = (FilterPressBlockEntity) helper.getBlockEntity(new BlockPos(8, 2, 8));
				press.pinSpeedForTest(64);
				helper.assertTrue(press.getInput().fill(batch1, FluidAction.EXECUTE) == 4000,
					"the press intake accepts the first batch");
			})
			.thenWaitUntil(() -> {
				FilterPressBlockEntity press = (FilterPressBlockEntity) helper.getBlockEntity(new BlockPos(8, 2, 8));
				if (press == null || press.getInput().getTotalAmount() != 0
					|| press.getItems().getStackInSlot(0).isEmpty()) {
					throw new GameTestAssertException("Waiting");
				}
			})
			.thenExecute(() -> {
				FilterPressBlockEntity press = (FilterPressBlockEntity) helper.getBlockEntity(new BlockPos(8, 2, 8));
				// A production line must remove both products between batches.  This
				// also locks the press's no-voiding back-pressure behaviour.
				press.getItems().extractItem(0, 64, false);
				press.getOutput().drain(Integer.MAX_VALUE, FluidAction.EXECUTE);
				// second batch: the rest of the bed (2500 solids, capped at 2000)
				IFluidHandler port = be.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.DOWN)
					.orElseThrow(() -> new GameTestAssertException("underflow capability missing"));
				FluidStack batch2 = port.drain(4000, FluidAction.EXECUTE);
				int solids2 = Mixture.deriveSuspendedAmounts(batch2).values().stream().mapToInt(Integer::intValue).sum();
				helper.assertTrue(batch2.getAmount() == 4000 && solids2 == 2000,
					"the second batch is thickened too (got " + solids2 + ")");
				helper.assertTrue(press.getInput().fill(batch2, FluidAction.EXECUTE) == 4000,
					"the emptied press accepts the complete second batch");
			})
			.thenWaitUntil(() -> {
				FilterPressBlockEntity press = (FilterPressBlockEntity) helper.getBlockEntity(new BlockPos(8, 2, 8));
				if (press == null || press.getInput().getTotalAmount() != 0
					|| press.getItems().getStackInSlot(0).isEmpty()) {
					throw new GameTestAssertException("Waiting");
				}
			})
			.thenExecute(() -> {
				FilterPressBlockEntity press = (FilterPressBlockEntity) helper.getBlockEntity(new BlockPos(8, 2, 8));
				helper.assertTrue(!press.getItems().getStackInSlot(0).isEmpty(),
					"the second thickened batch produces an engine-owned wet cake");
				helper.assertTrue(MixedResidueItem.engineLiquor(press.getItems().getStackInSlot(0)) != null,
					"the cake retains RAW pore liquor while filtrate remains native");
			})
			.thenSucceed();
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 20)
	public static void brokenBasinSpillsContents(GameTestHelper helper) {
		SettlingBasinBlockEntity be = buildBasin(helper);
		be.getTank().fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);
		// break a wall-ring brick -> native water leaves as recoverable wet residue
		BlockPos breach = new BlockPos(1, 2, 1);
		helper.setBlock(breach, Blocks.AIR.defaultBlockState());
		helper.assertFalse(be.isAssembled(), "pool should de-assemble when a wall brick breaks");
		helper.assertTrue(be.getTank().getTotalAmount() == 0, "pool tank should drain fully");
		// poll: a dropped entity is only visible once its chunk's entity section is loaded
		helper.startSequence().thenWaitUntil(() -> {
			var entities = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
				new net.minecraft.world.phys.AABB(helper.absolutePos(breach)).inflate(8));
			helper.assertTrue(entities.stream().map(net.minecraft.world.entity.item.ItemEntity::getItem)
				.anyMatch(stack -> stack.getItem() instanceof com.yu1745.chemicaladdon.item.MixedResidueItem
					&& com.yu1745.chemicaladdon.item.MixedResidueItem.engineLiquor(stack) != null),
				"basin liquor must spill as a recoverable native payload");
		}).thenSucceed();
	}
	/** Builds an open w×w×rings pool: brick floor at y=1, wall rings at y=2..rings+1
	 *  with the controller mid-way on the north wall, interior air. Assembles it. */
	// ------------------------------------------------------- L1 solar pond

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 60)
	public static void bitternGivesPotashThenStaysAsMagnesiumLiquor(GameTestHelper helper) {
		clearDay(helper);
		SettlingBasinBlockEntity be = buildBasin(helper, 9, 1);
		be.openSkyForTest();
		// seawater ~40x concentrated after most rock salt came out: Mg, SO4 and K stay behind
		be.getTank().fill(GameTestFixtures.declared(1.0,
			java.util.Map.of("MgCl2", 1.5, "MgSO4", 0.6, "KCl", 0.4, "NaCl", 0.8), 1000), FluidAction.EXECUTE);
		GameTestFixtures.waitFor(helper.startSequence(), () -> be.getSun() == SettlingBasinBlockEntity.Sun.SPENT)
			.thenExecute(() -> {
				var solids = solids(be);
				com.yu1745.chemicaladdon.ChemicalAddon.LOGGER.info("[bittern] {} mB left, solids {}", be.getTank().getTotalAmount(), solids);
				helper.assertTrue(solids.getOrDefault(POTASH, 0) > 0, "bittern gives potassium chloride: " + solids);
				helper.assertTrue(be.getTank().getTotalAmount() > 0, "a magnesium-rich liquor is left behind");
			})
			.thenSucceed();
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 10)
	public static void baumePanelOnAPoolWallReadsTheBrine(GameTestHelper helper) {
		SettlingBasinBlockEntity be = GameTestFixtures.buildBasin(helper, BlockPos.ZERO, 3, 1);
		BlockPos at = new BlockPos(3, 2, 0); // outside the north wall, beside the controller
		helper.setBlock(at, AllBlocks.BAUME_GAUGE_PANEL.get().defaultBlockState()
			.setValue(net.minecraft.world.level.block.DirectionalBlock.FACING, net.minecraft.core.Direction.NORTH));
		var gauge = (com.yu1745.chemicaladdon.reactor.AbstractBaumeGaugeBlockEntity) helper.getBlockEntity(at);
		be.getTank().fill(GameTestFixtures.declared(.4, java.util.Map.of("NaCl", 2.46), 688), FluidAction.EXECUTE);
		gauge.tick();
		helper.assertTrue(gauge.isAttached() && gauge.getBaume() == 26,
			"saturated brine in a pool reads 26°Bé (got " + gauge.getBaume() + ", attached " + gauge.isAttached() + ")");
		helper.succeed();
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 10)
	public static void coveredPoolDoesNotSunEvaporate(GameTestHelper helper) {
		clearDay(helper);
		SettlingBasinBlockEntity be = buildBasin(helper, 3, 1);
		helper.setBlock(new BlockPos(2, 4, 2), Blocks.STONE.defaultBlockState());
		be.getTank().fill(com.yu1745.chemicaladdon.source.SeawaterIntakeBlockEntity.seawater(1000), FluidAction.EXECUTE);
		helper.runAfterDelay(TICKS * 6, () -> {
			helper.assertTrue(be.getSun() == SettlingBasinBlockEntity.Sun.COVERED, "a roofed pool is shaded: " + be.getSun());
			helper.assertTrue(be.getTank().getTotalAmount() == 1000, "no sun, no loss: " + be.getTank().getTotalAmount());
			helper.succeed();
		});
	}

	private static final net.minecraft.resources.ResourceLocation POTASH =
		new net.minecraft.resources.ResourceLocation(ChemicalAddon.MODID, "potassium_chloride");

	private static java.util.Map<net.minecraft.resources.ResourceLocation, Integer> solids(SettlingBasinBlockEntity be) {
		return GameTestFixtures.solids(be.getTank());
	}

	private static void clearDay(GameTestHelper helper) {
		helper.getLevel().setDayTime(1000);
		helper.getLevel().setWeatherParameters(6000, 0, false, false);
	}

	private static SettlingBasinBlockEntity buildBasin(GameTestHelper helper, int w, int rings) {
		return GameTestFixtures.buildBasin(helper, BlockPos.ZERO, w, rings);
	}

	private static SettlingBasinBlockEntity buildBasin(GameTestHelper helper) {
		return buildBasin(helper, 3, 1);
	}
}
