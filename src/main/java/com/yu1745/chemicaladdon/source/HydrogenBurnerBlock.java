package com.yu1745.chemicaladdon.source;

import javax.annotation.Nullable;

import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock.HeatLevel;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/**
 * L5 hydrogen burner. It carries Create's {@link BlazeBurnerBlock#HEAT_LEVEL}, so
 * basins, boilers and our vessels read it like a blaze burner: SEETHING while
 * hydrogen is piped in, NONE once it runs dry (see {@link HydrogenBurnerBlockEntity}).
 */
public class HydrogenBurnerBlock extends Block implements EntityBlock {

	public HydrogenBurnerBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(BlazeBurnerBlock.HEAT_LEVEL, HeatLevel.NONE));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(BlazeBurnerBlock.HEAT_LEVEL);
	}

	@Nullable
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new HydrogenBurnerBlockEntity(pos, state);
	}

	@Nullable
	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide || type != AllBlockEntities.HYDROGEN_BURNER.get() ? null
			: (l, p, s, be) -> ((HydrogenBurnerBlockEntity) be).serverTick();
	}
}
