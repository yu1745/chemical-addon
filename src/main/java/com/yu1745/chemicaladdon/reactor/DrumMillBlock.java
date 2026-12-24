package com.yu1745.chemicaladdon.reactor;

import com.simibubi.create.foundation.block.IBE;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Ball mill (short, grinds lumps to grains) and rod mill (long, breaks rock to lumps). The core is the feed end. */
public class DrumMillBlock extends LargeDrumBlock implements IBE<DrumMillBlockEntity> {

	private final boolean fine;

	private DrumMillBlock(Properties properties, boolean fine) {
		super(properties, 8);
		this.fine = fine;
	}

	public static DrumMillBlock ball(Properties properties) {
		return new DrumMillBlock(properties, true);
	}

	public static DrumMillBlock rod(Properties properties) {
		return new DrumMillBlock(properties, false);
	}

	public boolean isFine() {
		return fine;
	}

	@Override
	public int depth() {
		return fine ? 2 : 3;
	}

	/** Driven at the feed end only; the front is the open mouth. */
	@Override
	public boolean hasShaftTowards(net.minecraft.world.level.LevelReader world, net.minecraft.core.BlockPos pos, BlockState state,
		net.minecraft.core.Direction face) {
		return face == state.getValue(HORIZONTAL_FACING).getOpposite();
	}

	@Override
	public Class<DrumMillBlockEntity> getBlockEntityClass() {
		return DrumMillBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends DrumMillBlockEntity> getBlockEntityType() {
		return AllBlockEntities.DRUM_MILL.get();
	}
}
