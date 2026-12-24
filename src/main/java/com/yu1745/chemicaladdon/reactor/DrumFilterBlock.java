package com.yu1745.chemicaladdon.reactor;

import com.simibubi.create.foundation.block.IBE;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Drum half sunk in a trough of slurry; the crystals cling to it and a blade at the front takes them off. */
public class DrumFilterBlock extends LargeDrumBlock implements IBE<DrumFilterBlockEntity> {

	public DrumFilterBlock(Properties properties) {
		super(properties, 8);
	}

	@Override
	public int depth() {
		return 3;
	}

	@Override
	public boolean hasCrossShaft() {
		return true;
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

	@Override
	public Class<DrumFilterBlockEntity> getBlockEntityClass() {
		return DrumFilterBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends DrumFilterBlockEntity> getBlockEntityType() {
		return AllBlockEntities.DRUM_FILTER.get();
	}
}
