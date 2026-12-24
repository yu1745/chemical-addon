package com.yu1745.chemicaladdon.reactor;

import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.filtering.FilteringBehaviour;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.createmod.catnip.math.VecHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.registries.ForgeRegistries;

/** Without a filter grains fall through; a filter on the feed end names what falls through instead. */
public class VibratingScreenBlockEntity extends SectionBlockEntity {

	private static final double TRAVEL_AT_64_RPM = 0.04;
	private FilteringBehaviour filter;

	public VibratingScreenBlockEntity(BlockPos pos, BlockState state) {
		super(AllBlockEntities.VIBRATING_SCREEN.get(), pos, state);
	}

	@Override
	public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
		super.addBehaviours(behaviours);
		behaviours.add(filter = new FilteringBehaviour(this, new FilterSlot()));
	}

	@Override protected int minLength() { return 2; }
	@Override protected int maxLength() { return 6; }
	@Override protected double spacing() { return .25; }
	@Override protected int parcelSize() { return 4; }

	@Override
	public double travel() {
		return Math.abs(getSpeed()) / 64 * TRAVEL_AT_64_RPM;
	}

	public boolean fallsThrough(ItemStack stack) {
		return filter.getFilter().isEmpty() ? ForgeRegistries.ITEMS.getKey(stack.getItem()).getPath().endsWith("_grain") : filter.test(stack);
	}

	public FilteringBehaviour getFilter() {
		return filter;
	}

	/** Each parcel finds its hole somewhere before the last half block, so the fall spreads under the deck. */
	@Override
	protected void moved(Parcel parcel) {
		double hole = .5 + parcel.luck * (getLength() - 1);
		if (parcel.at < hole || !fallsThrough(parcel.stack)) return;
		throwDown(parcel.stack, hole);
		parcel.stack = ItemStack.EMPTY;
	}

	private void throwDown(ItemStack stack, double at) {
		Vec3 below = Vec3.atCenterOf(worldPosition).add(Vec3.atLowerCornerOf(front().getNormal()).scale(at - .5)).add(0, -.75, 0);
		var item = new net.minecraft.world.entity.item.ItemEntity(level, below.x, below.y, below.z, stack);
		item.setDeltaMovement(Vec3.ZERO);
		level.addFreshEntity(item);
	}

	@Override
	protected Vec3 outlet() {
		return Vec3.atCenterOf(worldPosition).add(Vec3.atLowerCornerOf(front().getNormal()).scale(getLength() - .5 + .25)).add(0, -.1, 0);
	}

	@Override
	@OnlyIn(Dist.CLIENT)
	public void tickAudio() {
		super.tickAudio();
		if (isHead()) MachineSounds.hearScreen(this);
	}

	@Override
	protected AABB landing() {
		return new AABB(worldPosition).minmax(new AABB(worldPosition.relative(front(), getLength()))).move(0, -1, 0);
	}

	/** What lands on the first block of the deck. */
	@Override
	protected AABB inlet() {
		return new AABB(worldPosition).move(0, .7, 0).inflate(.1, 0, .1);
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
		var head = (VibratingScreenBlockEntity) head();
		String state = head.isTooShort() ? "too_short" : head.getSpeed() == 0 ? "no_rotation" : head.isBlocked() ? "blocked" : "running";
		tooltip.add(Component.literal(" ").append(getBlockState().getBlock().getName()));
		tooltip.add(Component.literal(" ").append(Component.translatable("goggles.chemicaladdon.vibrating_screen." + state))
			.withStyle(state.equals("running") ? ChatFormatting.GREEN : ChatFormatting.RED));
		ItemStack named = head.filter.getFilter();
		tooltip.add(Component.literal(" ").append(named.isEmpty() ? Component.translatable("goggles.chemicaladdon.vibrating_screen.grains")
			: Component.translatable("goggles.chemicaladdon.vibrating_screen.filter", named.getHoverName())).withStyle(ChatFormatting.GRAY));
		super.addToGoggleTooltip(tooltip, isPlayerSneaking);
		return true;
	}

	/** On the back of the feed end. */
	private static class FilterSlot extends ValueBoxTransform {

		@Override
		public boolean shouldRender(LevelAccessor level, BlockPos pos, BlockState state) {
			return level.getBlockEntity(pos) instanceof VibratingScreenBlockEntity be && be.isHead() && super.shouldRender(level, pos, state);
		}

		@Override
		public Vec3 getLocalOffset(LevelAccessor level, BlockPos pos, BlockState state) {
			return VecHelper.rotateCentered(VecHelper.voxelSpace(8, 6, 15.5), angle(state), Direction.Axis.Y);
		}

		private static float angle(BlockState state) {
			return net.createmod.catnip.math.AngleHelper.horizontalAngle(state.getValue(SectionBlock.HORIZONTAL_FACING).getOpposite());
		}

		@Override
		public void rotate(LevelAccessor level, BlockPos pos, BlockState state, PoseStack ms) {
			dev.engine_room.flywheel.lib.transform.TransformStack.of(ms).rotateYDegrees(angle(state) + 180);
		}
	}
}
