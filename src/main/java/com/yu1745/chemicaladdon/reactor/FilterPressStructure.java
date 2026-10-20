package com.yu1745.chemicaladdon.reactor;

import com.yu1745.chemicaladdon.registry.AllBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Bounded, horizontal three-plane topology. Coordinates are relative to the drive centre. */
public final class FilterPressStructure {
    private FilterPressStructure() {}
    public static BlockPos at(BlockPos drive, Direction facing, int u, int v, int depth) {
        return drive.relative(facing, depth).relative(facing.getCounterClockWise(), u).above(v);
    }
    public static Block required(int size, int u, int v, int depth) {
        int radius = (size + 1) / 2;
        if (Math.abs(u) == radius || Math.abs(v) == radius) return AllBlocks.FILTER_PRESS_FRAME.get();
        if (depth == 1) return AllBlocks.FILTER_PRESS_SCREEN.get();
        if (u == 0 && v == 0) return depth == 0 ? AllBlocks.FILTER_PRESS.get() : AllBlocks.FILTER_PRESS_MANIFOLD.get();
        return Blocks.AIR;
    }
    public static boolean loaded(Level level, BlockPos drive, Direction facing, int size) {
        int r = (size + 1) / 2;
        for (int d = 0; d <= 2; d += 2)
            for (int u = -r; u <= r; u += r * 2)
                if (!level.isLoaded(at(drive, facing, u, 0, d))) return false;
        return true;
    }
    public static int detect(Level level, BlockPos drive, Direction facing) {
        for (int size : new int[] {1, 3, 5}) {
            if (!loaded(level, drive, facing, size)) continue;
            int r = (size + 1) / 2;
            boolean matches = true;
            outer: for (int d = 0; d < 3; d++) for (int v = -r; v <= r; v++) for (int u = -r; u <= r; u++) {
                var state = level.getBlockState(at(drive, facing, u, v, d));
                Block expected = required(size, u, v, d);
                if (expected == Blocks.AIR ? !state.isAir() : !state.is(expected)) {
                    matches = false;
                    break outer;
                }
            }
            if (matches) return size;
        }
        return 0;
    }
    /** Event-only bounded lookup; normal ticks never walk the block footprint. */
    public static void changed(Level level, BlockPos changed) {
        if (level.isClientSide) return;
        for (Direction facing : Direction.Plane.HORIZONTAL) for (int d = 0; d < 3; d++)
            for (int v = -3; v <= 3; v++) for (int u = -3; u <= 3; u++) {
                BlockPos candidate = at(changed, facing, -u, -v, -d);
                if (level.isLoaded(candidate) && level.getBlockEntity(candidate) instanceof FilterPressBlockEntity press
                    && press.getFacing() == facing) press.structureChanged();
            }
    }
}
