package com.yu1745.chemicaladdon.reactor;

import java.util.List;

import javax.annotation.Nullable;

import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.simpleRelays.ICogWheel;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.block.IBE;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;

/**
 * The four body blocks beside the core, where the ring gear touches the outside. To the kinetic
 * network each is a cogwheel between the one outside and the core, so the core turns at the outer
 * cogwheel's speed and direction; the drawn drum gears that down.
 */
public class LargeGearCasingBlock extends HorizontalKineticBlock implements IBE<LargeGearCasingBlock.Entity>, ICogWheel, LargeCasing {

	public LargeGearCasingBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder.add(LargeCasingBlock.ACROSS, LargeCasingBlock.UP));
	}

	@Override
	public String getDescriptionId() {
		return LargeCasingBlock.UNNAMED;
	}

	@Override
	public boolean isSmallCog() {
		return true;
	}

	@Override
	public Axis getRotationAxis(BlockState state) {
		return state.getValue(HORIZONTAL_FACING).getAxis();
	}

	@Override
	public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
		return false;
	}

	@Override
	public InteractionResult onWrenched(BlockState state, UseOnContext context) {
		return InteractionResult.PASS;
	}

	@Override
	public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		super.playerWillDestroy(level, pos, state, player);
		LargeCasingBlock.brokenBy(level, pos, state, player);
	}

	@Override
	public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
		super.onRemove(state, level, pos, next, moving);
		if (!next.is(this)) LargeCasingBlock.removed(level, pos, state);
	}

	@Override
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.INVISIBLE;
	}

	@Override
	public float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
		return 1;
	}

	@Override
	public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
		return true;
	}

	@Override
	public ItemStack getCloneItemStack(BlockState state, HitResult target, BlockGetter level, BlockPos pos, Player player) {
		BlockPos core = LargeCasingBlock.core(level, pos, state);
		return core == null ? ItemStack.EMPTY : new ItemStack(level.getBlockState(core).getBlock());
	}

	@Override
	public Class<Entity> getBlockEntityClass() {
		return Entity.class;
	}

	@Override
	public BlockEntityType<? extends Entity> getBlockEntityType() {
		return AllBlockEntities.LARGE_GEAR_CASING.get();
	}

	public static class Entity extends KineticBlockEntity {

		public Entity(BlockPos pos, BlockState state) {
			super(AllBlockEntities.LARGE_GEAR_CASING.get(), pos, state);
		}

		@Nullable
		private BlockEntity coreEntity() {
			BlockPos core = level == null ? null : LargeCasingBlock.core(level, worldPosition, getBlockState());
			return core == null ? null : level.getBlockEntity(core);
		}

		@Override
		public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
			BlockEntity core = coreEntity();
			return core != null ? core.getCapability(cap, side) : super.getCapability(cap, side);
		}

		@Override
		public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
			return coreEntity() instanceof IHaveGoggleInformation core && core.addToGoggleTooltip(tooltip, isPlayerSneaking);
		}
	}
}
