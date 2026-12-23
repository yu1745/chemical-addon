package com.yu1745.chemicaladdon.reactor;

import com.simibubi.create.api.stress.BlockStressValues;
import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * One section of a rotary kiln. Sections in a row with the same {@link #HORIZONTAL_FACING} are one
 * tube, fed at the back end and discharging at the front; burners stand two blocks below the axis.
 */
public class RotaryKilnBlock extends HorizontalKineticBlock implements IBE<RotaryKilnBlockEntity> {

	public RotaryKilnBlock(Properties properties) {
		super(properties);
		BlockStressValues.IMPACTS.register(this, () -> 4.0);
	}

	/** A section put against a kiln continues it; the first one discharges away from the player. */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		for (Direction side : Direction.Plane.HORIZONTAL) {
			BlockState next = context.getLevel().getBlockState(context.getClickedPos().relative(side));
			if (next.is(this) && next.getValue(HORIZONTAL_FACING).getAxis() == side.getAxis())
				return defaultBlockState().setValue(HORIZONTAL_FACING, next.getValue(HORIZONTAL_FACING));
		}
		return defaultBlockState().setValue(HORIZONTAL_FACING, context.getHorizontalDirection());
	}

	@Override
	public Axis getRotationAxis(BlockState state) {
		return state.getValue(HORIZONTAL_FACING).getAxis();
	}

	@Override
	public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
		return face.getAxis() == getRotationAxis(state);
	}

	@Override
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.ENTITYBLOCK_ANIMATED;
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
