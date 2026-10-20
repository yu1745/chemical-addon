package com.yu1745.chemicaladdon.reactor;

import com.yu1745.chemicaladdon.vessel.ShellMaterial;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * Copper vessel casing: a vanilla copper block converted on assembly. Keeps the
 * vanilla oxidation stage (shown through the vanilla texture under the brass
 * frame) and whether it was waxed, so breaking it returns the same vanilla
 * block. Corrosion advances {@link #OXIDATION}; the casing never oxidizes on its own.
 */
public class CopperVesselCasingBlock extends VesselCasingBlock {

	/** 0 copper, 1 exposed, 2 weathered, 3 oxidized — vanilla's WeatherState order. */
	public static final IntegerProperty OXIDATION = IntegerProperty.create("oxidation", 0, 3);
	public static final BooleanProperty WAXED = BooleanProperty.create("waxed");

	public CopperVesselCasingBlock(Properties properties) {
		super(properties, ShellMaterial.COPPER);
		registerDefaultState(defaultBlockState().setValue(OXIDATION, 0).setValue(WAXED, false));
	}

	@Override
	protected IntegerProperty stageProperty() {
		return OXIDATION;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(OXIDATION, WAXED);
	}
}
