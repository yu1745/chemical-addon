package com.yu1745.chemicaladdon.reactor;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.belt.behaviour.DirectBeltInputBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;

/** Machine in a row of like blocks that carries parcels of items along; the block at the feed end runs it. */
public abstract class SectionBlockEntity extends KineticBlockEntity {

	private static final int MAX_LOOSE_STACKS = 12;

	/** Items on their way; `at` is in blocks from the feed end of the machine. */
	public static final class Parcel {
		public ItemStack stack;
		public double at;
		/** 0..1, drawn once for each parcel: where along the machine something random happens to it */
		final double luck = Math.random();

		Parcel(ItemStack stack, double at) {
			this.stack = stack;
			this.at = at;
		}
	}

	protected final ItemStackHandler feed = new ItemStackHandler(1) {
		@Override
		protected void onContentsChanged(int slot) {
			setChanged();
		}
	};
	protected final List<Parcel> parcels = new ArrayList<>();
	private final LazyOptional<IItemHandler> feedPort = LazyOptional.of(FeedPort::new);
	private int length = 1;
	private int ticks;
	private boolean blocked;

	protected SectionBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	protected abstract int maxLength();

	protected abstract int minLength();

	/** Blocks per tick at the present speed. */
	public abstract double travel();

	/** Blocks between parcels, and items in each. */
	protected abstract double spacing();

	protected abstract int parcelSize();

	/** Where items leave at the outlet end. */
	protected abstract Vec3 outlet();

	/** Loose items inside this are taken in. */
	protected abstract AABB inlet();

	/** Where the product lands; the machine waits while too much lies there. */
	protected AABB landing() {
		return AABB.ofSize(outlet().add(0, -.5, 0), 1.2, 1.6, 1.2);
	}

