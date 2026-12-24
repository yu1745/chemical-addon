package com.yu1745.chemicaladdon.reactor;

import com.simibubi.create.api.stress.BlockStressValues;
import com.simibubi.create.foundation.block.IBE;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Shaking deck: what fits through the mesh drops below it, the rest hops along and falls off the front. */
public class VibratingScreenBlock extends SectionBlock implements IBE<VibratingScreenBlockEntity> {

	private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 12, 16);

	public VibratingScreenBlock(Properties properties) {
		super(properties);
		BlockStressValues.IMPACTS.register(this, () -> 2.0);
	}

	@Override
	public Direction forward(Direction facing) {
		return facing;
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	public Class<VibratingScreenBlockEntity> getBlockEntityClass() {
		return VibratingScreenBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends VibratingScreenBlockEntity> getBlockEntityType() {
		return AllBlockEntities.VIBRATING_SCREEN.get();
	}
}
