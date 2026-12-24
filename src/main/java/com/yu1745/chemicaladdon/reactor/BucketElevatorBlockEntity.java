package com.yu1745.chemicaladdon.reactor;

import java.util.List;

import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public class BucketElevatorBlockEntity extends SectionBlockEntity {

	/** blocks per tick at 32 RPM */
	private static final double TRAVEL_AT_32_RPM = 0.05;

	public BucketElevatorBlockEntity(BlockPos pos, BlockState state) {
		super(AllBlockEntities.BUCKET_ELEVATOR.get(), pos, state);
	}

	@Override protected int minLength() { return 2; }
	@Override protected int maxLength() { return 32; }
	@Override protected double spacing() { return .5; }
	@Override protected int parcelSize() { return 4; }

	@Override
	public double travel() {
		return Math.abs(getSpeed()) / 32 * TRAVEL_AT_32_RPM;
	}

	@Override
	protected Vec3 outlet() {
		return Vec3.atCenterOf(worldPosition).add(Vec3.atLowerCornerOf(front().getNormal()).scale(.75)).add(0, getLength() - 1.1, 0);
	}

	@Override
	@OnlyIn(Dist.CLIENT)
	public void tickAudio() {
		super.tickAudio();
		if (isHead()) MachineSounds.hearElevator(this);
	}

	/** Items thrown against the foot from behind or the sides. */
	@Override
	protected AABB inlet() {
		return new AABB(worldPosition).inflate(.5, 0, .5);
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
		var head = (BucketElevatorBlockEntity) head();
		String state = head.isTooShort() ? "too_short" : head.getSpeed() == 0 ? "no_rotation" : head.isBlocked() ? "blocked" : "running";
		tooltip.add(Component.literal(" ").append(getBlockState().getBlock().getName()));
		tooltip.add(Component.literal(" ").append(Component.translatable("goggles.chemicaladdon.bucket_elevator." + state))
			.withStyle(state.equals("running") ? ChatFormatting.GREEN : ChatFormatting.RED));
		super.addToGoggleTooltip(tooltip, isPlayerSneaking);
		return true;
	}
}
