package com.yu1745.chemicaladdon.reactor;

import com.simibubi.create.api.behaviour.movement.MovementBehaviour;
import com.simibubi.create.api.contraption.BlockMovementChecks;
import com.simibubi.create.api.contraption.BlockMovementChecks.CheckResult;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.yu1745.chemicaladdon.vessel.IMasterBound;
import com.yu1745.chemicaladdon.vessel.VesselBlockEntity;

import net.createmod.catnip.math.VecHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Hangs under a beam on a moving contraption and
 * pushes the salt on a pond floor ahead of it, cell by cell; at the wall the heap is
 * thrown over the rim. Works only while moving towards {@link #FACING}.
 */
public class SaltRakeBlock extends HorizontalDirectionalBlock {

	private static final VoxelShape ALONG_X = Block.box(5, 0, 0, 11, 16, 16);
	private static final VoxelShape ALONG_Z = Block.box(0, 0, 5, 16, 16, 11);

	public SaltRakeBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
	}

	/** Beam above and rake move together; a rake parked in a pond does not break the pond. */
	public static void registerContraptionRules(Block rake) {
		BlockMovementChecks.registerAttachedCheck((state, level, pos, direction) -> !state.is(rake) ? CheckResult.PASS
			: direction == Direction.UP ? CheckResult.SUCCESS : CheckResult.FAIL);
		VesselBlockEntity.INTERIOR_OVERRIDES.add(rake);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(FACING).getAxis() == Direction.Axis.X ? ALONG_X : ALONG_Z;
	}

	/** The pond whose floor {@code pos} is above, found through the wall the rake is heading for. */
	private static SettlingBasinBlockEntity pondAt(Level level, BlockPos pos, Direction heading) {
		for (int i = 1; i <= 14; i++) {
			BlockPos p = pos.relative(heading, i);
			BlockState state = level.getBlockState(p);
			if (state.isAir()) continue;
			BlockEntity be = level.getBlockEntity(p);
			if (be instanceof IMasterBound bound) be = bound.getValidMaster();
			return be instanceof SettlingBasinBlockEntity pond && pond.isAssembled() ? pond : null;
		}
		return null;
	}

	public static class Movement implements MovementBehaviour {

		@Override
		public boolean isActive(MovementContext context) {
			return MovementBehaviour.super.isActive(context)
				&& !VecHelper.isVecPointingTowards(context.relativeMotion, context.state.getValue(FACING).getOpposite());
		}

		@Override
		public Vec3 getActiveAreaOffset(MovementContext context) {
			return Vec3.atLowerCornerOf(context.state.getValue(FACING).getNormal()).scale(.45);
		}

		@Override
		public void visitNewPosition(MovementContext context, BlockPos pos) {
			if (context.world.isClientSide) return;
			Vec3 ahead = context.rotation.apply(Vec3.atLowerCornerOf(context.state.getValue(FACING).getNormal()));
			Direction heading = Direction.getNearest(ahead.x, ahead.y, ahead.z);
			SettlingBasinBlockEntity pond = pondAt(context.world, pos, heading);
			if (pond == null) return;
			if (context.firstMovement) {
				// a fast beam is past its parked cell before the first visit is reported
				BlockPos parked = BlockPos.containing(context.position.subtract(ahead.scale(.45)).subtract(context.motion));
				if (!parked.equals(pos)) pond.rakeCell(parked, heading);
			}
			pond.rakeCell(pos, heading);
		}
	}
}
