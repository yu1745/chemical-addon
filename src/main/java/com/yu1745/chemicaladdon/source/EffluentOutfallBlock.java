package com.yu1745.chemicaladdon.source;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** L6 effluent outfall: the end of a line's waste pipe (see {@link EffluentOutfallBlockEntity}). */
public class EffluentOutfallBlock extends Block implements EntityBlock {

	public EffluentOutfallBlock(Properties properties) {
		super(properties);
	}

	@Nullable
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new EffluentOutfallBlockEntity(pos, state);
	}
}
