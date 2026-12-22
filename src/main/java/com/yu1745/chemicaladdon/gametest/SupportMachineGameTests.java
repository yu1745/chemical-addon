package com.yu1745.chemicaladdon.gametest;

import static com.yu1745.chemicaladdon.gametest.GameTestFixtures.buildReactor5x5x5;
import static com.yu1745.chemicaladdon.gametest.GameTestFixtures.buildReactor5x5x5Of;
import static com.yu1745.chemicaladdon.gametest.GameTestFixtures.declared;
import static com.yu1745.chemicaladdon.gametest.GameTestFixtures.hasIon;
import static com.yu1745.chemicaladdon.gametest.GameTestFixtures.waitFor;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.composition.Solution;
import com.yu1745.chemicaladdon.fluid.Mixture;
import com.yu1745.chemicaladdon.recipe.ChemicalReactionRecipe;
import com.yu1745.chemicaladdon.reactor.CompressorBlockEntity;
import com.yu1745.chemicaladdon.reactor.ElectrolyzerBlockEntity;
import com.yu1745.chemicaladdon.reactor.HeatExchangerBlockEntity;
import com.yu1745.chemicaladdon.reactor.ReactorControllerBlockEntity;
import com.yu1745.chemicaladdon.reactor.ReactorTank;
import com.yu1745.chemicaladdon.registry.AllBlocks;
import com.yu1745.chemicaladdon.registry.AllFluids;
import com.yu1745.chemicaladdon.vessel.ProcessCapability;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Map;

