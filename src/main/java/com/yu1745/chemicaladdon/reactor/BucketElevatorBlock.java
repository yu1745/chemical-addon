package com.yu1745.chemicaladdon.reactor;

import com.simibubi.create.api.stress.BlockStressValues;
import com.simibubi.create.foundation.block.IBE;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntityType;

/** Column of buckets on a belt: items go in at the foot and are thrown out in front of the top block. */
public class BucketElevatorBlock extends SectionBlock implements IBE<BucketElevatorBlockEntity> {

	public BucketElevatorBlock(Properties properties) {
		super(properties);
		BlockStressValues.IMPACTS.register(this, () -> 1.0);
	}

	@Override
	public Direction forward(Direction facing) {
		return Direction.UP;
	}

	@Override
	public Class<BucketElevatorBlockEntity> getBlockEntityClass() {
		return BucketElevatorBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends BucketElevatorBlockEntity> getBlockEntityType() {
		return AllBlockEntities.BUCKET_ELEVATOR.get();
	}
}
