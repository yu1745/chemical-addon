package com.yu1745.chemicaladdon.item;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;

/**
 * Bleaching powder (L5 chlorine product, plans/near-term.md 产品的独有优势): strips the dye
 * from a block, which vanilla can never undo. Wool, carpet, beds and concrete go white,
 * terracotta back to plain terracotta, stained glass (and panes) back to clear glass,
 * candles back to plain candles. One powder per block.
 */
public class BleachItem extends Item {

	private static final String[][] BASES = {
		// dyed suffix, undyed block id ("%s" = keep the white variant)
		{ "_stained_glass_pane", "minecraft:glass_pane" },
		{ "_stained_glass", "minecraft:glass" },
		{ "_glazed_terracotta", null },
		{ "_terracotta", "minecraft:terracotta" },
		{ "_concrete_powder", "minecraft:white_concrete_powder" },
		{ "_concrete", "minecraft:white_concrete" },
		{ "_wool", "minecraft:white_wool" },
		{ "_carpet", "minecraft:white_carpet" },
		{ "_candle", "minecraft:candle" },
		{ "_bed", "minecraft:white_bed" },
	};

	public BleachItem(Properties properties) {
		super(properties);
	}

	/** The undyed block for a dyed one, or null when there is nothing to bleach. */
	@Nullable
	public static Block bleached(Block dyed) {
		ResourceLocation id = BuiltInRegistries.BLOCK.getKey(dyed);
		if (!"minecraft".equals(id.getNamespace())) {
			return null;
		}
		String path = id.getPath();
		for (DyeColor color : DyeColor.values()) {
			String prefix = color.getName() + "_";
			if (!path.startsWith(prefix)) {
				continue;
			}
			String rest = path.substring(color.getName().length());
			for (String[] base : BASES) {
				if (rest.equals(base[0])) {
					if (base[1] == null) {
						return null;
					}
					Block target = BuiltInRegistries.BLOCK.get(new ResourceLocation(base[1]));
					return target == dyed || target == Blocks.AIR ? null : target;
				}
			}
		}
		return null;
	}

	/** Bleach the block at {@code pos} (both halves of a bed); false when it carries no dye. */
	public static boolean bleach(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		Block target = bleached(state.getBlock());
		if (target == null) {
			return false;
		}
		if (state.getBlock() instanceof BedBlock) {
			BlockPos other = pos.relative(BedBlock.getConnectedDirection(state));
			BlockState otherState = level.getBlockState(other);
			// head first, then foot, without letting either half break the other
			level.setBlock(other, target.withPropertiesOf(otherState), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			level.setBlock(pos, target.withPropertiesOf(state), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			level.blockUpdated(pos, target);
			level.blockUpdated(other, target);
		} else {
			level.setBlock(pos, target.withPropertiesOf(state), Block.UPDATE_ALL);
		}
		level.playSound(null, pos, SoundEvents.GENERIC_EXTINGUISH_FIRE, SoundSource.BLOCKS, 0.4f, 1.6f);
		return true;
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		Level level = context.getLevel();
		if (bleached(level.getBlockState(context.getClickedPos()).getBlock()) == null) {
			return InteractionResult.PASS;
		}
		if (!level.isClientSide && bleach(level, context.getClickedPos())
			&& (context.getPlayer() == null || !context.getPlayer().getAbilities().instabuild)) {
			context.getItemInHand().shrink(1);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
		tooltip.add(Component.translatable(getDescriptionId() + ".tooltip").withStyle(ChatFormatting.GRAY));
	}
}
