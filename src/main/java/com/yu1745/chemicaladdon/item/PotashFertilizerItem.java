package com.yu1745.chemicaladdon.item;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Potash fertilizer (L1 product, plans/near-term.md 产品的独有优势): one use
 * grows every crop in a 5×5 area, including the ones bone meal cannot touch
 * (sugar cane, cactus, nether wart), which get a burst of growth ticks.
 */
public class PotashFertilizerItem extends Item {

	public static final int RADIUS = 2;
	/** Random ticks given to crops that only grow on random ticks (cane and cactus need 16 per block). */
	public static final int GROWTH_TICKS = 16;

	private final int radius;
	private final int passes;

	public PotashFertilizerItem(Properties properties) {
		this(properties, RADIUS, 1);
	}

	/** @param passes growth applications per crop (compound fertilizer brings crops to maturity) */
	public PotashFertilizerItem(Properties properties, int radius, int passes) {
		super(properties);
		this.radius = radius;
		this.passes = passes;
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		Level level = context.getLevel();
		BlockPos center = context.getClickedPos();
		if (!(level instanceof ServerLevel server)) {
			return InteractionResult.SUCCESS;
		}
		int grown = 0;
		for (BlockPos pos : BlockPos.betweenClosed(center.offset(-radius, -1, -radius), center.offset(radius, 1, radius))) {
			BlockPos p = pos.immutable();
			boolean any = false;
			for (int i = 0; i < passes && grow(server, p); i++) {
				any = true;
			}
			if (any) {
				grown++;
			}
		}
		if (grown == 0) {
			return InteractionResult.PASS;
		}
		if (context.getPlayer() == null || !context.getPlayer().getAbilities().instabuild) {
			context.getItemInHand().shrink(1);
		}
		return InteractionResult.CONSUME;
	}

	/** Grow one block; true when it was a crop this fertilizer works on. */
	public static boolean grow(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof SugarCaneBlock || state.getBlock() instanceof CactusBlock
			|| state.getBlock() instanceof NetherWartBlock) {
			for (int i = 0; i < GROWTH_TICKS; i++) {
				BlockState now = level.getBlockState(pos);
				if (now.getBlock() != state.getBlock()) {
					break;
				}
				now.randomTick(level, pos, level.random);
			}
			level.levelEvent(1505, pos, 0); // bone meal particles
			return true;
		}
		if (state.getBlock() instanceof BonemealableBlock crop && !(state.getBlock() instanceof net.minecraft.world.level.block.GrassBlock)
			&& crop.isValidBonemealTarget(level, pos, state, false)) {
			crop.performBonemeal(level, level.random, pos, state);
			level.levelEvent(1505, pos, 0);
			return true;
		}
		return false;
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
		tooltip.add(Component.translatable(getDescriptionId() + ".tooltip").withStyle(ChatFormatting.GRAY));
	}
}
