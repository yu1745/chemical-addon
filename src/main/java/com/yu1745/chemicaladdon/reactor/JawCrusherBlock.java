package com.yu1745.chemicaladdon.reactor;

import com.simibubi.create.foundation.block.IBE;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Swinging jaw against a fixed one, fed at the top, emptying low at the front; driven by a shaft across. */
public class JawCrusherBlock extends LargeDrumBlock implements IBE<JawCrusherBlockEntity> {

	public JawCrusherBlock(Properties properties) {
		super(properties, 8);
	}

	@Override
	public int depth() {
		return 2;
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
	public Class<JawCrusherBlockEntity> getBlockEntityClass() {
		return JawCrusherBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends JawCrusherBlockEntity> getBlockEntityType() {
		return AllBlockEntities.JAW_CRUSHER.get();
	}
}
