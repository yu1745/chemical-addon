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
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;

/**
 * Burns ores in air: those calcination recipes that take oxygen. A flame underneath lights it; from then
 * on the ore keeps it hot by itself for as long as there is some burning.
 */
public class HearthRoasterBlockEntity extends KineticBlockEntity {

	public static final int GAS_CAPACITY = 16000;
	static final int HEARTHS = 4;
	private static final int AMBIENT_C = 20, KINDLING_C = 650, BURNING_C = 850;
	/** hearths per tick at 16 RPM */
	private static final double TRAVEL_AT_16_RPM = 1 / 60d;
	/** hearths between lumps */
	private static final double SPACING = .5;
	private static final int MAX_LOOSE_STACKS = 12;

	public enum Status {
		NO_ROTATION, EMPTY, COLD, GAS_FULL, BLOCKED, RAW, RUNNING
	}

	public static final class Lump {
		public ItemStack stack;
		/** hearths from the top */
		public double at;
		int cooked;
		public boolean burnt;

		Lump(ItemStack stack) {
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
	private final List<Lump> lumps = new ArrayList<>();
	private final LazyOptional<IItemHandler> feedPort = LazyOptional.of(FeedPort::new);
	private final LazyOptional<IFluidHandler> gasPort = LazyOptional.of(GasPort::new);
	private Status status = Status.EMPTY;
	private int temperature = AMBIENT_C;
	private int rawTicks;
	private int ticks;

	public HearthRoasterBlockEntity(BlockPos pos, BlockState state) {
		super(AllBlockEntities.HEARTH_ROASTER.get(), pos, state);
	}

	public Direction front() {
		return getBlockState().getValue(HearthRoasterBlock.HORIZONTAL_FACING);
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

	public List<Lump> getLumps() {
		return lumps;
	}

	@Nullable
	private CalcinationRecipe recipeFor(ItemStack stack) {
		if (level == null || stack.isEmpty()) return null;
		for (CalcinationRecipe recipe : level.getRecipeManager().getAllRecipesFor(AllRecipeTypes.calcinationType()))
			if (!recipe.requiresCatalyst() && recipe.getAmbientOxygenMb() > 0 && recipe.getIngredients().size() == 1
				&& recipe.matchesCharge(stack)) return recipe;
		return null;
	}

	private boolean moves() {
		return getSpeed() != 0 && (status == Status.RUNNING || status == Status.RAW);
	}

	private double travel() {
		return Math.abs(getSpeed()) / 16 * TRAVEL_AT_16_RPM;
	}

	@Override
	public void tick() {
		super.tick();
		if (level == null) return;
		if (level.isClientSide) {
			if (moves()) for (Lump lump : lumps) lump.at = Math.min(HEARTHS, lump.at + travel());
			if (temperature >= KINDLING_C - 50 && level.random.nextInt(12) == 0)
				level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, worldPosition.getX() + level.random.nextDouble(), worldPosition.getY() + 1.6, worldPosition.getZ() + level.random.nextDouble(), 0, .04, 0);
			return;
		}
		ticks++;
		if (ticks % 5 == 0) catchFalling();
		if (ticks % 20 == 0) heat();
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
		MachineSounds.hearRoaster(this);
	}

	private void heat() {
		int target = BasinBlockEntity.getHeatLevelOf(level.getBlockState(worldPosition.below(HEARTHS))).isAtLeast(HeatLevel.FADING) ? KINDLING_C : AMBIENT_C;
		if (temperature >= 600 && lumps.stream().anyMatch(lump -> lump.cooked > 0 && !lump.burnt)) target = BURNING_C;
		int gap = target - temperature;
		temperature += Integer.signum(gap) * Math.min(Math.abs(gap), Math.max(5, Math.abs(gap) / 8));
	}

	private Status run() {
		if (getSpeed() == 0) return Status.NO_ROTATION;
		if (level.getEntitiesOfClass(ItemEntity.class, landing()).size() >= MAX_LOOSE_STACKS) return Status.BLOCKED;
		// room for what every lump in the furnace may still give off
		int coming = 0;
		for (Lump lump : lumps) if (!lump.burnt) coming += gasOf(recipeFor(lump.stack));
		if (gas.getTotalAmount() + coming > GAS_CAPACITY) return Status.GAS_FULL;
		// ore stays where it is until the furnace is alight
		boolean cold = lumps.stream().filter(lump -> !lump.burnt).map(lump -> recipeFor(lump.stack))
			.anyMatch(recipe -> recipe != null && temperature < recipe.getMinTempC());
		if (cold) return Status.COLD;
		for (Lump lump : lumps) {
			lump.at += travel();
			CalcinationRecipe recipe = lump.burnt ? null : recipeFor(lump.stack);
			if (recipe != null && ++lump.cooked >= recipe.getProcessingDuration()) burn(lump, recipe);
		}
		while (!lumps.isEmpty() && lumps.get(0).at >= HEARTHS) discharge(lumps.remove(0));
		if ((lumps.isEmpty() || lumps.get(lumps.size() - 1).at >= SPACING) && !feed.getStackInSlot(0).isEmpty()) {
			int more = gasOf(recipeFor(feed.getStackInSlot(0)));
			if (gas.getTotalAmount() + coming + more > GAS_CAPACITY) return Status.GAS_FULL;
			lumps.add(new Lump(feed.extractItem(0, 1, false)));
		}
		return rawTicks > 0 ? Status.RAW : lumps.isEmpty() ? Status.EMPTY : Status.RUNNING;
	}

	private static int gasOf(@Nullable CalcinationRecipe recipe) {
		return recipe == null ? 0 : recipe.getFluidResults().stream().mapToInt(FluidStack::getAmount).sum();
	}

	private void burn(Lump lump, CalcinationRecipe recipe) {
		for (FluidStack made : recipe.getFluidResults()) gas.fill(made.copy(), IFluidHandler.FluidAction.EXECUTE);
		List<ItemStack> cinder = recipe.rollResults();
		lump.stack = cinder.isEmpty() ? ItemStack.EMPTY : cinder.get(0).copy();
		lump.burnt = true;
	}

	/** Low at the front, below the last hearth. */
	private Vec3 mouth() {
		return Vec3.atCenterOf(worldPosition).add(Vec3.atLowerCornerOf(front().getNormal()).scale(1.5 + .25)).add(0, .3 - HEARTHS + 1, 0);
	}

	private AABB landing() {
		return AABB.ofSize(mouth().add(0, -.6, 0), 1.4, 1.6, 1.4);
	}

	private void discharge(Lump lump) {
		if (!lump.burnt) rawTicks = 100;
		if (lump.stack.isEmpty()) return;
		Vec3 mouth = mouth();
		ItemEntity item = new ItemEntity(level, mouth.x, mouth.y, mouth.z, lump.stack);
		item.setDeltaMovement(Vec3.atLowerCornerOf(front().getNormal()).scale(.03));
		level.addFreshEntity(item);
	}

	private void catchFalling() {
		AABB top = new AABB(worldPosition).inflate(1, 0, 1).move(0, .9, 0);
		for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, top)) {
			ItemStack rest = feed.insertItem(0, item.getItem(), false);
			if (rest.isEmpty()) item.discard();
			else if (rest.getCount() != item.getItem().getCount()) item.setItem(rest);
		}
	}

