package com.yu1745.chemicaladdon.reactor;

import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The thin wall-mounted liquid-level plate (薄板): a face-mounted gauge
 * reading the reactor directly behind its mounting face — the S02/S03 panel
 * pattern, reading the liquid fill percent (S11).
 */
public class LiquidLevelGaugePanelBlockEntity extends AbstractLiquidLevelGaugeBlockEntity {

	public LiquidLevelGaugePanelBlockEntity(BlockPos pos, BlockState state) {
		super(AllBlockEntities.LIQUID_LEVEL_GAUGE_PANEL.get(), pos, state);
	}
}
