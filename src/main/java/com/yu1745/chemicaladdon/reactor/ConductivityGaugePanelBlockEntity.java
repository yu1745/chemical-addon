package com.yu1745.chemicaladdon.reactor;

import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The thin wall-mounted conductivity plate (薄板): a face-mounted gauge reading
 * the reactor directly behind its mounting face — the S02/S03 panel pattern,
 * reading ionic strength (S18).
 */
public class ConductivityGaugePanelBlockEntity extends AbstractConductivityGaugeBlockEntity {

	public ConductivityGaugePanelBlockEntity(BlockPos pos, BlockState state) {
		super(AllBlockEntities.CONDUCTIVITY_GAUGE_PANEL.get(), pos, state);
	}
}
