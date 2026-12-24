package com.yu1745.chemicaladdon.reactor;

import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * One block of a machine made longer by adding blocks of the same facing. A shaft runs across the
 * facing through each of its two end blocks.
 */
public abstract class SectionBlock extends HorizontalKineticBlock {

	/** whether the machine goes on towards its feed end and its outlet end */
	public static final BooleanProperty BACK = BooleanProperty.create("back"), FRONT = BooleanProperty.create("front");

	protected SectionBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(BACK, false).setValue(FRONT, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder.add(BACK, FRONT));
	}

	/** Whether two blocks are of one machine, given that they lie in line. */
	public static boolean sameMachine(BlockState a, BlockState b) {
		return a.getBlock() instanceof SectionBlock && b.is(a.getBlock()) && a.getValue(HORIZONTAL_FACING) == b.getValue(HORIZONTAL_FACING);
	}

	private BlockState joined(BlockGetter level, BlockPos pos, BlockState state) {
		Direction forward = forward(state.getValue(HORIZONTAL_FACING));
		return state.setValue(BACK, sameMachine(state, level.getBlockState(pos.relative(forward.getOpposite()))))
			.setValue(FRONT, sameMachine(state, level.getBlockState(pos.relative(forward))));
	}

	@Override
	public BlockState updateShape(BlockState state, Direction side, BlockState next, LevelAccessor level, BlockPos pos, BlockPos nextPos) {
		return joined(level, pos, super.updateShape(state, side, next, level, pos, nextPos));
	}

	@Override
	public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
		super.onPlace(state, level, pos, old, moving);
		BlockState joined = joined(level, pos, state);
		if (!level.isClientSide && joined != state) level.setBlockAndUpdate(pos, joined);
	}

	private static boolean isMiddle(BlockState state) {
		return state.getValue(BACK) && state.getValue(FRONT);
	}

	@Override
	protected boolean areStatesKineticallyEquivalent(BlockState old, BlockState next) {
		return super.areStatesKineticallyEquivalent(old, next) && isMiddle(old) == isMiddle(next);
	}

	/** Direction from the feed end to the outlet end of a machine whose facing this is. */
	public abstract Direction forward(Direction facing);

	/** A block put against a machine continues it; the first one empties away from the player. */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		for (Direction side : Direction.values()) {
			BlockState next = context.getLevel().getBlockState(context.getClickedPos().relative(side));
			if (next.is(this) && forward(next.getValue(HORIZONTAL_FACING)).getAxis() == side.getAxis())
				return defaultBlockState().setValue(HORIZONTAL_FACING, next.getValue(HORIZONTAL_FACING));
		}
		return defaultBlockState().setValue(HORIZONTAL_FACING, context.getHorizontalDirection());
	}

	@Override
	public Axis getRotationAxis(BlockState state) {
		return state.getValue(HORIZONTAL_FACING).getClockWise().getAxis();
	}

	@Override
	public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
		return face.getAxis() == getRotationAxis(state) && !isMiddle(state);
	}

	/** Turning a single section would only tear the machine apart. */
	@Override
	public InteractionResult onWrenched(BlockState state, UseOnContext context) {
		return InteractionResult.PASS;
	}
}
