package com.yu1745.chemicaladdon.reactor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import com.simibubi.create.AllRecipeTypes;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.processing.recipe.ProcessingRecipe;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Grinds this mod's crushing recipes by the batch and pours the product out in a steady stream. The
 * ball mill does those that give grains, the rod mill all others.
 */
public class DrumMillBlockEntity extends KineticBlockEntity {

	private static final int BATCH = 8;
	/** items poured out at a time, and ticks between pours at 32 RPM */
	private static final int POUR = 4;
	private static final int POUR_TICKS = 4;
	private static final int MAX_LOOSE_STACKS = 12;

	public enum Status {
		NO_ROTATION, EMPTY, BLOCKED, RUNNING
	}

	protected final ItemStackHandler feed = new ItemStackHandler(1) {
		@Override
		protected void onContentsChanged(int slot) {
			setChanged();
		}

		@Override
		public boolean isItemValid(int slot, ItemStack stack) {
			return recipeFor(stack) != null;
		}
	};
	private final LazyOptional<IItemHandler> feedPort = LazyOptional.of(FeedPort::new);
	protected ItemStack charge = ItemStack.EMPTY;
	private final List<ItemStack> ground = new ArrayList<>();
	protected double progress;
	private double pour;
	private int ticks;
	private Status status = Status.EMPTY;

	public DrumMillBlockEntity(BlockPos pos, BlockState state) {
		this(AllBlockEntities.DRUM_MILL.get(), pos, state);
	}

	protected DrumMillBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	public Direction front() {
		return getBlockState().getValue(LargeDrumBlock.HORIZONTAL_FACING);
	}

	DrumMillBlock mill() {
		return (DrumMillBlock) getBlockState().getBlock();
	}

	public Status getStatus() {
		return status;
	}

	public boolean isWorking() {
		return status == Status.RUNNING;
	}

	@Nullable
	protected ProcessingRecipe<?> recipeFor(ItemStack stack) {
		if (level == null || stack.isEmpty()) return null;
		for (var recipe : level.getRecipeManager().getAllRecipesFor(AllRecipeTypes.CRUSHING.getType())) {
			if (!(recipe instanceof ProcessingRecipe<?> crushing) || !recipe.getId().getNamespace().equals(ChemicalAddon.MODID)
				|| !crushing.getIngredients().get(0).test(stack)) continue;
			boolean grains = ForgeRegistries.ITEMS.getKey(crushing.getRollableResults().get(0).getStack().getItem()).getPath().endsWith("_grain");
			if (grains == mill().isFine()) return crushing;
		}
		return null;
	}

	@Override
	public void tick() {
		super.tick();
		if (level == null || level.isClientSide) return;
		if (++ticks % 5 == 0) catchFalling();
		Status next = run();
		if (next != status || ticks % 20 == 0) {
			status = next;
			notifyUpdate();
		}
	}

	@Override
	@OnlyIn(Dist.CLIENT)
	public void tickAudio() {
		super.tickAudio();
		if (getBlockState().getBlock() instanceof DrumMillBlock) MillSounds.hear(this);
	}

	private Status run() {
		if (getSpeed() == 0) return Status.NO_ROTATION;
		double pace = Math.abs(getSpeed()) / 32;
		if (!ground.isEmpty()) {
			if (level.getEntitiesOfClass(ItemEntity.class, dropArea()).size() >= MAX_LOOSE_STACKS) return Status.BLOCKED;
			for (pour += pace; pour >= POUR_TICKS && !ground.isEmpty(); pour -= POUR_TICKS) pour();
		}
		if (charge.isEmpty()) {
			if (feed.getStackInSlot(0).isEmpty()) return ground.isEmpty() ? Status.EMPTY : Status.RUNNING;
			charge = feed.extractItem(0, BATCH, false);
			progress = 0;
		}
		ProcessingRecipe<?> recipe = recipeFor(charge);
		if (recipe == null) { // the recipe went with a data pack: give the charge back
			ground.add(charge);
			charge = ItemStack.EMPTY;
			return Status.RUNNING;
		}
		// the next batch waits for the last to be poured out
		if ((progress += pace) >= Math.max(1, recipe.getProcessingDuration()) && ground.isEmpty()) {
			for (int i = 0; i < charge.getCount(); i++) for (ItemStack made : results(recipe)) {
				ItemStack same = ground.stream().filter(g -> ItemStack.isSameItemSameTags(g, made)).findFirst().orElse(null);
				if (same != null) same.grow(made.getCount());
				else ground.add(made.copy());
			}
			charge = ItemStack.EMPTY;
		}
		return Status.RUNNING;
	}

