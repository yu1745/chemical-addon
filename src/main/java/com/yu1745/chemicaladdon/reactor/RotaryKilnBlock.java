package com.yu1745.chemicaladdon.reactor;

import com.simibubi.create.foundation.block.IBE;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * One section of a rotary kiln. Sections in a row with the same {@link #HORIZONTAL_FACING} are one
 * tube, fed at the back end and discharging at the front; burners stand two blocks below the axis.
 */
public class RotaryKilnBlock extends LargeDrumBlock implements IBE<RotaryKilnBlockEntity> {

	public RotaryKilnBlock(Properties properties) {
		super(properties, 4);
	}

	@Override
	public int depth() {
		return 1;
	}

	/** Sections of one tube turn together. */
	@Override
	public boolean hasShaftTowards(net.minecraft.world.level.LevelReader world, BlockPos pos, BlockState state, Direction face) {
		return face.getAxis() == getRotationAxis(state) && world.getBlockState(pos.relative(face)) == state;
	}

	/** A section put against a kiln continues it; the first one discharges away from the player. */
	@Override
	protected Direction facingFor(BlockPlaceContext context) {
		for (Direction side : Direction.Plane.HORIZONTAL) {
			BlockPos next = context.getClickedPos().relative(side);
			BlockState state = context.getLevel().getBlockState(next);
			if (state.is(this) && state.getValue(HORIZONTAL_FACING).getAxis() == side.getAxis()) return state.getValue(HORIZONTAL_FACING);
		}
		return super.facingFor(context);
	}

	@Override
	public Class<RotaryKilnBlockEntity> getBlockEntityClass() {
		return RotaryKilnBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends RotaryKilnBlockEntity> getBlockEntityType() {
		return AllBlockEntities.ROTARY_KILN.get();
	}
}
