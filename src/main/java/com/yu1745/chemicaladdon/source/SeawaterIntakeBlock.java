package com.yu1745.chemicaladdon.source;

import javax.annotation.Nullable;

import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Seawater intake: placed in the sea, it lets a pump draw seawater (see {@link SeawaterIntakeBlockEntity}). */
public class SeawaterIntakeBlock extends Block implements EntityBlock {

	public SeawaterIntakeBlock(Properties properties) {
		super(properties);
	}

	@Nullable
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new SeawaterIntakeBlockEntity(pos, state);
	}

	@Nullable
	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide || type != AllBlockEntities.SEAWATER_INTAKE.get() ? null
			: (l, p, s, be) -> ((SeawaterIntakeBlockEntity) be).serverTick();
	}
}
