package com.yu1745.chemicaladdon.item;

import com.yu1745.chemicaladdon.registry.AllItems;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

/**
 * Calcium chloride (and bittern magnesium chloride) as de-icing salt (L4/L6 product, plans/near-term.md 产品的独有优势):
 * scattering one on a block melts snow layers, snow and ice in a 7×7 patch around it
 * (three blocks deep), instead of digging them out one by one.
 */
public final class DeIcingSalt {

	public static final int RADIUS = 3;

	private DeIcingSalt() {
	}

	/** Melt the patch around {@code pos}; returns how many blocks thawed. */
	public static int melt(Level level, BlockPos pos) {
		int thawed = 0;
		for (BlockPos p : BlockPos.betweenClosed(pos.offset(-RADIUS, -1, -RADIUS), pos.offset(RADIUS, 1, RADIUS))) {
			BlockState state = level.getBlockState(p);
			if (state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.POWDER_SNOW)) {
				level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
				thawed++;
			} else if (state.is(Blocks.ICE) || state.is(Blocks.FROSTED_ICE)) {
				level.setBlock(p, Blocks.WATER.defaultBlockState(), 3);
				thawed++;
			}
		}
		if (thawed > 0) {
			level.playSound(null, pos, SoundEvents.SAND_PLACE, SoundSource.BLOCKS, 0.8f, 1.4f);
		}
		return thawed;
	}

	public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
		if (!event.getItemStack().is(AllItems.CALCIUM_CHLORIDE.get()) && !event.getItemStack().is(AllItems.MAGNESIUM_CHLORIDE.get())) {
			return;
		}
		Level level = event.getLevel();
		if (level.isClientSide || melt(level, event.getPos()) == 0) {
			return; // nothing to thaw: the salt keeps its normal use (feeding a vessel)
		}
		if (!event.getEntity().getAbilities().instabuild) {
			event.getItemStack().shrink(1);
		}
		event.setCanceled(true);
		event.setCancellationResult(InteractionResult.SUCCESS);
	}
}
