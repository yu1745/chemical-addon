package com.yu1745.chemicaladdon.item;

import java.util.EnumMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * L6 gypsum board: a 2 px panel that sticks to the face it is placed on, so a
 * whole wall or ceiling is boarded over without filling the room. FACING points
 * away from the surface it covers.
 */
public class GypsumBoardBlock extends DirectionalBlock {

	private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

	static {
		SHAPES.put(Direction.UP, Block.box(0, 0, 0, 16, 2, 16));
		SHAPES.put(Direction.DOWN, Block.box(0, 14, 0, 16, 16, 16));
		SHAPES.put(Direction.SOUTH, Block.box(0, 0, 0, 16, 16, 2));
		SHAPES.put(Direction.NORTH, Block.box(0, 0, 14, 16, 16, 16));
		SHAPES.put(Direction.EAST, Block.box(0, 0, 0, 2, 16, 16));
		SHAPES.put(Direction.WEST, Block.box(14, 0, 0, 16, 16, 16));
	}

	public GypsumBoardBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.UP));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(FACING, context.getClickedFace());
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPES.get(state.getValue(FACING));
	}
}
