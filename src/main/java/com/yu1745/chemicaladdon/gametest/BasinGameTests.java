package com.yu1745.chemicaladdon.gametest;

import static com.yu1745.chemicaladdon.gametest.GameTestFixtures.hasSpecies;
import static com.yu1745.chemicaladdon.gametest.GameTestFixtures.waitFor;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.item.MixedResidueItem;
import com.yu1745.chemicaladdon.composition.Solution;
import com.yu1745.chemicaladdon.fluid.Mixture;
import com.yu1745.chemicaladdon.reactor.FilterPressBlockEntity;
import com.yu1745.chemicaladdon.reactor.ReactorTank;
import com.yu1745.chemicaladdon.reactor.SettlingBasinBlockEntity;
import com.yu1745.chemicaladdon.registry.AllBlocks;
import com.yu1745.chemicaladdon.registry.AllItems;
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
import net.minecraft.world.level.block.state.BlockState;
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
	public static void basinOverflowSkimsAndEntrains(GameTestHelper helper) {
		// plans/05 §7 step 2: a budgeted surface skim returns clear liquid; an
		// overdrawn pull punches through the supernatant and entrains suspended
		// solids (夹带) — the world-side signal to throttle the pump. The fixture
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
				// overdrawn pull: entrainment
				int creditBeforeOverdraw = be.getClearCreditMb();
				int overdrawRequest = creditBeforeOverdraw + 1000;
				FluidStack dirty = overflow.drain(overdrawRequest, FluidAction.EXECUTE);
				int entrained = Mixture.deriveSuspendedAmounts(dirty).values().stream().mapToInt(Integer::intValue).sum();
				helper.assertTrue(entrained >= 400,
					"an overdrawn pull entrains suspended solids (request=" + overdrawRequest
						+ " creditBefore=" + creditBeforeOverdraw + " got=" + entrained + ")");
			})
			.thenSucceed();
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 100)
	public static void basinOverdrawChurnsBedAndRecovers(GameTestHelper helper) {
		// the churn half of the loop: sustained overdrawn pulls kick the settled
		// bed back into suspension (turbidity the S17 gauge reads — the churn
		// outpaces settling), then throttling lets gravity re-clarify to a
		// stable clear state (plans/05 §7 step 2 降泵速恢复)
		SettlingBasinBlockEntity be = buildBasin(helper, 5, 3);
		FluidStack slurry = GameTestFixtures.declaredSolid(4.5, Map.of(), 18000,
			"chemicaladdon:sodium_bicarbonate", 13.5, com.yu1745.chemicaladdon.composition.parity.KernelSolutionState.SolidLocation.SUSPENDED);
		be.getTank().fill(slurry, FluidAction.EXECUTE);
		IFluidHandler overflow = be.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH)
			.orElseThrow(() -> new GameTestAssertException("overflow capability missing"));
		// A full 13,500 mB bed retains 4,050 mB pore liquor.  An overdraw of
		// clear credit + 1,000 leaves 3,050 mB carrier; it resuspends 2,000 mB,
		// and the 1,800 mB gravity flux leaves 200 mB visibly turbid this step.
		GameTestSequence seq = waitFor(helper.startSequence()
				.thenIdle(TICKS),
			() -> be.suspendedMb() == 0 && be.sedimentMb() == 13500);
		seq.thenExecute(() -> {
				// Cross the actual clear credit by a fixed turbulent margin. The raw
				// carrier remaining in the basin is deliberately nonzero: the pump
				// cannot drain the last mB while a bed retains mother liquor.
				int credit = be.getClearCreditMb();
				FluidStack first = overflow.drain(credit + 1000, FluidAction.EXECUTE);
				helper.assertTrue(!first.isEmpty() && be.getClearCreditMb() == 0,
					"the first overdraw empties clear credit (request=" + (credit + 1000)
						+ ", output=" + first.getAmount() + ")");
			})
			.thenIdle(SettlingBasinBlockEntity.SETTLE_INTERVAL)
			.thenExecute(() -> {
				helper.assertTrue(be.suspendedMb() > 0 && be.sedimentMb() < 13500,
					"first churn must be observable before gravity settles (suspended=" + be.suspendedMb()
						+ ", sediment=" + be.sedimentMb() + ", clear=" + be.getClearCreditMb()
						+ ", total=" + be.getTank().getTotalAmount() + ")");
				int credit = be.getClearCreditMb();
				FluidStack second = overflow.drain(credit + 1000, FluidAction.EXECUTE);
				helper.assertTrue(!second.isEmpty(), "second overdraw must leave a physical slurry sample");
			})
			.thenIdle(SettlingBasinBlockEntity.SETTLE_INTERVAL)
			.thenExecute(() -> helper.assertTrue(be.suspendedMb() > 0 && be.sedimentMb() < 13500,
				"sustained overdraw keeps the bed turbid (suspended=" + be.suspendedMb()
					+ ", sediment=" + be.sedimentMb() + ", clear=" + be.getClearCreditMb()
					+ ", total=" + be.getTank().getTotalAmount() + ")"))
			// Throttle the pump. The following gravity interval must settle the
			// remaining slurry; an explicit assertion exposes all ledger values if it does not.
			.thenIdle(SettlingBasinBlockEntity.SETTLE_INTERVAL)
			.thenExecute(() -> helper.assertTrue(be.suspendedMb() == 0,
				"a throttled basin re-clarifies its remaining carrier (suspended=" + be.suspendedMb()
					+ ", sediment=" + be.sedimentMb() + ", clear=" + be.getClearCreditMb()
					+ ", total=" + be.getTank().getTotalAmount() + ")"))
			.thenSucceed();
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
		helper.startSequence().thenIdle(5).thenExecute(() -> {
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
	public static void sunDriesSeawaterIntoSaltAndBittern(GameTestHelper helper) {
		clearDay(helper);
		SettlingBasinBlockEntity be = buildBasin(helper, 9, 1);
		be.openSkyForTest();
		be.getTank().fill(com.yu1745.chemicaladdon.source.SeawaterIntakeBlockEntity.seawater(2000), FluidAction.EXECUTE);
		GameTestFixtures.waitFor(helper.startSequence(), () -> solids(be).containsKey(ROCK_SALT)
				|| be.getTank().getTotalAmount() < 40)
			.thenExecute(() -> {
				var solids = solids(be);
				com.yu1745.chemicaladdon.ChemicalAddon.LOGGER.info("[solar] {} mB left, solids {}", be.getTank().getTotalAmount(), solids);
				helper.assertTrue(be.getSun() == SettlingBasinBlockEntity.Sun.SUNNY, "an open pool in daylight: " + be.getSun());
				helper.assertTrue(solids.getOrDefault(GYPSUM, 0) > 0, "gypsum crystallises first: " + solids);
				helper.assertTrue(solids.getOrDefault(ROCK_SALT, 0) > 0, "concentrated seawater crystallises salt: " + solids);
			})
			.thenSucceed();
	}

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

	private static final net.minecraft.resources.ResourceLocation ROCK_SALT =
		new net.minecraft.resources.ResourceLocation(ChemicalAddon.MODID, "rock_salt");
	private static final net.minecraft.resources.ResourceLocation POTASH =
		new net.minecraft.resources.ResourceLocation(ChemicalAddon.MODID, "potassium_chloride");
	private static final net.minecraft.resources.ResourceLocation GYPSUM =
		new net.minecraft.resources.ResourceLocation(ChemicalAddon.MODID, "gypsum");

	private static java.util.Map<net.minecraft.resources.ResourceLocation, Integer> solids(SettlingBasinBlockEntity be) {
		java.util.Map<net.minecraft.resources.ResourceLocation, Integer> solids = new java.util.LinkedHashMap<>();
		for (FluidStack f : be.getTank().getFluids()) {
			com.yu1745.chemicaladdon.fluid.Mixture.deriveSedimentAmounts(f).forEach((k, v) -> solids.merge(k, v, Integer::sum));
			com.yu1745.chemicaladdon.fluid.Mixture.deriveSuspendedAmounts(f).forEach((k, v) -> solids.merge(k, v, Integer::sum));
		}
		solids.values().removeIf(v -> v <= 0);
		return solids;
	}

	private static void clearDay(GameTestHelper helper) {
		helper.getLevel().setDayTime(1000);
		helper.getLevel().setWeatherParameters(6000, 0, false, false);
	}

	private static SettlingBasinBlockEntity buildBasin(GameTestHelper helper, int w, int rings) {
		BlockState brick = AllBlocks.VESSEL_COPPER.get().defaultBlockState();
		BlockState controller = AllBlocks.SETTLING_BASIN.get().defaultBlockState();
		int half = (w - 1) / 2;
		int cx = 1 + half;
		for (int x = 1; x <= w; x++) {
			for (int z = 1; z <= w; z++) {
				helper.setBlock(new BlockPos(x, 1, z), brick); // floor
			}
		}
		for (int y = 2; y <= rings + 1; y++) {
			for (int x = 1; x <= w; x++) {
				for (int z = 1; z <= w; z++) {
					if (x == cx && z == cx) {
						continue; // the interior column stays air up to the rim
					}
					if (x == 1 || x == w || z == 1 || z == w) {
						helper.setBlock(new BlockPos(x, y, z), x == cx && z == 1 && y == 2 ? controller : brick);
					}
				}
			}
		}
		SettlingBasinBlockEntity be = (SettlingBasinBlockEntity) helper.getBlockEntity(new BlockPos(cx, 2, 1));
		helper.assertTrue(be.tryAssemble().ok(), w + "x" + w + "x" + rings + " pool should assemble");
		return be;
	}

	/** 3×3×1 pool, assembled. */
	private static SettlingBasinBlockEntity buildBasin(GameTestHelper helper) {
		return buildBasin(helper, 3, 1);
	}
}