/** GameTests for standalone energy-driven process machines. */
@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class SupportMachineGameTests {

	private static final int TICKS = 20;

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 40)
	public static void compressorGatesPressureRecipe(GameTestHelper helper) {
		ReactorControllerBlockEntity be = buildReactor5x5x5Of(helper, AllBlocks.VESSEL_STEEL.get().defaultBlockState());
		BlockPos compressorPos = new BlockPos(0, 2, 2);
		helper.setBlock(compressorPos, AllBlocks.COMPRESSOR.get().defaultBlockState());
		CompressorBlockEntity compressor = (CompressorBlockEntity) helper.getBlockEntity(compressorPos);
		be.getTank().fill(new FluidStack(AllFluids.NITROGEN.get().getSource(), 400), FluidAction.EXECUTE);
		be.getTank().fill(new FluidStack(AllFluids.HYDROGEN.get().getSource(), 1200), FluidAction.EXECUTE);
		waitFor(helper.startSequence().thenIdle(TICKS * 2),
			() -> compressor.getStatus() == CompressorBlockEntity.Status.NO_POWER)
			.thenExecute(() -> {
				helper.assertTrue(!be.getStructureCapabilities().has(ProcessCapability.PRESSURIZED),
					"a powerless compressor publishes no pressure capability");
				helper.assertTrue(!hasFluid(be, AllFluids.AMMONIA.get().getSource(), 1),
					"the pressure-gated recipe does not run unpowered");
				for (int i = 0; i < 10; i++) compressor.getEnergy().receiveEnergy(2000, false);
			})
			.thenWaitUntil(() -> {
				if (compressor.getStatus() != CompressorBlockEntity.Status.PRESSURIZING)
					throw new GameTestAssertException("Waiting");
			})
			.thenExecute(() -> helper.assertTrue(be.getStructureCapabilities().has(ProcessCapability.PRESSURIZED),
				"a powered compressor holds the vessel at pressure"))
			.thenWaitUntil(() -> {
				if (!hasFluid(be, AllFluids.AMMONIA.get().getSource(), 300))
					throw new GameTestAssertException("Waiting");
			})
			.thenExecute(() -> helper.assertTrue(hasFluid(be, AllFluids.AMMONIA.get().getSource(), 300),
				"N2 + H2 synthesizes ammonia under pressure"))
			.thenSucceed();
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 20)
	public static void compressorRefusesUnratedShell(GameTestHelper helper) {
		ReactorControllerBlockEntity be = buildReactor5x5x5(helper); // copper shell
		BlockPos compressorPos = new BlockPos(0, 2, 2);
		helper.setBlock(compressorPos, AllBlocks.COMPRESSOR.get().defaultBlockState());
		CompressorBlockEntity compressor = (CompressorBlockEntity) helper.getBlockEntity(compressorPos);
		for (int i = 0; i < 10; i++) compressor.getEnergy().receiveEnergy(2000, false);
		waitFor(helper.startSequence(),
			() -> compressor.getStatus() == CompressorBlockEntity.Status.SHELL_NOT_PRESSURE_RATED)
			.thenExecute(() -> helper.assertTrue(!be.getStructureCapabilities().has(ProcessCapability.PRESSURIZED),
				"a copper shell is never pressurized, even with a powered compressor"))
			.thenSucceed();
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 30)
	public static void ammoniaCorrodesCopperButNotSteel(GameTestHelper helper) {
		ReactorControllerBlockEntity copper = buildReactor5x5x5(helper);
		copper.getTank().fill(declared(1.0, java.util.Map.of("NH3", 2.0), 1000), FluidAction.EXECUTE);
		waitFor(helper.startSequence(), () -> copper.getCorrosion() > 0)
			.thenExecute(() -> helper.assertTrue(copper.getAttackingHazards()
					.contains(com.yu1745.chemicaladdon.vessel.ShellMaterial.Hazard.AMMONIA),
				"free ammonia attacks a copper shell"))
			.thenSucceed();
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 30)
	public static void ammoniaLeavesSteelIntact(GameTestHelper helper) {
		ReactorControllerBlockEntity steel = buildReactor5x5x5Of(helper, AllBlocks.VESSEL_STEEL.get().defaultBlockState());
		steel.getTank().fill(declared(1.0, java.util.Map.of("NH3", 2.0), 1000), FluidAction.EXECUTE);
		helper.runAfterDelay(TICKS * 10, () -> {
			helper.assertTrue(steel.getCorrosion() == 0 && steel.getAttackingHazards().isEmpty(),
				"steel is not vulnerable to ammonia");
			helper.succeed();
		});
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 10)
	public static void acidCorrodesSteelCasingsUntilTheShellIsPerforated(GameTestHelper helper) {
		ReactorControllerBlockEntity steel = buildReactor5x5x5Of(helper, AllBlocks.VESSEL_STEEL.get().defaultBlockState());
		var acid = java.util.EnumSet.of(com.yu1745.chemicaladdon.vessel.ShellMaterial.Hazard.ACID);
		helper.assertTrue(steel.corrodeOneCasing(java.util.EnumSet.of(
				com.yu1745.chemicaladdon.vessel.ShellMaterial.Hazard.AMMONIA)) == null,
			"no steel casing is vulnerable to ammonia");
		helper.assertTrue(steel.corrodeOneCasing(acid) == com.yu1745.chemicaladdon.vessel.ShellMaterial.STEEL,
			"acid hits a steel casing");
		helper.assertTrue(steel.shellDamage().damaged() == 1 && steel.shellDamage().worstStage() == 1,
			"one hit corrodes exactly one casing by one stage");
		for (int i = 0; i < 1000 && steel.isAssembled(); i++) {
			steel.corrodeOneCasing(acid);
		}
		helper.assertTrue(!steel.isAssembled(), "a casing corroded past the worst stage perforates the shell");
		helper.succeed();
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 5)
	public static void corrodedCasingsAreRepairedOneStageAtATime(GameTestHelper helper) {
		BlockPos pos = new BlockPos(2, 2, 2);
		helper.setBlock(pos, AllBlocks.VESSEL_STEEL.get().defaultBlockState()
			.setValue(com.yu1745.chemicaladdon.reactor.VesselCasingBlock.CORROSION, 2));
		var player = helper.makeMockPlayer();
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
			new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 4));
		helper.useBlock(pos, player);
		helper.assertTrue(helper.getBlockState(pos).getValue(com.yu1745.chemicaladdon.reactor.VesselCasingBlock.CORROSION) == 1,
			"an iron ingot patches one corrosion stage of a steel casing");
		helper.setBlock(pos, AllBlocks.VESSEL_COPPER.get().defaultBlockState()
			.setValue(com.yu1745.chemicaladdon.reactor.CopperVesselCasingBlock.OXIDATION, 3));
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
			new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_AXE));
		helper.useBlock(pos, player);
		helper.assertTrue(helper.getBlockState(pos).getValue(com.yu1745.chemicaladdon.reactor.CopperVesselCasingBlock.OXIDATION) == 2,
			"an axe scrapes one oxidation stage off a copper casing");
		helper.succeed();
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 5)
	public static void sneakUsingGlassGlazesALiveShellWithoutSpilling(GameTestHelper helper) {
		var reactor = GameTestFixtures.buildReactor5x5x5(helper);
		reactor.getTank().fill(new net.minecraftforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 3000),
			net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
		int before = reactor.getTank().getTotalAmount();
		var player = helper.makeMockPlayer();
		player.getAbilities().instabuild = false;
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
			new net.minecraft.world.item.ItemStack(AllBlocks.CHEMICAL_GLASS.get(), 4));
		java.util.function.Function<BlockPos, Boolean> use = rel -> {
			BlockPos abs = helper.absolutePos(rel);
			var event = new net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock(player,
				net.minecraft.world.InteractionHand.MAIN_HAND, abs,
				new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(abs),
					net.minecraft.core.Direction.WEST, abs, false));
			com.yu1745.chemicaladdon.reactor.ShellGlazing.onRightClickBlock(event);
			return event.isCanceled();
		};
		BlockPos wall = new BlockPos(0, 3, 2);
		BlockPos corner = new BlockPos(0, 3, 0);
		helper.assertFalse(use.apply(wall), "without sneaking the glass is placed normally, not swapped");
		player.setShiftKeyDown(true);
		helper.assertTrue(use.apply(wall) && use.apply(corner), "sneak-use on a live casing is handled");
		for (BlockPos p : new BlockPos[] { wall, corner }) {
			helper.assertBlockPresent(AllBlocks.CHEMICAL_GLASS.get(), p);
			helper.assertTrue(helper.getBlockEntity(p) instanceof com.yu1745.chemicaladdon.vessel.IMasterBound bound
				&& reactor.getBlockPos().equals(bound.getMasterPos()), "the glass is bound to the vessel at " + p);
		}
		helper.assertTrue(reactor.isAssembled() && reactor.getTank().getTotalAmount() == before,
			"the vessel stays assembled with all " + before + " mB (got " + reactor.getTank().getTotalAmount() + ")");
		helper.assertTrue(player.getMainHandItem().getCount() == 2
			&& player.getInventory().countItem(net.minecraft.world.item.Items.COPPER_BLOCK) == 2,
			"two glass spent, two copper blocks handed back");
		helper.assertFalse(use.apply(new BlockPos(2, 2, 0)), "the controller is not glazed");
		helper.succeed();
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 10)
	public static void vanillaShellConvertsToFramedCasings(GameTestHelper helper) {
		// 3x3x3: vanilla copper everywhere, one weathered waxed block, bricks on the roof
		net.minecraft.world.level.block.state.BlockState copper = net.minecraft.world.level.block.Blocks.COPPER_BLOCK.defaultBlockState();
		for (int x = 1; x <= 3; x++) for (int y = 1; y <= 3; y++) for (int z = 1; z <= 3; z++) {
			if (y == 2 && x == 2 && z == 2) continue;
			helper.setBlock(new BlockPos(x, y, z), y == 3
				? net.minecraft.world.level.block.Blocks.BRICKS.defaultBlockState() : copper);
		}
		BlockPos weathered = new BlockPos(3, 2, 2);
		helper.setBlock(weathered, net.minecraft.world.level.block.Blocks.WAXED_WEATHERED_COPPER.defaultBlockState());
		helper.setBlock(new BlockPos(2, 2, 2), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
		helper.setBlock(new BlockPos(2, 2, 1), AllBlocks.REACTOR_CONTROLLER.get().defaultBlockState());
		ReactorControllerBlockEntity be = (ReactorControllerBlockEntity) helper.getBlockEntity(new BlockPos(2, 2, 1));
		helper.assertTrue(be.tryAssemble().ok(), "a vanilla copper + bricks shell assembles");
		var state = helper.getBlockState(weathered);
		helper.assertTrue(state.is(AllBlocks.VESSEL_COPPER.get())
				&& state.getValue(com.yu1745.chemicaladdon.reactor.CopperVesselCasingBlock.OXIDATION) == 2
				&& state.getValue(com.yu1745.chemicaladdon.reactor.CopperVesselCasingBlock.WAXED),
			"vanilla copper converts to a casing that keeps its oxidation stage and wax");
		helper.assertTrue(helper.getBlockState(new BlockPos(2, 3, 2)).is(AllBlocks.VESSEL_ACID_BRICK.get()),
			"bricks convert to the acid-brick casing");
		var drop = com.yu1745.chemicaladdon.reactor.ShellConversion.vanillaOf(state);
		helper.assertTrue(drop != null && drop.is(net.minecraft.world.item.Items.WAXED_WEATHERED_COPPER),
			"a converted casing returns its original vanilla block");
		helper.assertTrue(be.getShellProfile().materials().equals(java.util.EnumSet.of(
				com.yu1745.chemicaladdon.vessel.ShellMaterial.COPPER, com.yu1745.chemicaladdon.vessel.ShellMaterial.ACID_BRICK)),
			"the converted shell is rated by both casing materials");
		helper.succeed();
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 20)
	public static void fPackageCapabilitiesReviveAndEnergyLoadsAbsolutely(GameTestHelper helper) {
		helper.setBlock(new BlockPos(2, 1, 2), AllBlocks.ELECTROLYZER.get().defaultBlockState());
		helper.setBlock(new BlockPos(4, 1, 2), AllBlocks.HEAT_EXCHANGER.get().defaultBlockState());
		helper.setBlock(new BlockPos(6, 1, 2), AllBlocks.COMPRESSOR.get().defaultBlockState());
		ElectrolyzerBlockEntity cell = (ElectrolyzerBlockEntity) helper.getBlockEntity(new BlockPos(2, 1, 2));
		HeatExchangerBlockEntity hx = (HeatExchangerBlockEntity) helper.getBlockEntity(new BlockPos(4, 1, 2));
		CompressorBlockEntity compressor = (CompressorBlockEntity) helper.getBlockEntity(new BlockPos(6, 1, 2));
		cell.invalidateCaps(); hx.invalidateCaps(); compressor.invalidateCaps();
		cell.reviveCaps(); hx.reviveCaps(); compressor.reviveCaps();
		helper.assertTrue(cell.getCapability(ForgeCapabilities.ENERGY).isPresent()
			&& cell.getCapability(ForgeCapabilities.FLUID_HANDLER).isPresent(), "electrolyzer capabilities revive after a chunk lifecycle");
		helper.assertTrue(hx.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH).isPresent(),
			"heat exchanger capabilities revive after a chunk lifecycle");
		helper.assertTrue(compressor.getCapability(ForgeCapabilities.ENERGY).isPresent(),
			"compressor capability revives after a chunk lifecycle");
		compressor.getEnergy().setEnergyStored(1200);
		CompoundTag saved = compressor.saveWithoutMetadata();
		compressor.getEnergy().setEnergyStored(0);
		compressor.load(saved); compressor.load(saved);
		helper.assertTrue(compressor.getEnergy().getEnergyStored() == 1200,
			"loading the same absolute energy packet twice does not accumulate FE");
		helper.succeed();
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 40)
	public static void heatExchangerRecoversAndConserves(GameTestHelper helper) {
		helper.setBlock(new BlockPos(4, 1, 4), AllBlocks.HEAT_EXCHANGER.get().defaultBlockState());
		HeatExchangerBlockEntity hx = (HeatExchangerBlockEntity) helper.getBlockEntity(new BlockPos(4, 1, 4));
		FluidStack hot = new FluidStack(Fluids.WATER, 1000); com.yu1745.chemicaladdon.fluid.Temperature.set(hot, 80);
		FluidStack cold = new FluidStack(Fluids.WATER, 1000); com.yu1745.chemicaladdon.fluid.Temperature.set(cold, 20);
		IFluidHandler hotPort = hx.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH)
			.orElseThrow(() -> new GameTestAssertException("hot capability missing"));
		IFluidHandler coldPort = hx.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.EAST)
			.orElseThrow(() -> new GameTestAssertException("cold capability missing"));
		helper.assertTrue(hotPort.fill(hot, FluidAction.EXECUTE) == 1000, "the hot port takes the hot stream");
		helper.assertTrue(coldPort.fill(cold, FluidAction.EXECUTE) == 1000, "the cold port takes the cold stream");
		long joulesBefore = joulesOf(hx);
		waitFor(helper.startSequence().thenIdle(TICKS), () -> Math.abs(hx.getDeltaT()) <= 2)
			.thenExecute(() -> {
				helper.assertTrue(hx.getHotTank().getTotalAmount() == 1000 && hx.getColdTank().getTotalAmount() == 1000,
					"no composition moved between the streams");
				long joulesAfter = joulesOf(hx);
				helper.assertTrue(Math.abs(joulesAfter - joulesBefore) <= 4200, "energy is conserved across the pair");
				helper.assertTrue(hx.getRecoveredJ() > 100000, "the recovered-heat meter accumulates");
			}).thenSucceed();
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 20)
	public static void heatExchangerIdleSideExchangesNothing(GameTestHelper helper) {
		helper.setBlock(new BlockPos(4, 1, 4), AllBlocks.HEAT_EXCHANGER.get().defaultBlockState());
		HeatExchangerBlockEntity hx = (HeatExchangerBlockEntity) helper.getBlockEntity(new BlockPos(4, 1, 4));
		FluidStack hot = new FluidStack(Fluids.WATER, 1000); com.yu1745.chemicaladdon.fluid.Temperature.set(hot, 80);
		hx.getHotTank().fill(hot, FluidAction.EXECUTE);
		waitFor(helper.startSequence().thenIdle(TICKS * 2), () -> com.yu1745.chemicaladdon.fluid.Temperature.get(hx.getHotTank().getFluids().get(0)) == 80 && hx.getRecoveredJ() == 0)
			.thenExecute(() -> {
				helper.assertTrue(hx.getRecoveredJ() == 0, "an empty cold side recovers nothing");
				helper.assertTrue(com.yu1745.chemicaladdon.fluid.Temperature.get(hx.getHotTank().getFluids().get(0)) == 80,
					"the hot stream keeps its temperature");
			}).thenSucceed();
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 40)
	public static void electrolyzerRunsBothCellLines(GameTestHelper helper) {
		helper.setBlock(new BlockPos(4, 1, 4), AllBlocks.ELECTROLYZER.get().defaultBlockState());
		ElectrolyzerBlockEntity cell = (ElectrolyzerBlockEntity) helper.getBlockEntity(new BlockPos(4, 1, 4));
		FluidStack brine = GameTestFixtures.declared(2, Map.of("NaCl", .2), 2200);
		cell.getTank().fill(brine, FluidAction.EXECUTE);
		ResourceLocation brineId = new ResourceLocation(ChemicalAddon.MODID, "brine");
		ResourceLocation chlorAlkali = new ResourceLocation(ChemicalAddon.MODID,
			"chemical_reaction/chlor_alkali_electrolysis");
		var liveRecipe = cell.getLevel().getRecipeManager().byKey(chlorAlkali).orElseThrow();
		helper.assertTrue(liveRecipe instanceof ChemicalReactionRecipe,
			"chlor-alkali fixture must resolve the live chemical recipe");
		ChemicalReactionRecipe chlorRecipe = (ChemicalReactionRecipe) liveRecipe;
		helper.assertTrue(chlorRecipe.getSolutions().size() == 1
			&& brineId.equals(chlorRecipe.getSolutions().get(0).speciesId()),
			"chlor-alkali must carry its explicit brine constraint");
		int requiredWater = chlorRecipe.getFluidIngredients().get(0).getRequiredAmount();
		int requiredBrine = chlorRecipe.getSolutions().get(0).amount();
		helper.assertTrue(cell.getTank().waterInventoryMb() >= requiredWater
			&& cell.getTank().countSolution(brineId) >= requiredBrine,
			"fresh brine inventory must satisfy chlor-alkali water=" + requiredWater
				+ " and brine=" + requiredBrine + "; inventory water="
				+ cell.getTank().waterInventoryMb() + ", brine=" + cell.getTank().countSolution(brineId));
		helper.assertTrue(matchesCellRecipe(cell, chlorRecipe),
			"chlor-alkali must match before its first tick; water=" + cell.getTank().waterInventoryMb()
				+ ", brine=" + cell.getTank().countSolution(brineId));
		helper.assertTrue(chlorAlkali.equals(selectedCellRecipe(cell)),
			"the selector must prefer the matching solute-constrained recipe before its first tick; selected="
				+ selectedCellRecipe(cell));
		int waterBeforePreflight = cell.getTank().waterInventoryMb();
		int brineBeforePreflight = cell.getTank().countSolution(brineId);
		for (int i = 0; i < 4; i++) cell.getEnergy().receiveEnergy(2000, false);
		helper.setBlock(new BlockPos(8, 1, 8), AllBlocks.ELECTROLYZER.get().defaultBlockState());
		ElectrolyzerBlockEntity waterCell = (ElectrolyzerBlockEntity) helper.getBlockEntity(new BlockPos(8, 1, 8));
		waterCell.getTank().fill(new FluidStack(Fluids.WATER, 600), FluidAction.EXECUTE);
		for (int i = 0; i < 4; i++) waterCell.getEnergy().receiveEnergy(2000, false);
		waitFor(helper.startSequence().thenIdle(10).thenExecute(() -> {
			// completedTank is a preflight candidate. It runs before this 100-tick
			// batch completes and must not consume source state through shared NBT.
			helper.assertTrue(cell.getTank().waterInventoryMb() == waterBeforePreflight
				&& cell.getTank().countSolution(brineId) == brineBeforePreflight
				&& cell.getEnergy().getEnergyStored() == 8_000,
				"electrolyzer preflight must preserve source brine and FE; water="
					+ cell.getTank().waterInventoryMb() + ", brine=" + cell.getTank().countSolution(brineId)
					+ ", FE=" + cell.getEnergy().getEnergyStored());
		}), () -> hasFluidIn(cell.getTank(), AllFluids.HYDROGEN.get().getSource(), 100)
			&& hasFluidIn(waterCell.getTank(), AllFluids.HYDROGEN.get().getSource(), 200))
			.thenExecute(() -> {
				helper.assertTrue(chlorAlkali.equals(cell.getActiveRecipe()),
					"brine must select the solute-constrained chlor-alkali recipe; selected="
						+ cell.getActiveRecipe() + ", caustic=" + cell.getTank()
						.countSolution(new ResourceLocation(ChemicalAddon.MODID, "caustic_soda_solution")));
				helper.assertTrue(hasFluidIn(cell.getTank(), AllFluids.CHLORINE.get().getSource(), 100),
					"chlor-alkali vents chlorine; selected=" + cell.getActiveRecipe());
				helper.assertTrue(cell.getTank().countSolution(new ResourceLocation(ChemicalAddon.MODID, "caustic_soda_solution")) == 400
					&& cell.getTank().countSolution(brineId) == brineBeforePreflight - 400,
					"400 mB of brine ions become 400 mB of caustic ions");
				helper.assertTrue(Math.abs(cell.getTank().waterInventoryMb() - (waterBeforePreflight - 4)) <= 1
					&& Math.abs(waterCell.getTank().waterInventoryMb() - 596) <= 1,
					"both batches consume 4 mB of water net, returning the caustic carrier water");
				helper.assertTrue(hasFluidIn(waterCell.getTank(), AllFluids.OXYGEN.get().getSource(), 100), "water electrolysis vents oxygen");
				helper.assertTrue(cell.getEnergy().getEnergyStored() == 4000, "the cell pays its FE per batch");
			}).thenSucceed();
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 5)
	public static void electrolyzerSplitsItsThreeOutlets(GameTestHelper helper) {
		helper.setBlock(new BlockPos(4, 1, 4), AllBlocks.ELECTROLYZER.get().defaultBlockState());
		ElectrolyzerBlockEntity cell = (ElectrolyzerBlockEntity) helper.getBlockEntity(new BlockPos(4, 1, 4));
		cell.getTank().fill(new FluidStack(AllFluids.HYDROGEN.get().getSource(), 100), FluidAction.EXECUTE);
		cell.getTank().fill(new FluidStack(AllFluids.CHLORINE.get().getSource(), 100), FluidAction.EXECUTE);
		cell.getTank().fill(new FluidStack(Fluids.WATER, 500), FluidAction.EXECUTE);
		IFluidHandler top = cell.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.UP).orElseThrow(AssertionError::new);
		IFluidHandler bottom = cell.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.DOWN).orElseThrow(AssertionError::new);
		IFluidHandler side = cell.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH).orElseThrow(AssertionError::new);
		helper.assertTrue(top.drain(1000, FluidAction.SIMULATE).getFluid() == AllFluids.HYDROGEN.get().getSource(),
			"the top outlet gives hydrogen");
		helper.assertTrue(side.drain(1000, FluidAction.SIMULATE).getFluid() == AllFluids.CHLORINE.get().getSource(),
			"the side outlet gives chlorine");
		FluidStack liquor = bottom.drain(1000, FluidAction.SIMULATE);
		helper.assertTrue(!liquor.isEmpty() && !liquor.getFluid().getFluidType().isLighterThanAir(),
			"the bottom outlet gives the liquor; got " + liquor.getFluid());
		helper.assertTrue(top.fill(new FluidStack(Fluids.WATER, 100), FluidAction.SIMULATE) == 0
			&& side.fill(new FluidStack(Fluids.WATER, 100), FluidAction.SIMULATE) > 0, "only the side takes feed");
		helper.succeed();
	}

	@GameTest(template = "empty_15")
	public static void bleachingPowderWhitensDyedBlocks(GameTestHelper helper) {
		helper.setBlock(new BlockPos(2, 1, 2), net.minecraft.world.level.block.Blocks.RED_WOOL);
		helper.setBlock(new BlockPos(3, 1, 2), net.minecraft.world.level.block.Blocks.BLUE_STAINED_GLASS);
		helper.setBlock(new BlockPos(4, 1, 2), net.minecraft.world.level.block.Blocks.GREEN_TERRACOTTA);
		for (int x = 2; x <= 4; x++) com.yu1745.chemicaladdon.item.BleachItem.bleach(helper.getLevel(), helper.absolutePos(new BlockPos(x, 1, 2)));
		helper.assertBlockPresent(net.minecraft.world.level.block.Blocks.WHITE_WOOL, new BlockPos(2, 1, 2));
		helper.assertBlockPresent(net.minecraft.world.level.block.Blocks.GLASS, new BlockPos(3, 1, 2));
		helper.assertBlockPresent(net.minecraft.world.level.block.Blocks.TERRACOTTA, new BlockPos(4, 1, 2));
		helper.succeed();
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 10)
	public static void hydrogenBurnerSuperheatsWhileFed(GameTestHelper helper) {
		BlockPos at = new BlockPos(4, 1, 4);
		helper.setBlock(at, AllBlocks.HYDROGEN_BURNER.get().defaultBlockState());
		var burner = (com.yu1745.chemicaladdon.source.HydrogenBurnerBlockEntity) helper.getBlockEntity(at);
		IFluidHandler in = burner.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH).orElseThrow(AssertionError::new);
		helper.assertTrue(in.fill(new FluidStack(Fluids.WATER, 100), FluidAction.EXECUTE) == 0, "only hydrogen goes in");
		helper.assertTrue(in.fill(new FluidStack(AllFluids.HYDROGEN.get().getSource(), 30), FluidAction.EXECUTE) == 30,
			"hydrogen goes in");
		var heat = com.simibubi.create.content.processing.burner.BlazeBurnerBlock.HEAT_LEVEL;
		var none = com.simibubi.create.content.processing.burner.BlazeBurnerBlock.HeatLevel.NONE;
		var seething = com.simibubi.create.content.processing.burner.BlazeBurnerBlock.HeatLevel.SEETHING;
		waitFor(helper.startSequence(), () -> helper.getBlockState(at).getValue(heat) == seething)
			.thenExecute(() -> {
				BlockPos abs = helper.absolutePos(at);
				helper.assertTrue(com.simibubi.create.api.boiler.BoilerHeater.findHeat(helper.getLevel(), abs,
					helper.getLevel().getBlockState(abs)) == 2, "boilers read it as a seething burner");
				helper.assertTrue(com.simibubi.create.content.processing.basin.BasinBlockEntity
					.getHeatLevelOf(helper.getLevel().getBlockState(abs)) == seething, "basins read superheat");
			})
			.thenWaitUntil(() -> helper.assertTrue(helper.getBlockState(at).getValue(heat) == none,
				"it goes out once the hydrogen is spent"))
			.thenSucceed();
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 20)
	public static void electrodePlatesRunParallelBatches(GameTestHelper helper) {
		helper.setBlock(new BlockPos(4, 1, 4), AllBlocks.ELECTROLYZER.get().defaultBlockState());
		ElectrolyzerBlockEntity cell = (ElectrolyzerBlockEntity) helper.getBlockEntity(new BlockPos(4, 1, 4));
		for (int i = 0; i < 3; i++) cell.addPlate();
		cell.getTank().fill(new FluidStack(Fluids.WATER, 1500), FluidAction.EXECUTE);
		cell.getEnergy().setEnergyStored(ElectrolyzerBlockEntity.ENERGY_CAPACITY);
		int before = cell.getEnergy().getEnergyStored();
		waitFor(helper.startSequence(), () -> hasFluidIn(cell.getTank(), AllFluids.HYDROGEN.get().getSource(), 1))
			.thenExecute(() -> {
				int paid = before - cell.getEnergy().getEnergyStored();
				int perBatch = helper.getLevel().getRecipeManager().byKey(new ResourceLocation(ChemicalAddon.MODID,
					"chemical_reaction/water_electrolysis")).map(r -> ((ChemicalReactionRecipe) r).getEnergyFe()).orElseThrow();
				helper.assertTrue(cell.getPlates() == 4 && paid == 4 * perBatch,
					"four plates run four batches in one cycle; paid " + paid + " FE, one batch costs " + perBatch);
			}).thenSucceed();
	}

	/** Diagnose the cell's private complete-input gate without broadening its runtime API. */
	private static boolean matchesCellRecipe(ElectrolyzerBlockEntity cell, ChemicalReactionRecipe recipe) {
		try {
			var method = ElectrolyzerBlockEntity.class.getDeclaredMethod("matchesRecipe", ChemicalReactionRecipe.class);
			method.setAccessible(true);
			return (boolean) method.invoke(cell, recipe);
		} catch (ReflectiveOperationException ex) {
			throw new AssertionError("Cannot inspect the electrolyzer input gate", ex);
		}
	}

	@javax.annotation.Nullable
	private static ResourceLocation selectedCellRecipe(ElectrolyzerBlockEntity cell) {
		try {
			var method = ElectrolyzerBlockEntity.class.getDeclaredMethod("findRecipe");
			method.setAccessible(true);
			ChemicalReactionRecipe selected = (ChemicalReactionRecipe) method.invoke(cell);
			return selected == null ? null : selected.getId();
		} catch (ReflectiveOperationException ex) {
			throw new AssertionError("Cannot inspect the electrolyzer recipe selector", ex);
		}
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 40)
	public static void electrolyzerStallsWithoutPowerThenResumes(GameTestHelper helper) {
		helper.setBlock(new BlockPos(4, 1, 4), AllBlocks.ELECTROLYZER.get().defaultBlockState());
		ElectrolyzerBlockEntity cell = (ElectrolyzerBlockEntity) helper.getBlockEntity(new BlockPos(4, 1, 4));
		cell.getTank().fill(GameTestFixtures.declared(2, Map.of("NaCl", .2), 2200), FluidAction.EXECUTE);
		waitFor(helper.startSequence().thenIdle(TICKS * 2), () -> cell.getStatus() == ElectrolyzerBlockEntity.CellStatus.NO_POWER)
			.thenExecute(() -> {
				helper.assertTrue(cell.getTank().getTotalAmount() == 2200, "a powerless cell consumes nothing");
				helper.assertTrue(cell.getProcessStatus().equals("NO_POWER"), "the status port reads the cell");
				for (int i = 0; i < 4; i++) cell.getEnergy().receiveEnergy(2000, false);
			})
			.thenWaitUntil(() -> { if (!hasFluidIn(cell.getTank(), AllFluids.HYDROGEN.get().getSource(), 100)) throw new GameTestAssertException("Waiting"); })
			.thenExecute(() -> helper.assertTrue(cell.getStatus() != ElectrolyzerBlockEntity.CellStatus.NO_POWER, "a powered cell resumes"))
			.thenSucceed();
	}

	@GameTest(template = "empty_15", timeoutTicks = TICKS * 40)
	public static void electrolyzerWaitsForGasExpansionRoom(GameTestHelper helper) {
		helper.setBlock(new BlockPos(4, 1, 4), AllBlocks.ELECTROLYZER.get().defaultBlockState());
		ElectrolyzerBlockEntity cell = (ElectrolyzerBlockEntity) helper.getBlockEntity(new BlockPos(4, 1, 4));
		cell.getTank().fill(new FluidStack(Fluids.WATER, ElectrolyzerBlockEntity.TANK_CAPACITY), FluidAction.EXECUTE);
		cell.getEnergy().setEnergyStored(6000);
		int water = cell.getTank().waterInventoryMb();
		waitFor(helper.startSequence().thenIdle(TICKS).thenExecute(() -> {
			helper.assertTrue(cell.getStatus() == ElectrolyzerBlockEntity.CellStatus.OUTPUT_FULL
				&& cell.getTank().waterInventoryMb() == water && cell.getEnergy().getEnergyStored() == 6000,
				"a full tank cannot expand water into gas or spend FE");
			helper.assertTrue(cell.getTank().drain(296, FluidAction.EXECUTE).getAmount() == 296,
				"make room for exactly one batch after water withdrawal");
		}), () -> hasFluidIn(cell.getTank(), AllFluids.HYDROGEN.get().getSource(), 200))
			.thenExecute(() -> {
				helper.assertTrue(cell.getTank().getTotalAmount() == ElectrolyzerBlockEntity.TANK_CAPACITY
					&& cell.getEnergy().getEnergyStored() == 3000, "one batch fills the tank and pays once");
				FluidStack oxygen = cell.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH)
					.orElseThrow(IllegalStateException::new).drain(1000, FluidAction.SIMULATE);
				helper.assertTrue(oxygen.getFluid() == AllFluids.OXYGEN.get().getSource() && oxygen.getAmount() == 100,
					"the side outlet exposes the entire oxygen batch");
			}).thenSucceed();
	}

	private static long joulesOf(HeatExchangerBlockEntity hx) {
		return Math.round((avgTempOf(hx.getHotTank()) + avgTempOf(hx.getColdTank())) * 1000 * HeatExchangerBlockEntity.SPECIFIC_HEAT);
	}

	private static double avgTempOf(ReactorTank tank) {
		long weighted = 0; int total = 0;
		for (FluidStack stack : tank.getFluids()) { weighted += (long) com.yu1745.chemicaladdon.fluid.Temperature.get(stack) * stack.getAmount(); total += stack.getAmount(); }
		return total > 0 ? (double) weighted / total : 0;
	}

	private static boolean hasFluidIn(ReactorTank tank, Fluid fluid, int min) {
		for (FluidStack stack : tank.getFluids()) if (!Mixture.isMixture(stack) && stack.getFluid() == fluid && stack.getAmount() >= min) return true;
		return false;
	}

	private static boolean hasFluid(ReactorControllerBlockEntity be, Fluid fluid, int minAmount) {
		return hasFluidIn(be.getTank(), fluid, minAmount);
	}
}