	@Override
	public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
		super.addBehaviours(behaviours);
		behaviours.add(new DirectBeltInputBehaviour(this).onlyInsertWhen(side -> isHead()));
	}

	public Direction front() {
		return getBlockState().getValue(SectionBlock.HORIZONTAL_FACING);
	}

	public Direction forward() {
		return ((SectionBlock) getBlockState().getBlock()).forward(front());
	}

	@Nullable
	protected SectionBlockEntity section(int offset) {
		return level != null && level.getBlockEntity(worldPosition.relative(forward(), offset)) instanceof SectionBlockEntity other
			&& SectionBlock.sameMachine(getBlockState(), other.getBlockState()) ? other : null;
	}

	public boolean isHead() {
		return section(-1) == null;
	}

	public SectionBlockEntity head() {
		SectionBlockEntity head = this;
		for (int i = 1; i <= 64 && section(-i) != null; i++) head = section(-i);
		return head;
	}

	public int getLength() {
		return length;
	}

	public boolean isBlocked() {
		return blocked;
	}

	public boolean isTooShort() {
		return length < minLength();
	}

	public List<Parcel> getParcels() {
		return parcels;
	}

	/** The row turns as one. */
	@Override
	public float propagateRotationTo(KineticBlockEntity target, BlockState stateFrom, BlockState stateTo, BlockPos diff,
		boolean connectedViaAxes, boolean connectedViaCogs) {
		return SectionBlock.sameMachine(stateFrom, stateTo) && Math.abs(diff.get(forward().getAxis())) == 1 && diff.distManhattan(BlockPos.ZERO) == 1 ? 1 : 0;
	}

	@Override
	public void tick() {
		super.tick();
		if (level == null) return;
		if (ticks++ % 10 == 0) {
			length = 1;
			while (length < maxLength() && section(length) != null) length++;
		}
		if (!isHead()) {
			if (!level.isClientSide && !(parcels.isEmpty() && feed.getStackInSlot(0).isEmpty())) spill();
			return;
		}
		if (isTooShort() || getSpeed() == 0) return;
		if (level.isClientSide) {
			if (!blocked) for (Parcel parcel : parcels) parcel.at = Math.min(length, parcel.at + travel());
			return;
		}
		if (ticks % 4 == 0) takeIn();
		boolean wasBlocked = blocked;
		BlockPos out = BlockPos.containing(outlet());
		blocked = !parcels.isEmpty() && (level.getBlockState(out).isCollisionShapeFullBlock(level, out)
			|| level.getEntitiesOfClass(ItemEntity.class, landing()).size() >= MAX_LOOSE_STACKS);
		if (!blocked) {
			for (Parcel parcel : parcels) {
				parcel.at += travel();
				moved(parcel);
			}
			parcels.removeIf(parcel -> parcel.stack.isEmpty());
			while (!parcels.isEmpty() && parcels.get(0).at >= length) throwOut(parcels.remove(0).stack, outlet());
			if ((parcels.isEmpty() || parcels.get(parcels.size() - 1).at >= spacing()) && !feed.getStackInSlot(0).isEmpty()) {
				parcels.add(new Parcel(feed.extractItem(0, parcelSize(), false), 0));
				notifyUpdate();
			}
		}
		if (blocked != wasBlocked || ticks % 10 == 0) notifyUpdate();
	}

	/** May take items out of a parcel on its way. */
	protected void moved(Parcel parcel) {}

	protected void throwOut(ItemStack stack, Vec3 at) {
		ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, stack);
		item.setDeltaMovement(Vec3.atLowerCornerOf(front().getNormal()).scale(.05));
		level.addFreshEntity(item);
	}

	private void takeIn() {
		AABB inlet = inlet();
		for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, inlet)) {
			ItemStack rest = feed.insertItem(0, item.getItem(), false);
			if (rest.isEmpty()) item.discard();
			else if (rest.getCount() != item.getItem().getCount()) item.setItem(rest);
		}
	}

	private void spill() {
		parcels.forEach(parcel -> drop(parcel.stack));
		parcels.clear();
		drop(feed.extractItem(0, 64, false));
		notifyUpdate();
	}

	private void drop(ItemStack stack) {
		net.minecraft.world.Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), stack);
	}

	@Override
	public void destroy() {
		super.destroy();
		spill();
	}

	private final class FeedPort implements IItemHandler {
		@Override public int getSlots() { return 1; }
		@Override public ItemStack getStackInSlot(int slot) { return feed.getStackInSlot(0); }
		@Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) { return feed.insertItem(0, stack, simulate); }
		@Override public ItemStack extractItem(int slot, int amount, boolean simulate) { return ItemStack.EMPTY; }
		@Override public int getSlotLimit(int slot) { return feed.getSlotLimit(0); }
		@Override public boolean isItemValid(int slot, ItemStack stack) { return true; }
	}

	@Override
	public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
		return cap == ForgeCapabilities.ITEM_HANDLER && isHead() ? feedPort.cast() : super.getCapability(cap, side);
	}

	@Override
	public void invalidate() {
		super.invalidate();
		feedPort.invalidate();
	}

	@Override
	protected AABB createRenderBoundingBox() {
		BlockPos end = worldPosition.relative(forward(), maxLength());
		return new AABB(worldPosition).minmax(new AABB(end)).inflate(1);
	}

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		tag.put("Feed", feed.serializeNBT());
		tag.putBoolean("Blocked", blocked);
		ListTag list = new ListTag();
		for (Parcel parcel : parcels) {
			CompoundTag entry = parcel.stack.save(new CompoundTag());
			entry.putDouble("At", parcel.at);
			list.add(entry);
		}
		tag.put("Parcels", list);
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		feed.deserializeNBT(tag.getCompound("Feed"));
		blocked = tag.getBoolean("Blocked");
		parcels.clear();
		for (Tag t : tag.getList("Parcels", Tag.TAG_COMPOUND))
			parcels.add(new Parcel(ItemStack.of((CompoundTag) t), ((CompoundTag) t).getDouble("At")));
	}
}
