package com.yu1745.chemicaladdon.gametest;

import java.util.Map;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.composition.parity.KernelSolutionState;
import com.yu1745.chemicaladdon.fluid.Mixture;
import com.yu1745.chemicaladdon.item.MixedResidueItem;
import com.yu1745.chemicaladdon.reactor.FilterPressBlockEntity;
import com.yu1745.chemicaladdon.reactor.FilterPressBlockEntity.Phase;
import com.yu1745.chemicaladdon.reactor.FilterPressPartBlock;
import com.yu1745.chemicaladdon.reactor.FilterPressStructure;
import com.yu1745.chemicaladdon.registry.AllBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class FilterPressGameTests {
    /** Build three frame rings, screen infill only in the middle, and two central heads. */
    public static FilterPressBlockEntity build(GameTestHelper h, BlockPos origin, int size, Direction facing) {
        int r = (size + 1) / 2;
        int hgt = FilterPressStructure.height(size);
        for (int d = 0; d < hgt; d++) for (int y = -r; y <= r; y++) for (int x = -r; x <= r; x++) {
            var block = Math.abs(x) == r || Math.abs(y) == r ? AllBlocks.FILTER_PRESS_FRAME.get()
                : d > 0 && d < hgt - 1 ? AllBlocks.FILTER_PRESS_SCREEN.get()
                : x == 0 && y == 0 ? (d == 0 ? AllBlocks.FILTER_PRESS.get() : AllBlocks.FILTER_PRESS_MANIFOLD.get()) : Blocks.AIR;
            var state = block.defaultBlockState();
            if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, block == AllBlocks.FILTER_PRESS.get() ? facing
                : Direction.from2DDataValue(Math.floorMod(x + y + d, 4)));
            h.setBlock(FilterPressStructure.at(origin, facing, x, y, d), state);
        }
        var press = (FilterPressBlockEntity) h.getBlockEntity(origin);
        h.assertTrue(press.isStructureValid(), "valid screw press: " + size + ", " + facing);
        press.pinSpeedForTest(0);
        return press;
    }
    public static IFluidHandler fluidPort(GameTestHelper h, BlockPos pos, Direction side) {
        return h.getBlockEntity(pos).getCapability(ForgeCapabilities.FLUID_HANDLER, side)
            .orElseThrow(() -> new IllegalStateException("Missing external port at " + pos + " on " + side));
    }
    private static FluidStack slurry(int area) {
        return GameTestFixtures.declaredSolid(2 * area, Map.of("NaCl", .02 * area), 4000 * area,
            "chemicaladdon:sodium_bicarbonate", 2 * area, KernelSolutionState.SolidLocation.SUSPENDED);
    }
    private static void step(FilterPressBlockEntity press, int ticks) { for (int i = 0; i < ticks; i++) press.serverTick(); }
    private static void until(GameTestHelper h, FilterPressBlockEntity press, Phase phase) {
        for (int i = 0; i < 400 && press.getCyclePhase() != phase; i++) press.serverTick();
        h.assertTrue(press.getCyclePhase() == phase, "reached " + phase + ", got " + press.getCyclePhase());
    }

    @GameTest(template = "empty_15", timeoutTicks = 100)
    public static void screwPressFrameConnections(GameTestHelper h) {
        BlockPos center = new BlockPos(7, 5, 7);
        var frame = AllBlocks.FILTER_PRESS_FRAME.get();
        h.setBlock(center, frame.defaultBlockState());
        var isolated = h.getBlockState(center).getShape(h.getLevel(), h.absolutePos(center)).bounds();
        h.assertTrue(isolated.getXsize() == .25 && isolated.getYsize() == .25 && isolated.getZsize() == .25, "isolated frame is a thin joint");
        for (Direction face : Direction.values()) {
            h.setBlock(center.relative(face), frame.defaultBlockState());
            h.assertTrue(h.getBlockState(center).getValue(net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(face)), "joint extends toward neighbour " + face);
            h.assertTrue(h.getBlockState(center.relative(face)).getValue(net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(face.getOpposite())), "new neighbour joins back " + face);
        }
        for (Direction face : Direction.values()) {
            h.setBlock(center.relative(face), Blocks.AIR);
            h.assertFalse(h.getBlockState(center).getValue(net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(face)), "removal restores exposed end " + face);
        }
        h.setBlock(center.east(), Blocks.STONE);
        h.assertFalse(h.getBlockState(center).getValue(net.minecraft.world.level.block.PipeBlock.EAST), "ordinary blocks do not extend frame beams");
        h.succeed();
    }
    @GameTest(template = "empty_15", timeoutTicks = 300)
    public static void screwPressSizesOrientationsAndReachablePorts(GameTestHelper h) {
        BlockPos origin = new BlockPos(7, 9, 7);
        for (Direction facing : Direction.Plane.HORIZONTAL) for (int size : new int[] {1, 3, 5}) {
            var press = build(h, origin, size, facing);
            int r = (size + 1) / 2;
            int bottom = FilterPressStructure.height(size) - 1;
            h.assertTrue(press.getFilterArea() == size * size && press.calculateStressApplied() == 8 * size * size,
                "area determines capacity and base stress");
            var feedPos = FilterPressStructure.at(origin, facing, -r, 0, bottom - 1);
            var washPos = FilterPressStructure.at(origin, facing, r, 0, bottom - 1);
            var outPos = FilterPressStructure.at(origin, facing, 0, -r, bottom - 1);
            var cakePos = origin.below(bottom);
            var feedSide = facing.getClockWise();
            var washSide = facing.getCounterClockWise();
            var outSide = facing.getOpposite();
            h.assertTrue(h.getBlockState(feedPos.relative(feedSide)).isAir() && h.getBlockState(washPos.relative(washSide)).isAir()
                && h.getBlockState(cakePos.below()).isAir() && h.getBlockState(outPos.relative(outSide)).isAir(), "ports are externally reachable");
            var feed = fluidPort(h, feedPos, feedSide);
            h.assertTrue(feed.getTanks() == 1 && feed.getFluidInTank(0).isEmpty(), "empty chamber is discoverable as a tank by pipes");
            h.assertTrue(feed.getTankCapacity(0) == 4000 * size * size, "scaled feed chamber");
            fluidPort(h, washPos, washSide); fluidPort(h, outPos, outSide);
            h.assertTrue(!press.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.UP).isPresent(), "top drive face reserved for shaft");
            h.assertTrue(h.getBlockEntity(cakePos).getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.DOWN).isPresent(), "bottom cake outlet");
            h.assertTrue(!h.getBlockEntity(washPos).getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.DOWN).isPresent(), "no internal fluid connection");
            var boundary = FilterPressStructure.at(origin, facing, r, 0, 1);
            var original = h.getBlockState(boundary);
            h.setBlock(boundary, Blocks.AIR);
            h.assertFalse(press.isStructureValid(), "broken frame rejects structure");
            h.setBlock(boundary, original);
            h.assertTrue(press.isStructureValid(), "frame repair reforms");
            h.assertTrue(feed.fill(slurry(1), FluidAction.SIMULATE) == 0, "previously cached endpoint stays revoked after rebuilding");
            h.setBlock(boundary, original.setValue(FilterPressPartBlock.FACING, facing.getOpposite()));
            h.assertTrue(press.isStructureValid(), "frame placement direction must not affect formation");
            h.assertTrue(h.getBlockState(boundary).getValue(FilterPressPartBlock.FACING) == facing, "frame appearance follows drive");
            h.assertTrue(h.getBlockState(origin.below()).getValue(FilterPressPartBlock.FACING) == facing, "screen automatically aligned");
            h.assertTrue(h.getBlockState(outPos).getValue(FilterPressPartBlock.FACING) == facing, "manifold automatically aligned");
            for (int d = 0; d < FilterPressStructure.height(size); d++) for (int y = -r; y <= r; y++) for (int x = -r; x <= r; x++)
                h.setBlock(FilterPressStructure.at(origin, facing, x, y, d), Blocks.AIR);
        }
        h.succeed();
    }
    @GameTest(template = "empty_15", timeoutTicks = 300)
    public static void screwPressAreaScalesBatchNotStroke(GameTestHelper h) {
        BlockPos origin = new BlockPos(7, 9, 7);
        for (int size : new int[] {1, 3, 5}) {
            var press = build(h, origin, size, Direction.EAST);
            int area = size * size;
            press.getInput().fill(slurry(area), FluidAction.EXECUTE);
            press.pinSpeedForTest(32);
            until(h, press, Phase.HOLD_FILTERING);
            h.assertTrue(press.getPlatenExtension() == 1 && press.getInput().getTotalAmount() == 4000 * area, "clamping does not consume the batch");
            until(h, press, Phase.OPENING);
            h.assertTrue(press.getItems().getStackInSlot(0).isEmpty() && !press.getPendingCake().getStackInSlot(0).isEmpty(), "cake remains enclosed until opened");
            until(h, press, Phase.IDLE);
            var cake = press.getItems().getStackInSlot(0);
            double mol = MixedResidueItem.engineSolids(cake).stream().mapToDouble(KernelSolutionState.SolidPhase::mol).sum();
            h.assertTrue(Math.abs(mol - 2 * area) < 1e-6, "1:9:25 quantitative cake inventory, got " + mol);
            h.assertTrue(press.getPlatenExtension() == 0 && press.getInput().getTotalAmount() == 0, "fully opened and feed emptied");
            h.assertTrue(Mixture.engineSolution(press.getOutput().getFluids().get(0)).solids().isEmpty(), "no solids enter filtrate");
            h.assertTrue(press.getOutput().getTotalAmount() + MixedResidueItem.engineLiquor(cake).referenceMb() == 4000 * area, "cake liquor plus filtrate retains transport volume");
            int r = (size + 1) / 2;
            for (int d = 0; d < FilterPressStructure.height(size); d++) for (int y = -r; y <= r; y++) for (int x = -r; x <= r; x++)
                h.setBlock(FilterPressStructure.at(origin, Direction.EAST, x, y, d), Blocks.AIR);
        }
        h.succeed();
    }
    @GameTest(template = "empty_15", timeoutTicks = 300)
    public static void screwPressPauseSaveAndBlockedDischarge(GameTestHelper h) {
        var origin = new BlockPos(5, 4, 5);
        var press = build(h, origin, 3, Direction.SOUTH);
        press.getInput().fill(slurry(9), FluidAction.EXECUTE);
        press.pinSpeedForTest(32); step(press, 18); press.pinSpeedForTest(0);
        float before = press.getPlatenExtension(); var inventory = press.getInput().serializeNBT();
        step(press, 30);
        h.assertTrue(before == press.getPlatenExtension() && inventory.equals(press.getInput().serializeNBT()), "power loss freezes motion and inventory");
        var saved = press.saveWithoutMetadata();
        press.load(saved.copy());
        h.assertTrue(before == press.getPlatenExtension() && press.getCyclePhase() == Phase.CLOSING, "mid-stroke save restores exact phase");
        press.pinSpeedForTest(32); until(h, press, Phase.OPENING);
        var cakeSaved = press.saveWithoutMetadata();
        press.load(cakeSaved.copy());
        for (int i = 0; i < press.getItems().getSlots(); i++) press.getItems().setStackInSlot(i, new ItemStack(Items.COBBLESTONE, 64));
        until(h, press, Phase.DISCHARGING); step(press, 30);
        var pending = press.getPendingCake().serializeNBT();
        h.assertTrue(press.getCyclePhase() == Phase.DISCHARGING && !press.getPendingCake().getStackInSlot(0).isEmpty(), "blocked outlet keeps complete cake");
        step(press, 50);
        h.assertTrue(pending.equals(press.getPendingCake().serializeNBT()), "blocked cycles never consume pending cake");
        for (int i = 0; i < press.getItems().getSlots(); i++) press.getItems().setStackInSlot(i, ItemStack.EMPTY);
        until(h, press, Phase.IDLE);
        h.assertTrue(!press.getItems().getStackInSlot(0).isEmpty() && press.getPendingCake().getStackInSlot(0).isEmpty(), "unblocking releases cake once");
        h.succeed();
    }

    @GameTest(template = "empty_15", timeoutTicks = 300)
    public static void screwPressLargerAreaFiltersEqualChargeFaster(GameTestHelper h) {
        var origin = new BlockPos(7, 9, 7);
        int previousHoldTicks = Integer.MAX_VALUE;
        for (int size : new int[] {1, 3, 5}) {
            var press = build(h, origin, size, Direction.SOUTH);
            press.getInput().fill(slurry(1), FluidAction.EXECUTE);
            press.pinSpeedForTest(32);
            int closingTicks = 0;
            while (press.getCyclePhase() != Phase.HOLD_FILTERING && closingTicks < 100) { press.serverTick(); closingTicks++; }
            h.assertTrue(closingTicks == 41, "all sizes use identical mechanical clamping duration");
            int holdTicks = 0;
            while (press.getCyclePhase() == Phase.HOLD_FILTERING && holdTicks < 150) { press.serverTick(); holdTicks++; }
            h.assertTrue(press.getCyclePhase() == Phase.OPENING && holdTicks < previousHoldTicks,
                "larger area filters the same charge faster: " + holdTicks + " vs " + previousHoldTicks);
            previousHoldTicks = holdTicks;
            int r = (size + 1) / 2;
            for (int d = 0; d < FilterPressStructure.height(size); d++) for (int y = -r; y <= r; y++) for (int x = -r; x <= r; x++)
                h.setBlock(FilterPressStructure.at(origin, Direction.SOUTH, x, y, d), Blocks.AIR);
        }
        h.succeed();
    }

    @GameTest(template = "empty_15", timeoutTicks = 300)
    public static void screwPressBackPressureAndFractionalSolids(GameTestHelper h) {
        var origin = new BlockPos(5, 4, 5);
        var press = build(h, origin, 1, Direction.WEST);
        press.getInput().fill(GameTestFixtures.declaredSolid(2, Map.of(), 4000,
            "chemicaladdon:sodium_bicarbonate", 2.5, KernelSolutionState.SolidLocation.SUSPENDED), FluidAction.EXECUTE);
        press.getOutput().fill(new FluidStack(net.minecraft.world.level.material.Fluids.WATER, 8000), FluidAction.EXECUTE);
        var input = press.getInput().serializeNBT();
        press.pinSpeedForTest(32); step(press, 250);
        h.assertTrue(press.getCyclePhase() == Phase.IDLE && input.equals(press.getInput().serializeNBT()), "full filtrate stops before clamping without consuming feed");
        press.getOutput().drain(Integer.MAX_VALUE, FluidAction.EXECUTE);
        until(h, press, Phase.OPENING); until(h, press, Phase.IDLE);
        double remaining = press.getInput().getFluids().stream().mapToDouble(f -> { // solids are stored per reference volume
            var state = Mixture.engineSolution(f);
            return state.solids().stream().mapToDouble(KernelSolutionState.SolidPhase::mol).sum() * f.getAmount() / state.referenceMb();
        }).sum();
        double cake = MixedResidueItem.engineSolids(press.getItems().getStackInSlot(0)).stream().mapToDouble(KernelSolutionState.SolidPhase::mol).sum();
        h.assertTrue(Math.abs(remaining - .5) < 1e-8 && Math.abs(cake - 2) < 1e-8, "fractional cake stays in chamber, whole cake discharged");
        h.assertTrue(press.getOutput().getFluids().stream().allMatch(s -> Mixture.engineSolution(s).solids().isEmpty()), "filtrate excludes all suspended solids");
        h.succeed();
    }

    @GameTest(template = "empty_15", timeoutTicks = 300)
    public static void screwPressBrokenDriveRecoversPendingBatch(GameTestHelper h) {
        var origin = new BlockPos(5, 4, 5);
        var press = build(h, origin, 1, Direction.NORTH);
        press.getInput().fill(slurry(1), FluidAction.EXECUTE);
        press.pinSpeedForTest(32); until(h, press, Phase.OPENING);
        var expected = press.recoveryTag();
        h.getLevel().destroyBlock(h.absolutePos(origin), true);
        var drops = h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
            new net.minecraft.world.phys.AABB(h.absolutePos(origin)).inflate(1));
        h.assertTrue(drops.stream().anyMatch(e -> e.getItem().is(AllBlocks.FILTER_PRESS.asItem())
            && e.getItem().hasTag() && expected.equals(e.getItem().getTag().getCompound("BlockEntityTag"))), "broken drive item retains RAW filtrate and pending cake");
        var restored = new FilterPressBlockEntity(h.absolutePos(origin), AllBlocks.FILTER_PRESS.getDefaultState());
        restored.load(expected.copy());
        h.assertTrue(restored.getCyclePhase() == Phase.OPENING && !restored.getPendingCake().getStackInSlot(0).isEmpty(), "new drive can restore exact in-flight batch");
        h.succeed();
    }
}
