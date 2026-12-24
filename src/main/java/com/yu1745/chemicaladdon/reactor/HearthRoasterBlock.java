package com.yu1745.chemicaladdon.reactor;

import com.simibubi.create.foundation.block.IBE;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Upright furnace of hearths one above the other; arms on a shaft from above rake the burning ore down through them. */
public class HearthRoasterBlock extends LargeDrumBlock implements IBE<HearthRoasterBlockEntity> {

	public HearthRoasterBlock(Properties properties) {
		super(properties, 8);
	}

	@Override
	public int depth() {
		return 4;
	}

	@Override
	public boolean isUpright() {
		return true;
	}

	@Override
	public boolean isSmallCog() {
		return false;
	}

	/** The outlet looks at the player. */
	@Override
	protected Direction facingFor(net.minecraft.world.item.context.BlockPlaceContext context) {
		return context.getHorizontalDirection().getOpposite();
	}

	@Override
	public Axis getRotationAxis(BlockState state) {
		return Axis.Y;
	}

	@Override
	public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
		return face == Direction.UP;
	}

	@Override
	public Class<HearthRoasterBlockEntity> getBlockEntityClass() {
		return HearthRoasterBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends HearthRoasterBlockEntity> getBlockEntityType() {
		return AllBlockEntities.HEARTH_ROASTER.get();
	}
}