	@Override
	public void destroy() {
		super.destroy();
		lumps.forEach(lump -> drop(lump.stack));
		lumps.clear();
		drop(feed.extractItem(0, 64, false));
	}

	private void drop(ItemStack stack) {
		net.minecraft.world.Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), stack);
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
		@Override public int getTanks() { return Math.max(1, gas.getTanks()); }
		@Override public FluidStack getFluidInTank(int i) { return i < gas.getTanks() ? gas.getFluidInTank(i) : FluidStack.EMPTY; }
		@Override public int getTankCapacity(int i) { return GAS_CAPACITY; }
		@Override public boolean isFluidValid(int i, FluidStack stack) { return false; }
		@Override public int fill(FluidStack stack, FluidAction action) { return 0; }
		@Override public FluidStack drain(FluidStack stack, FluidAction action) { return gas.drain(stack, action); }
		@Override public FluidStack drain(int max, FluidAction action) { return gas.drain(max, action); }
	}

	@Override
	public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
		if (cap == ForgeCapabilities.ITEM_HANDLER) return feedPort.cast();
		if (cap == ForgeCapabilities.FLUID_HANDLER) return gasPort.cast();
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
		return new AABB(worldPosition).inflate(2, 1, 2).expandTowards(0, -HEARTHS, 0);
	}

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		tag.put("Feed", feed.serializeNBT());
		tag.put("Gas", gas.serializeNBT());
		tag.putInt("Temperature", temperature);
		tag.putString("Status", status.name());
		ListTag list = new ListTag();
		for (Lump lump : lumps) {
			CompoundTag entry = lump.stack.save(new CompoundTag());
			entry.putDouble("At", lump.at);
			entry.putInt("Cooked", lump.cooked);
			entry.putBoolean("Burnt", lump.burnt);
			list.add(entry);
		}
		tag.put("Lumps", list);
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		feed.deserializeNBT(tag.getCompound("Feed"));
		gas.deserializeNBT(tag.getCompound("Gas"));
		temperature = tag.contains("Temperature") ? tag.getInt("Temperature") : AMBIENT_C;
		try {
			status = Status.valueOf(tag.getString("Status"));
		} catch (IllegalArgumentException ignored) {
			status = Status.EMPTY;
		}
		lumps.clear();
		for (Tag t : tag.getList("Lumps", Tag.TAG_COMPOUND)) {
			CompoundTag entry = (CompoundTag) t;
			Lump lump = new Lump(ItemStack.of(entry));
			lump.at = entry.getDouble("At");
			lump.cooked = entry.getInt("Cooked");
			lump.burnt = entry.getBoolean("Burnt");
			lumps.add(lump);
		}
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
		tooltip.add(Component.literal(" ").append(getBlockState().getBlock().getName()));
		tooltip.add(Component.literal(" ").append(Component.translatable("goggles.chemicaladdon.hearth_roaster." + status.name().toLowerCase(Locale.ROOT)))
			.withStyle(status == Status.RUNNING ? ChatFormatting.GREEN : ChatFormatting.RED));
		tooltip.add(Component.literal(" ").append(Component.translatable("goggles.chemicaladdon.hearth_roaster.heat", temperature)).withStyle(ChatFormatting.GOLD));
		if (gas.getTotalAmount() > 0) tooltip.add(Component.literal(" ").append(gas.getFluidInTank(0).getDisplayName())
			.append(" " + gas.getTotalAmount() + " / " + GAS_CAPACITY + " mB").withStyle(ChatFormatting.AQUA));
		super.addToGoggleTooltip(tooltip, isPlayerSneaking);
		return true;
	}
}
