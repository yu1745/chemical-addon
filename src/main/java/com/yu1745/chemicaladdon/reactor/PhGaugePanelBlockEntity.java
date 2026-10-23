package com.yu1745.chemicaladdon.reactor;

import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The thin wall-mounted pH plate (薄板): a face-mounted gauge reading the
 * reactor directly behind its mounting face — the S02/S03 panel pattern,
 * reading H⁺ activity (S16).
 */
public class PhGaugePanelBlockEntity extends AbstractPhGaugeBlockEntity {

	public PhGaugePanelBlockEntity(BlockPos pos, BlockState state) {
		super(AllBlockEntities.PH_GAUGE_PANEL.get(), pos, state);
	}
}
