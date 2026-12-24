package com.yu1745.chemicaladdon.reactor;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;

/** Body block on either side of the core of a machine with a shaft across. */
public class LargeShaftCasingBlock extends LargeGearCasingBlock {

	public LargeShaftCasingBlock(Properties properties) {
		super(properties);
	}

	@Override
	public boolean isSmallCog() {
		return false;
	}

	@Override
	public Axis getRotationAxis(BlockState state) {
		return state.getValue(HORIZONTAL_FACING).getClockWise().getAxis();
	}

	@Override
	public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
		return face.getAxis() == getRotationAxis(state);
	}
}
