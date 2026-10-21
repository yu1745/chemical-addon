package com.yu1745.chemicaladdon.item;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/** Slaked-lime brush: whitewashes stone and wooden cubes, one durability per block. */
public class LimeBrushItem extends Item {

	public LimeBrushItem(Properties properties) {
		super(properties.durability(64));
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		Level level = context.getLevel();
		if (level.getBlockState(context.getClickedPos()).getBlock() instanceof WhitewashedBlock) {
			return InteractionResult.PASS;
		}
		if (level.isClientSide) {
			return WhitewashedBlock.canCoat(level, context.getClickedPos(), level.getBlockState(context.getClickedPos()))
				? InteractionResult.SUCCESS : InteractionResult.PASS;
		}
		if (!WhitewashedBlock.coat(level, context.getClickedPos())) {
			return InteractionResult.PASS;
		}
		if (context.getPlayer() != null) {
			context.getItemInHand().hurtAndBreak(1, context.getPlayer(), p -> p.broadcastBreakEvent(context.getHand()));
		}
		return InteractionResult.CONSUME;
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
		tooltip.add(Component.translatable(getDescriptionId() + ".tooltip").withStyle(ChatFormatting.GRAY));
	}
}
