package com.yu1745.chemicaladdon.reactor;

import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The thin wall-mounted turbidity plate (薄板): a face-mounted gauge reading
 * the reactor directly behind its mounting face — the S02/S03 panel pattern,
 * reading suspended solids in 4 bins (S17).
 */
public class TurbidityGaugePanelBlockEntity extends AbstractTurbidityGaugeBlockEntity {

	public TurbidityGaugePanelBlockEntity(BlockPos pos, BlockState state) {
		super(AllBlockEntities.TURBIDITY_GAUGE_PANEL.get(), pos, state);
	}
}
