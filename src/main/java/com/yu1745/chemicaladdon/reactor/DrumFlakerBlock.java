package com.yu1745.chemicaladdon.reactor;

import com.simibubi.create.api.stress.BlockStressValues;
import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Drum flaker: a heated drum turns in a trough of caustic liquor, the film on it dries and a
 * blade peels it off as flakes at the front ({@link #HORIZONTAL_FACING}). Liquor goes in at the
 * back, heat comes from the burner below, rotation through the two ends.
 */
public class DrumFlakerBlock extends HorizontalKineticBlock implements IBE<DrumFlakerBlockEntity> {

	private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 16, 16);

	public DrumFlakerBlock(Properties properties) {
		super(properties);
		BlockStressValues.IMPACTS.register(this, () -> 4.0);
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
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	public boolean isPathfindable(BlockState state, BlockGetter reader, BlockPos pos, PathComputationType type) {
		return false;
	}

	@Override
	public Class<DrumFlakerBlockEntity> getBlockEntityClass() {
		return DrumFlakerBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends DrumFlakerBlockEntity> getBlockEntityType() {
		return AllBlockEntities.DRUM_FLAKER.get();
	}
}
