package com.yu1745.chemicaladdon.reactor;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import com.simibubi.create.api.stress.BlockStressValues;
import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Top-shaft vertical drive of the three-layer, variable-area screw filter press. */
public class FilterPressBlock extends HorizontalKineticBlock implements IBE<FilterPressBlockEntity> {
	private static final double STRESS_IMPACT = 8.0;

	public FilterPressBlock(Properties properties) {
		super(properties);
		BlockStressValues.IMPACTS.register(this, () -> STRESS_IMPACT);
	}

	@Override public Axis getRotationAxis(BlockState state) { return Axis.Y; }
	@Override public boolean hasShaftTowards(LevelReader level, BlockPos pos, BlockState state, Direction face) {
		return face == Direction.UP;
	}
	@Override public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
		super.onPlace(state, level, pos, old, moving);
		FilterPressStructure.changed(level, pos);
	}
	@Override public void neighborChanged(BlockState state, Level level, BlockPos pos, net.minecraft.world.level.block.Block block, BlockPos from, boolean moving) {
		super.neighborChanged(state, level, pos, block, from, moving);
		FilterPressStructure.changed(level, pos);
	}
	@Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
		if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof FilterPressBlockEntity press) {
			press.releaseScreens(press.getFilterSize());
		}
		super.onRemove(state, level, pos, next, moving);
		if (!state.is(next.getBlock())) FilterPressStructure.changed(level, pos);
	}
	@Override public java.util.List<net.minecraft.world.item.ItemStack> getDrops(BlockState state,
		net.minecraft.world.level.storage.loot.LootParams.Builder params) {
		var drops = super.getDrops(state, params);
		if (params.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.BLOCK_ENTITY)
			instanceof FilterPressBlockEntity press) {
			for (var stack : drops) if (stack.is(asItem())) stack.getOrCreateTag().put("BlockEntityTag", press.recoveryTag());
		}
		return drops;
	}
	@Override public Class<FilterPressBlockEntity> getBlockEntityClass() { return FilterPressBlockEntity.class; }
	@Override public BlockEntityType<? extends FilterPressBlockEntity> getBlockEntityType() { return AllBlockEntities.FILTER_PRESS.get(); }

	@Nullable
	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return (lvl, pos, st, be) -> {
			if (be instanceof FilterPressBlockEntity filter) {
				filter.serverTick();
			}
		};
	}
}
