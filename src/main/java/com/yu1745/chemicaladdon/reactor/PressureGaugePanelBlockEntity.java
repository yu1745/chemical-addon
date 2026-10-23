package com.yu1745.chemicaladdon.reactor;

import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The thin wall-mounted pressure plate (薄板): a face-mounted gauge that reads
 * the reactor directly behind its mounting face. Not a structural block — it
 * attaches to the OUTSIDE of the vessel and reads through whatever shell block
 * (brick / glass / decant port / the controller itself) it is
 * mounted on, via its master binding.
 */
public class PressureGaugePanelBlockEntity extends AbstractPressureGaugeBlockEntity {

	public PressureGaugePanelBlockEntity(BlockPos pos, BlockState state) {
		super(AllBlockEntities.PRESSURE_GAUGE_PANEL.get(), pos, state);
	}
}
