package com.yu1745.chemicaladdon.reactor;

import com.yu1745.chemicaladdon.registry.AllBlocks;
import com.yu1745.chemicaladdon.vessel.IMasterBound;
import com.yu1745.chemicaladdon.vessel.VesselBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

/**
 * Glazing a live vessel: sneak-using chemical glass on a casing or brick of an
 * assembled shell swaps that block for glass in place. Breaking the wall block
 * first would shrink or de-assemble the vessel and spill its contents; the swap
 * keeps the structure and the contents, and hands back the block it replaced.
 * Functional shell parts (ports, stirring head, ...) and the controller are left alone.
 */
public final class ShellGlazing {

	private ShellGlazing() {
	}

	/** Plain wall blocks (casings) a block of glass may replace. */
	static boolean isGlazable(BlockState state) {
		return state.getBlock() instanceof VesselCasingBlock;
	}

	public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
		Player player = event.getEntity();
		ItemStack held = event.getItemStack();
		if (!player.isSecondaryUseActive() || !held.is(AllBlocks.CHEMICAL_GLASS.get().asItem())) {
			return;
		}
		Level level = event.getLevel();
		BlockPos pos = event.getPos();
		BlockState old = level.getBlockState(pos);
		// masterPos is synced to the client, so both sides agree on whether this cell is live
		if (!isGlazable(old) || !(level.getBlockEntity(pos) instanceof IMasterBound bound) || bound.getMasterPos() == null
			|| !player.mayUseItemAt(pos, event.getFace(), held)) {
			return;
		}
		event.setCanceled(true);
		event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
		if (level.isClientSide || !(bound.getValidMaster() instanceof VesselBlockEntity vessel)) {
			return;
		}
		ItemStack returned = ShellConversion.vanillaOf(old);
		if (returned == null) {
			returned = new ItemStack(old.getBlock());
		}
		if (!vessel.replaceShellBlock(pos, AllBlocks.CHEMICAL_GLASS.get().defaultBlockState())) {
			return;
		}
		if (!player.getAbilities().instabuild) {
			held.shrink(1);
			player.getInventory().placeItemBackInInventory(returned);
		}
		level.playSound(null, pos, SoundEvents.GLASS_PLACE, SoundSource.BLOCKS, 1f, 1f);
	}
}
