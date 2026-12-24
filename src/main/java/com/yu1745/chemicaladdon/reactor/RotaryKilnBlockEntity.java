package com.yu1745.chemicaladdon.reactor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock.HeatLevel;
import com.yu1745.chemicaladdon.recipe.AllRecipeTypes;
import com.yu1745.chemicaladdon.recipe.CalcinationRecipe;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;

/**
 * Rotary kiln: the charge tumbles down a slowly turning, slightly tilted tube and calcines on the
 * way. The section at the feed end runs the whole tube. More burners make it hotter, so length
 * replaces superheating; a faster turn carries more but gives the charge less time over the fire,
 * and what has not had enough comes out raw.
 */
public class RotaryKilnBlockEntity extends KineticBlockEntity {

	public static final int MIN_LENGTH = 3;
	public static final int MAX_LENGTH = 9;
	/** blocks per tick the charge travels at 16 RPM */
	private static final double TRAVEL_AT_16_RPM = 0.02;
	/** items per parcel and blocks between parcels: 96 a minute at 16 RPM */
	private static final int PARCEL = 2;
	private static final double SPACING = 0.5;
	private static final int GAS_CAPACITY = 4000;
	private static final int AMBIENT_C = 20;
	private static final int MAX_C = 1200;
	private static final int MAX_LOOSE_STACKS = 12;

	public enum Status {
		TOO_SHORT, NO_ROTATION, EMPTY, COLD, BLOCKED, RAW, RUNNING
	}

	/** A handful of charge on its way through. */
	public static final class Parcel {
		public ItemStack stack;
		/** blocks from the feed end */
		public double at;
		int cooked;
		boolean done;
		/** by-products beyond the first item result */
		final List<ItemStack> extra = new ArrayList<>();

		Parcel(ItemStack stack) {
			this.stack = stack;
		}
	}

	private final ItemStackHandler feed = new ItemStackHandler(1) {
		@Override
		protected void onContentsChanged(int slot) {
			setChanged();
		}

		@Override
		public boolean isItemValid(int slot, ItemStack stack) {
			return recipeFor(stack) != null;
		}
	};
	private final ReactorTank gas = new ReactorTank(GAS_CAPACITY, this::setChanged);
	private final List<Parcel> parcels = new ArrayList<>();
	private LazyOptional<IItemHandler> feedPort = LazyOptional.of(() -> new FeedPort());
	private LazyOptional<IFluidHandler> gasPort = LazyOptional.of(GasPort::new);
	private Status status = Status.TOO_SHORT;
	private int temperature = AMBIENT_C;
	private int length = 1;
	private int hotSections;
	private int ticks;
	private int rawTicks;
	private long ventedMb;

	public RotaryKilnBlockEntity(BlockPos pos, BlockState state) {
		super(AllBlockEntities.ROTARY_KILN.get(), pos, state);
	}

	public Direction front() {
		return getBlockState().getValue(RotaryKilnBlock.HORIZONTAL_FACING);
	}

	@Nullable
	RotaryKilnBlockEntity section(int offset) {
		return level != null && level.getBlockEntity(worldPosition.relative(front(), offset)) instanceof RotaryKilnBlockEntity other
			&& other.front() == front() ? other : null;
	}

	/** The section at the feed end. */
	public boolean isHead() {
		return section(-1) == null;
	}

	public RotaryKilnBlockEntity head() {
		RotaryKilnBlockEntity head = this;
		for (int i = 1; i <= 64; i++) {
			RotaryKilnBlockEntity next = section(-i);
			if (next == null) break;
			head = next;
		}
		return head;
	}

	/** A cogwheel meshes with this section from outside. */
	public boolean isDriven() {
		for (Direction side : new Direction[] {Direction.UP, Direction.DOWN, front().getClockWise(), front().getCounterClockWise()}) {
			BlockState outside = level.getBlockState(worldPosition.relative(side, 2));
			if (com.simibubi.create.content.kinetics.simpleRelays.ICogWheel.isSmallCog(outside)
				&& ((com.simibubi.create.content.kinetics.base.IRotate) outside.getBlock()).getRotationAxis(outside) == front().getAxis()) return true;
		}
		return false;
	}

	public int getLength() {
		return length;
	}

	public int getTemperature() {
		return temperature;
	}

