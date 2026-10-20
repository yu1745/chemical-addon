package com.yu1745.chemicaladdon.item;

import com.yu1745.chemicaladdon.registry.AllItems;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

/**
 * Copper sulfate as a patina agent (L2 product, plans/near-term.md 产品的独有优势):
 * using a crystal on an unwaxed copper block ages it one oxidation stage at once,
 * so any stage can be set by hand instead of waiting on weathering.
 */
public final class CopperPatina {

	private CopperPatina() {
	}

	/** Age the copper block at {@code pos} one oxidation stage; false when it cannot age further (or is waxed). */
	public static boolean age(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		var next = WeatheringCopper.getNext(state.getBlock());
		if (next.isEmpty()) {
			return false;
		}
		level.setBlock(pos, next.get().withPropertiesOf(state), 11);
		level.levelEvent(3005, pos, 0); // scrape-style particles
		level.playSound(null, pos, SoundEvents.BRUSH_GENERIC, SoundSource.BLOCKS, 1f, 1.2f);
		return true;
	}

	public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
		if (!event.getItemStack().is(AllItems.COPPER_SULFATE.get())) {
			return;
		}
		Level level = event.getLevel();
		BlockPos pos = event.getPos();
		if (WeatheringCopper.getNext(level.getBlockState(pos).getBlock()).isEmpty()) {
			return;
		}
		if (!level.isClientSide && age(level, pos) && !event.getEntity().getAbilities().instabuild) {
			event.getItemStack().shrink(1);
		}
		event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
		event.setCanceled(true);
	}
}
