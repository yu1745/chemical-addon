package com.yu1745.chemicaladdon.reactor;

import com.simibubi.create.api.stress.BlockStressValues;
import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock;
import com.simibubi.create.content.kinetics.simpleRelays.ICogWheel;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A horizontal drum three blocks across, fed at the back and emptying at the front. It has no shaft: a
 * cogwheel beside the ring gear turns it, at a third of the cogwheel's speed.
 */
public abstract class LargeDrumBlock extends HorizontalKineticBlock implements LargeCasingBlock.Core, ICogWheel {

	protected LargeDrumBlock(Properties properties, double impact) {
		super(properties);
		BlockStressValues.IMPACTS.register(this, () -> impact);
	}

	@Override
	public boolean isSmallCog() {
		return true;
	}

	@Override
	public InteractionResult onWrenched(BlockState state, UseOnContext context) {
		return InteractionResult.PASS;
	}

	protected Direction facingFor(BlockPlaceContext context) {
		return context.getHorizontalDirection();
	}

	/** The clicked spot is the bottom of the drum when built on the floor, so that it rests on it. */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockState state = defaultBlockState().setValue(HORIZONTAL_FACING, facingFor(context));
		return LargeCasingBlock.fits(context, state) ? state : null;
	}

	@Override
	public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
		super.onPlace(state, level, pos, old, moving);
		if (!old.is(this)) LargeCasingBlock.fill(level, pos, state);
	}

	@Override
	public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
		super.onRemove(state, level, pos, next, moving);
		if (!next.is(this)) LargeCasingBlock.clear(level, pos, state);
	}

	@Override
	public Axis getRotationAxis(BlockState state) {
		return state.getValue(HORIZONTAL_FACING).getAxis();
	}

	@Override
	public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
		return false;
	}

	@Override
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.ENTITYBLOCK_ANIMATED;
	}
}