	protected List<ItemStack> results(ProcessingRecipe<?> recipe) {
		return recipe.rollResults();
	}

	/** Lang key of the goggle line for a status. */
	protected String statusKey(Status status) {
		return "drum_mill." + status.name().toLowerCase(Locale.ROOT) + (status == Status.EMPTY ? mill().isFine() ? "_ball" : "_rod" : "");
	}

	/** Where the product comes out. */
	protected Vec3 mouth() {
		return Vec3.atCenterOf(worldPosition).add(Vec3.atLowerCornerOf(front().getNormal()).scale(mill().depth() - .5 + .3)).add(0, -.7, 0);
	}

	private AABB dropArea() {
		return AABB.ofSize(mouth().add(0, -.6, 0), 1.4, 1.6, 1.4);
	}

	private void pour() {
		ItemStack from = ground.get(0);
		ItemStack out = from.split(POUR);
		if (from.isEmpty()) ground.remove(0);
		Vec3 mouth = mouth();
		ItemEntity item = new ItemEntity(level, mouth.x, mouth.y, mouth.z, out);
		item.setDeltaMovement(Vec3.atLowerCornerOf(front().getNormal()).scale(.03));
		level.addFreshEntity(item);
		if (level instanceof ServerLevel server)
			server.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, out), mouth.x, mouth.y, mouth.z, 3, .15, .05, .15, .02);
	}

	/** Belts may simply end over the feed end. */
	private void catchFalling() {
		Vec3 along = Vec3.atLowerCornerOf(front().getNormal());
		Vec3 top = Vec3.atCenterOf(worldPosition).add(0, 1.6, 0);
		for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, new AABB(top.add(along.scale(-.5)), top.add(along.scale(1.2))).inflate(.9, 1, .9))) {
			ItemStack rest = feed.insertItem(0, item.getItem(), false);
			if (rest.isEmpty()) item.discard();
			else if (rest.getCount() != item.getItem().getCount()) item.setItem(rest);
		}
	}

	@Override
	public void destroy() {
		super.destroy();
		drop(feed.extractItem(0, 64, false));
		drop(charge);
		ground.forEach(this::drop);
		charge = ItemStack.EMPTY;
		ground.clear();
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

	@Override
	public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
		return cap == ForgeCapabilities.ITEM_HANDLER ? feedPort.cast() : super.getCapability(cap, side);
	}

	@Override
	public void invalidate() {
		super.invalidate();
		feedPort.invalidate();
	}

	@Override
	protected AABB createRenderBoundingBox() {
		return new AABB(worldPosition).inflate(4);
	}

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		tag.put("Feed", feed.serializeNBT());
		tag.put("Charge", charge.save(new CompoundTag()));
		tag.putDouble("Progress", progress);
		tag.putString("Status", status.name());
		ListTag list = new ListTag();
		for (ItemStack stack : ground) {
			CompoundTag entry = stack.save(new CompoundTag());
			entry.putInt("Amount", stack.getCount()); // a batch of grains is more than a byte holds
			list.add(entry);
		}
		tag.put("Ground", list);
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		feed.deserializeNBT(tag.getCompound("Feed"));
		charge = ItemStack.of(tag.getCompound("Charge"));
		progress = tag.getDouble("Progress");
		try {
			status = Status.valueOf(tag.getString("Status"));
		} catch (IllegalArgumentException ignored) {
			status = Status.EMPTY;
		}
		ground.clear();
		for (Tag t : tag.getList("Ground", Tag.TAG_COMPOUND)) {
			CompoundTag entry = ((CompoundTag) t).copy();
			int amount = entry.getInt("Amount");
			entry.putByte("Count", (byte) 1);
			ItemStack stack = ItemStack.of(entry);
			stack.setCount(amount);
			if (!stack.isEmpty()) ground.add(stack);
		}
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
		tooltip.add(Component.literal(" ").append(getBlockState().getBlock().getName()));
		tooltip.add(Component.literal(" ").append(Component.translatable("goggles.chemicaladdon." + statusKey(status)))
			.withStyle(status == Status.RUNNING ? ChatFormatting.GREEN : ChatFormatting.RED));
		ItemStack waiting = feed.getStackInSlot(0);
		if (!waiting.isEmpty()) tooltip.add(Component.literal(" ").append(waiting.getHoverName()).append(" x" + (waiting.getCount() + charge.getCount()))
			.withStyle(ChatFormatting.GRAY));
		super.addToGoggleTooltip(tooltip, isPlayerSneaking);
		return true;
	}
}