	public Status getStatus() {
		return status;
	}

	public ReactorTank getGas() {
		return gas;
	}

	/** Kiln gas that left by the stack because nothing drew it off. */
	public long getVentedMb() {
		return ventedMb;
	}

	public List<Parcel> getParcels() {
		return parcels;
	}

	@Nullable
	private CalcinationRecipe recipeFor(ItemStack stack) {
		if (level == null || stack.isEmpty()) return null;
		ItemStack plenty = stack.copyWithCount(64);
		for (CalcinationRecipe recipe : level.getRecipeManager().getAllRecipesFor(AllRecipeTypes.calcinationType()))
			if (!recipe.requiresCatalyst() && recipe.getAmbientOxygenMb() == 0 && !recipe.getRollableResults().isEmpty()
				&& recipe.matchesCharge(plenty)) return recipe;
		return null;
	}

	private double travel() {
		return Math.abs(getSpeed()) / 16 * TRAVEL_AT_16_RPM;
	}

	@Override
	public void tick() {
		super.tick();
		if (level == null) return;
		if (ticks++ % 10 == 0) measure();
		if (!isHead()) {
			if (!level.isClientSide && !(parcels.isEmpty() && feed.getStackInSlot(0).isEmpty())) spillCharge();
			return;
		}
		if (level.isClientSide) {
			if (status == Status.RUNNING || status == Status.RAW || status == Status.COLD)
				for (Parcel parcel : parcels) parcel.at = Math.min(length, parcel.at + travel());
			return;
		}
		if (ticks % 20 == 0) heat();
		if (ticks % 5 == 0) catchFalling();
		if (rawTicks > 0) rawTicks--;
		Status next = run();
		if (next != status || ticks % 10 == 0) {
			status = next;
			notifyUpdate();
		}
	}

	@Override
	@OnlyIn(Dist.CLIENT)
	public void tickAudio() {
		super.tickAudio();
		if (isHead()) MachineSounds.hearKiln(this);
	}

	private void measure() {
		length = 1;
		while (length < MAX_LENGTH && section(length) != null) length++;
	}

	/** Every burner adds to the heat of the whole tube: five ordinary flames or three superheated reach 900 °C. */
	private void heat() {
		hotSections = 0;
		int target = 0;
		for (int i = 0; i < length; i++) {
			HeatLevel flame = BasinBlockEntity.getHeatLevelOf(level.getBlockState(worldPosition.relative(front(), i).below(2)));
			if (!flame.isAtLeast(HeatLevel.FADING)) continue;
			hotSections |= 1 << i;
			target += flame.isAtLeast(HeatLevel.SEETHING) ? 240 : 120;
		}
		target = target == 0 ? AMBIENT_C : Math.min(MAX_C, 300 + target);
		int gap = target - temperature;
		temperature += Integer.signum(gap) * Math.min(Math.abs(gap), Math.max(5, Math.abs(gap) / 8));
	}

	private Status run() {
		if (length < MIN_LENGTH) return Status.TOO_SHORT;
		if (getSpeed() == 0) return Status.NO_ROTATION;
		if (level.getEntitiesOfClass(ItemEntity.class, dropArea()).size() >= MAX_LOOSE_STACKS) return Status.BLOCKED;
		boolean cold = false;
		for (Parcel parcel : parcels) {
			parcel.at += travel();
			if (parcel.done) continue;
			CalcinationRecipe recipe = recipeFor(parcel.stack);
			if (recipe == null) continue;
			if (temperature < recipe.getMinTempC()) cold = true;
			else if ((hotSections >> (int) parcel.at & 1) != 0 && ++parcel.cooked >= recipe.getProcessingDuration()) calcine(parcel, recipe);
		}
		while (!parcels.isEmpty() && parcels.get(0).at >= length) discharge(parcels.remove(0));
		load();
		if (rawTicks > 0 && !cold) return Status.RAW;
		return parcels.isEmpty() ? Status.EMPTY : cold ? Status.COLD : Status.RUNNING;
	}

