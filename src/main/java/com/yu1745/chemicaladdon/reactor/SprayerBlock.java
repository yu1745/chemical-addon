package com.yu1745.chemicaladdon.reactor;

import com.simibubi.create.api.stress.BlockStressValues;
import com.simibubi.create.content.kinetics.base.HorizontalAxisKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.world.level.block.entity.BlockEntityType;

/** Rotary sprayer: hangs one block above a belt or depot and rinses what passes with bleach or acid. */
public class SprayerBlock extends HorizontalAxisKineticBlock implements IBE<SprayerBlockEntity> {

	public SprayerBlock(Properties properties) {
		super(properties);
		BlockStressValues.IMPACTS.register(this, () -> 4.0);
	}

	@Override
	public Class<SprayerBlockEntity> getBlockEntityClass() {
		return SprayerBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends SprayerBlockEntity> getBlockEntityType() {
		return AllBlockEntities.SPRAYER.get();
	}
}
