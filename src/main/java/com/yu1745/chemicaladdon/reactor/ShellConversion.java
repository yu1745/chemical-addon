package com.yu1745.chemicaladdon.reactor;

import java.util.List;

import javax.annotation.Nullable;

import com.yu1745.chemicaladdon.registry.AllBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Vanilla blocks players build vessel shells from, and the framed casings they
 * become on assembly (plans/near-term.md, 壳体材质). Players place vanilla copper or
 * bricks; a validated shell converts them in place (same pattern as the decant
 * hose conversion) and breaking a casing returns the vanilla block.
 */
public final class ShellConversion {

	/** Vanilla copper blocks by [waxed][oxidation]. */
	private static final List<List<Block>> COPPER = List.of(
		List.of(Blocks.COPPER_BLOCK, Blocks.EXPOSED_COPPER, Blocks.WEATHERED_COPPER, Blocks.OXIDIZED_COPPER),
		List.of(Blocks.WAXED_COPPER_BLOCK, Blocks.WAXED_EXPOSED_COPPER, Blocks.WAXED_WEATHERED_COPPER,
			Blocks.WAXED_OXIDIZED_COPPER));

	/** Set while a shell block is swapped in place, so neither onPlace nor onRemove treats it as a build/break. */
	private static final ThreadLocal<Boolean> CONVERTING = ThreadLocal.withInitial(() -> false);

	private ShellConversion() {}

	/** The framed casing a vanilla shell block becomes, or null if it is not convertible. */
	@Nullable
	public static BlockState casingFor(BlockState vanilla) {
		for (int waxed = 0; waxed < 2; waxed++) {
			int stage = COPPER.get(waxed).indexOf(vanilla.getBlock());
			if (stage >= 0) {
				return AllBlocks.VESSEL_COPPER.get().defaultBlockState()
					.setValue(CopperVesselCasingBlock.OXIDATION, stage)
					.setValue(CopperVesselCasingBlock.WAXED, waxed == 1);
			}
		}
		if (vanilla.is(Blocks.BRICKS)) {
			return AllBlocks.VESSEL_ACID_BRICK.get().defaultBlockState();
		}
		return null;
	}

	public static boolean isConvertible(BlockState state) {
		return casingFor(state) != null;
	}

	/** The vanilla block a casing drops / is picked as; null for casings with no vanilla source. */
	@Nullable
	public static ItemStack vanillaOf(BlockState casing) {
		if (casing.getBlock() instanceof CopperVesselCasingBlock) {
			int waxed = casing.getValue(CopperVesselCasingBlock.WAXED) ? 1 : 0;
			return new ItemStack(COPPER.get(waxed).get(casing.getValue(CopperVesselCasingBlock.OXIDATION)));
		}
		if (casing.is(AllBlocks.VESSEL_ACID_BRICK.get())) {
			return new ItemStack(Blocks.BRICKS);
		}
		return null;
	}

	/** Convert one shell cell in place if it holds a convertible vanilla block. */
	public static void convertInPlace(Level level, BlockPos pos) {
		BlockState casing = casingFor(level.getBlockState(pos));
		if (casing == null) {
			return;
		}
		whileConverting(() -> level.setBlock(pos, casing, Block.UPDATE_ALL));
	}

	/**
	 * Run a shell-block swap that must not count as building or breaking: the new
	 * block's onPlace skips the re-form scan and the old block's onRemove does not
	 * shrink or de-assemble its vessel.
	 */
	public static void whileConverting(Runnable swap) {
		CONVERTING.set(true);
		try {
			swap.run();
		} finally {
			CONVERTING.set(false);
		}
	}

	public static boolean isConverting() {
		return CONVERTING.get();
	}
}