	private void load() {
		if (!parcels.isEmpty() && parcels.get(parcels.size() - 1).at < SPACING) return;
		ItemStack waiting = feed.getStackInSlot(0);
		CalcinationRecipe recipe = recipeFor(waiting);
		if (recipe == null) return;
		int batch = recipe.getIngredients().size();
		int take = Math.min(waiting.getCount(), Math.max(PARCEL, batch)) / batch * batch;
		if (take > 0) parcels.add(new Parcel(feed.extractItem(0, take, false)));
	}

	private void calcine(Parcel parcel, CalcinationRecipe recipe) {
		int batches = parcel.stack.getCount() / recipe.getIngredients().size();
		List<ItemStack> goods = new ArrayList<>();
		for (int i = 0; i < batches; i++) {
			for (ItemStack made : recipe.rollResults()) {
				ItemStack same = goods.stream().filter(g -> ItemStack.isSameItemSameTags(g, made)).findFirst().orElse(null);
				if (same != null) same.grow(made.getCount());
				else goods.add(made.copy());
			}
		}
		for (FluidStack made : recipe.getFluidResults()) {
			FluidStack all = made.copy();
			all.setAmount(made.getAmount() * batches);
			int kept = Math.min(all.getAmount(), GAS_CAPACITY - gas.getTotalAmount());
			ventedMb += all.getAmount() - kept;
			all.setAmount(kept);
			if (kept > 0) gas.fill(all, FluidAction.EXECUTE);
		}
		parcel.done = true;
		parcel.stack = goods.isEmpty() ? ItemStack.EMPTY : goods.remove(0);
		parcel.extra.addAll(goods);
	}

	/** Where the charge leaves the mouth, near the bottom of the tube. */
	private Vec3 mouth() {
		return Vec3.atCenterOf(worldPosition).add(Vec3.atLowerCornerOf(front().getNormal()).scale(length - .5 + .3)).add(0, -.9, 0);
	}

	private AABB dropArea() {
		return AABB.ofSize(mouth().add(0, -.6, 0), 1.4, 1.6, 1.4);
	}

	private void discharge(Parcel parcel) {
		if (!parcel.done) rawTicks = 100;
		Vec3 mouth = mouth();
		List<ItemStack> goods = new ArrayList<>(parcel.extra);
		goods.add(0, parcel.stack);
		for (ItemStack stack : goods) {
			if (stack.isEmpty()) continue;
			ItemEntity item = new ItemEntity(level, mouth.x, mouth.y, mouth.z, stack);
			item.setDeltaMovement(Vec3.atLowerCornerOf(front().getNormal()).scale(.03));
			level.addFreshEntity(item);
		}
		if (level instanceof ServerLevel server && temperature > 500)
			server.sendParticles(ParticleTypes.SMALL_FLAME, mouth.x, mouth.y + .1, mouth.z, 3, .15, .05, .15, .01);
	}

