package com.yu1745.chemicaladdon.item;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * A block under a coat of lime wash (L3 product, plans/near-term.md 产品的独有优势):
 * renders plain white, drops and picks as the block underneath, and a water bottle
 * or bucket washes the coat off again.
 */
public class WhitewashedBlock extends Block implements EntityBlock {

	public WhitewashedBlock(Properties properties) {
		super(properties);
	}

	@Nullable
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new WhitewashedBlockEntity(pos, state);
	}

	/** Coat the block at {@code pos}; false when it is not a plain stone or wooden cube. */
	public static boolean coat(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (!canCoat(level, pos, state)) {
			return false;
		}
		level.setBlock(pos, com.yu1745.chemicaladdon.registry.AllBlocks.WHITEWASHED.get().defaultBlockState(), 3);
		if (level.getBlockEntity(pos) instanceof WhitewashedBlockEntity be) {
			be.setOriginal(state);
		}
		level.playSound(null, pos, SoundEvents.BRUSH_GENERIC, SoundSource.BLOCKS, 1f, 1f);
		return true;
	}

	static boolean canCoat(Level level, BlockPos pos, BlockState state) {
		if (state.hasBlockEntity() || !state.isCollisionShapeFullBlock(level, pos)) {
			return false;
		}
		return state.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE)
			|| state.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_AXE);
	}

	public static boolean wash(Level level, BlockPos pos) {
		if (!(level.getBlockEntity(pos) instanceof WhitewashedBlockEntity be)) {
			return false;
		}
		level.setBlock(pos, be.getOriginal(), 3);
		level.playSound(null, pos, SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS, 0.6f, 1.2f);
		return true;
	}

	@SuppressWarnings("deprecation")
	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
		BlockHitResult hit) {
		ItemStack held = player.getItemInHand(hand);
		boolean bottle = held.is(Items.POTION) && PotionUtils.getPotion(held) == Potions.WATER;
		if (!bottle && !held.is(Items.WATER_BUCKET)) {
			return InteractionResult.PASS;
		}
		if (!level.isClientSide && wash(level, pos) && bottle && !player.getAbilities().instabuild) {
			held.shrink(1);
			player.getInventory().placeItemBackInInventory(new ItemStack(Items.GLASS_BOTTLE));
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@SuppressWarnings("deprecation")
	@Override
	public List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
		if (builder.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof WhitewashedBlockEntity be) {
			return be.getOriginal().getDrops(builder);
		}
		return List.of();
	}

	@Override
	public ItemStack getCloneItemStack(BlockState state, HitResult target, BlockGetter level, BlockPos pos, Player player) {
		if (level.getBlockEntity(pos) instanceof WhitewashedBlockEntity be) {
			return new ItemStack(be.getOriginal().getBlock());
		}
		return ItemStack.EMPTY;
	}
}