	/** Belts may simply end over the feed hood. */
	private void catchFalling() {
		Vec3 along = Vec3.atLowerCornerOf(front().getNormal());
		Vec3 back = Vec3.atCenterOf(worldPosition).add(0, 1.6, 0); // items come to rest on top of the drum
		AABB hood = new AABB(back.add(along.scale(-.5)), back.add(along.scale(1.5))).inflate(.9, 1, .9);
		for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, hood)) {
			ItemStack rest = feed.insertItem(0, item.getItem(), false);
			if (rest.isEmpty()) item.discard();
			else if (rest.getCount() != item.getItem().getCount()) item.setItem(rest);
		}
	}

	/** This section is no longer the feed end: hand what it held to the one that is. */
	private void spillCharge() {
		for (Parcel parcel : parcels) {
			drop(parcel.stack);
			parcel.extra.forEach(this::drop);
		}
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
		spillCharge();
	}

	private final class FeedPort implements IItemHandler {
		@Override public int getSlots() { return 1; }
		@Override public ItemStack getStackInSlot(int slot) { return feed.getStackInSlot(0); }
		@Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) { return feed.insertItem(0, stack, simulate); }
		@Override public ItemStack extractItem(int slot, int amount, boolean simulate) { return ItemStack.EMPTY; }
		@Override public int getSlotLimit(int slot) { return feed.getSlotLimit(0); }
		@Override public boolean isItemValid(int slot, ItemStack stack) { return feed.isItemValid(0, stack); }
	}

	private final class GasPort implements IFluidHandler {
		@Override public int getTanks() { return gas.getTanks(); }
		@Override public FluidStack getFluidInTank(int i) { return gas.getFluidInTank(i); }
		@Override public int getTankCapacity(int i) { return GAS_CAPACITY; }
		@Override public boolean isFluidValid(int i, FluidStack stack) { return false; }
		@Override public int fill(FluidStack stack, FluidAction action) { return 0; }
		@Override public FluidStack drain(FluidStack stack, FluidAction action) { return gas.drain(stack, action); }
		@Override public FluidStack drain(int max, FluidAction action) { return gas.drain(max, action); }
	}

	@Override
	public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
		if (isHead() && (side == null || side.getAxis() != front().getAxis())) {
			if (cap == ForgeCapabilities.ITEM_HANDLER) return feedPort.cast();
			if (cap == ForgeCapabilities.FLUID_HANDLER) return gasPort.cast();
		}
		return super.getCapability(cap, side);
	}

	@Override
	public void invalidate() {
		super.invalidate();
		feedPort.invalidate();
		gasPort.invalidate();
	}

	@Override
	protected AABB createRenderBoundingBox() {
		return new AABB(worldPosition).inflate(MAX_LENGTH + 1, 2, MAX_LENGTH + 1);
	}

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		tag.put("Feed", feed.serializeNBT());
		tag.put("Gas", gas.serializeNBT());
		tag.putInt("Temperature", temperature);
		tag.putInt("HotSections", hotSections);
		tag.putString("Status", status.name());
		tag.putLong("Vented", ventedMb);
		ListTag list = new ListTag();
		for (Parcel parcel : parcels) {
			CompoundTag entry = new CompoundTag();
			entry.put("Stack", parcel.stack.save(new CompoundTag()));
			entry.putDouble("At", parcel.at);
			entry.putInt("Cooked", parcel.cooked);
			entry.putBoolean("Done", parcel.done);
			ListTag extra = new ListTag();
			for (ItemStack stack : parcel.extra) extra.add(stack.save(new CompoundTag()));
			entry.put("Extra", extra);
			list.add(entry);
		}
		tag.put("Parcels", list);
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		feed.deserializeNBT(tag.getCompound("Feed"));
		gas.deserializeNBT(tag.getCompound("Gas"));
		temperature = tag.contains("Temperature") ? tag.getInt("Temperature") : AMBIENT_C;
		hotSections = tag.getInt("HotSections");
		ventedMb = tag.getLong("Vented");
		try {
			status = Status.valueOf(tag.getString("Status"));
		} catch (IllegalArgumentException ignored) {
			status = Status.TOO_SHORT;
		}
		parcels.clear();
		for (Tag t : tag.getList("Parcels", Tag.TAG_COMPOUND)) {
			CompoundTag entry = (CompoundTag) t;
			Parcel parcel = new Parcel(ItemStack.of(entry.getCompound("Stack")));
			parcel.at = entry.getDouble("At");
			parcel.cooked = entry.getInt("Cooked");
			parcel.done = entry.getBoolean("Done");
			for (Tag stack : entry.getList("Extra", Tag.TAG_COMPOUND)) parcel.extra.add(ItemStack.of((CompoundTag) stack));
			parcels.add(parcel);
		}
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
		RotaryKilnBlockEntity head = head();
		tooltip.add(Component.literal(" ").append(Component.translatable("block.chemicaladdon.rotary_kiln")));
		tooltip.add(Component.literal(" ").append(Component.translatable("goggles.chemicaladdon.rotary_kiln."
			+ head.status.name().toLowerCase(Locale.ROOT)))
			.withStyle(head.status == Status.RUNNING ? ChatFormatting.GREEN : ChatFormatting.RED));
		tooltip.add(Component.literal(" ").append(Component.translatable("goggles.chemicaladdon.rotary_kiln.heat",
			head.temperature, Integer.bitCount(head.hotSections), head.length)).withStyle(ChatFormatting.GOLD));
		if (head.gas.getTotalAmount() > 0) tooltip.add(Component.literal(" ").append(Component.translatable("goggles.chemicaladdon.rotary_kiln.gas",
			head.gas.getTotalAmount(), GAS_CAPACITY)).withStyle(ChatFormatting.AQUA));
		super.addToGoggleTooltip(tooltip, isPlayerSneaking);
		return true;
	}
}
