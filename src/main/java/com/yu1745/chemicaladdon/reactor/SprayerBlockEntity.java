package com.yu1745.chemicaladdon.reactor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.annotation.Nullable;

import com.simibubi.create.content.fluids.FluidFX;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.belt.behaviour.BeltProcessingBehaviour;
import com.simibubi.create.content.kinetics.belt.behaviour.BeltProcessingBehaviour.ProcessingResult;
import com.simibubi.create.content.kinetics.belt.behaviour.TransportedItemStackHandlerBehaviour;
import com.simibubi.create.content.kinetics.belt.behaviour.TransportedItemStackHandlerBehaviour.TransportedResult;
import com.simibubi.create.content.kinetics.belt.transport.TransportedItemStack;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.yu1745.chemicaladdon.fluid.Mixture;
import com.yu1745.chemicaladdon.item.BleachItem;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

/**
 * Bleach (active chlorine) takes the dye out of dyed blocks, acid takes the patina off copper.
 * Calcium chloride, the waste of the soda works, keeps the ground around free of snow and ice.
 * What it uses is set by the chemistry in the tank, not by a recipe choice; the spent liquor drains away.
 */
public class SprayerBlockEntity extends KineticBlockEntity {

	/** nozzles along each arm, as modelled in sprayer_arms.json */
	private static final double[] NOZZLE_RADIUS = {.3, .5875, .8, .878};
	private static final double[] NOZZLE_Y = {-.066, -.097, -.128, -.195};
	public static final int TANK_CAPACITY = 2000;
	/** mol of active chlorine or free acid each item uses up */
	private static final double MOL_PER_ITEM = 0.02;
	/** weakest liquor that still works (mol per bucket) */
	private static final double MIN_MOL_PER_BUCKET = 0.05;

	/** calcium chloride each melted block uses up, and the weakest brine that melts (mol per bucket) */
	private static final double MOL_PER_MELT = 0.05, MIN_DEICER = 0.3;
	/** blocks out and down that are kept clear */
	private static final int THAW_RADIUS = 4, THAW_DEPTH = 6;

	public enum Status {
		EMPTY, NO_ROTATION, WEAK, READY, SPRAYING
	}

	private final ReactorTank tank = new ReactorTank(TANK_CAPACITY, this::setChanged);
	private final LazyOptional<IFluidHandler> feed = LazyOptional.of(FeedPort::new);
	private int processingTicks = -1;
	/** ticks the spray stays visible */
	private int spraying;

	public SprayerBlockEntity(BlockPos pos, BlockState state) {
		super(AllBlockEntities.SPRAYER.get(), pos, state);
	}

	@Override
	public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
		super.addBehaviours(behaviours);
		behaviours.add(new BeltProcessingBehaviour(this).whenItemEnters((item, belt) ->
			!wants(item.stack) || belt.blockEntity.isVirtual() ? ProcessingResult.PASS : ProcessingResult.HOLD)
			.whileItemHeld(this::spray));
	}

	public ReactorTank getTank() {
		return tank;
	}

	private FluidStack liquor() {
		return tank.getFluids().stream().filter(Mixture::isMixture).findFirst().orElse(FluidStack.EMPTY);
	}

	private enum Reagent { BLEACH, ACID }

	@Nullable
	private static Reagent needed(ItemStack stack) {
		if (!(stack.getItem() instanceof BlockItem item)) return null;
		return BleachItem.bleached(item.getBlock()) != null ? Reagent.BLEACH
			: item.getBlock() instanceof WeatheringCopper && WeatheringCopper.getFirst(item.getBlock()) != item.getBlock() ? Reagent.ACID : null;
	}

	/** Work for this machine. A machine holding the other reagent lets the item by instead of jamming the belt. */
	private boolean wants(ItemStack stack) {
		Reagent reagent = needed(stack);
		return reagent != null && strength(liquor(), reagent == Reagent.BLEACH ? Reagent.ACID : Reagent.BLEACH) * 1000 < MIN_MOL_PER_BUCKET
			|| reagent != null && strength(liquor(), reagent) * 1000 >= MIN_MOL_PER_BUCKET;
	}

	private static ItemStack treated(ItemStack stack, Reagent reagent, int count) {
		Block block = ((BlockItem) stack.getItem()).getBlock();
		return new ItemStack(reagent == Reagent.BLEACH ? BleachItem.bleached(block) : WeatheringCopper.getFirst(block), count);
	}

	/** Mol of the reagent in one mB of the liquor. */
	private static double strength(FluidStack liquor, Reagent reagent) {
		var state = liquor.isEmpty() ? null : Mixture.engineSolution(liquor);
		if (state == null) return 0;
		Map<String, Double> mol = state.elementTotals();
		double active = mol.getOrDefault("Hyp", 0d);
		// free acid by charge balance: strong anions the metals do not account for
		double amount = reagent == Reagent.BLEACH ? active
			: mol.getOrDefault("Cl", 0d) + 2 * mol.getOrDefault("S", 0d) + active - mol.getOrDefault("Na", 0d)
				- mol.getOrDefault("K", 0d) - 2 * mol.getOrDefault("Ca", 0d) - 2 * mol.getOrDefault("Mg", 0d);
		return Math.max(0, amount) / state.referenceMb();
	}

	/** Mol of calcium chloride in one mB of the liquor. */
	private static double deicer(FluidStack liquor) {
		var state = liquor.isEmpty() ? null : Mixture.engineSolution(liquor);
		if (state == null) return 0;
		Map<String, Double> mol = state.elementTotals();
		return Math.min(mol.getOrDefault("Ca", 0d), mol.getOrDefault("Cl", 0d) / 2) / state.referenceMb();
	}

	/** Melts the uppermost snow and ice in reach, a few blocks a second; snow blocks and packed ice are left as built. */
	private void thaw() {
		double strength = deicer(liquor());
		if (getSpeed() == 0 || strength * 1000 < MIN_DEICER) return;
		int left = Mth.clamp((int) (Math.abs(getSpeed()) / 32), 1, 8), side = 2 * THAW_RADIUS + 1, start = level.random.nextInt(side * side);
		boolean melted = false;
		for (int n = 0; n < side * side && left > 0; n++) {
			int cell = (start + n) % (side * side), dx = cell % side - THAW_RADIUS, dz = cell / side - THAW_RADIUS;
			if (dx * dx + dz * dz > THAW_RADIUS * THAW_RADIUS + 1) continue;
			BlockPos at = worldPosition.offset(dx, -1, dz);
			for (int down = 1; down < THAW_DEPTH && level.isEmptyBlock(at); down++) at = at.below();
			BlockState found = level.getBlockState(at);
			boolean ice = found.is(Blocks.ICE) || found.is(Blocks.FROSTED_ICE);
			if (!ice && !found.is(Blocks.SNOW)) continue;
			int mb = (int) Math.ceil(MOL_PER_MELT / strength);
			FluidStack used = liquor().copy();
			if (used.getAmount() < mb) break;
			used.setAmount(mb);
			tank.drain(used, FluidAction.EXECUTE);
			level.setBlockAndUpdate(at, ice ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState());
			melted = true;
			left--;
		}
		if (!melted) return;
		if (spraying == 0) level.playSound(null, worldPosition, SoundEvents.WEATHER_RAIN, SoundSource.BLOCKS, .5f, 1.4f);
		spraying = 25;
	}

	private ProcessingResult spray(TransportedItemStack item, TransportedItemStackHandlerBehaviour belt) {
		Reagent reagent = needed(item.stack);
		if (!wants(item.stack)) return ProcessingResult.PASS;
		FluidStack liquor = liquor();
		double strength = strength(liquor, reagent);
		int affordable = (int) Math.min(item.stack.getCount(), liquor.getAmount() * strength / MOL_PER_ITEM + 1e-6);
		if (getSpeed() == 0 || strength * 1000 < MIN_MOL_PER_BUCKET || affordable <= 0) {
			processingTicks = -1;
			return ProcessingResult.HOLD;
		}
		if (processingTicks < 0) {
			processingTicks = Mth.clamp((int) (20 * 64 / Math.abs(getSpeed())), 5, 80);
			spraying = processingTicks + 5;
			level.playSound(null, worldPosition, SoundEvents.WEATHER_RAIN, SoundSource.BLOCKS, .5f, 1.4f);
			sendData();
		}
		if (processingTicks > 0) return ProcessingResult.HOLD;
		processingTicks = -1;
		FluidStack used = liquor.copy();
		used.setAmount(Math.min(liquor.getAmount(), (int) Math.ceil(affordable * MOL_PER_ITEM / strength)));
		tank.drain(used, FluidAction.EXECUTE);
		List<TransportedItemStack> out = new ArrayList<>();
		TransportedItemStack done = item.copy();
		done.stack = treated(item.stack, reagent, affordable);
		done.clearFanProcessingData();
		out.add(done);
		TransportedItemStack rest = null;
		if (affordable < item.stack.getCount()) {
			rest = item.copy();
			rest.stack.shrink(affordable);
		}
		belt.handleProcessingOnItem(item, TransportedResult.convertToAndLeaveHeld(out, rest));
		sendData();
		return ProcessingResult.HOLD;
	}

	@Override
	public void tick() {
		super.tick();
		if (processingTicks > 0) processingTicks--;
		if (spraying > 0) spraying--;
		if (level == null) return;
		if (!level.isClientSide) {
			if (level.getGameTime() % 20 == 0) {
				thaw();
				sendData();
			}
			return;
		}
		FluidStack liquor = liquor();
		if (spraying <= 0 || liquor.isEmpty()) return;
		var drop = FluidFX.getFluidParticle(liquor);
		float angle = SprayerRenderer.armAngle(this);
		double swing = .05 * Math.signum(getSpeed());
		for (int arm = 0; arm < 4; arm++) for (int i = 0; i < NOZZLE_RADIUS.length; i++) {
			double a = angle + arm * Math.PI / 2, r = NOZZLE_RADIUS[i];
			level.addParticle(drop, worldPosition.getX() + .5 + Math.cos(a) * r, worldPosition.getY() + NOZZLE_Y[i],
				worldPosition.getZ() + .5 + Math.sin(a) * r, -Math.sin(a) * swing, -.25, Math.cos(a) * swing);
		}
	}

	public Status getStatus() {
		FluidStack liquor = liquor();
		return liquor.isEmpty() ? Status.EMPTY : getSpeed() == 0 ? Status.NO_ROTATION
			: Math.max(strength(liquor, Reagent.BLEACH), strength(liquor, Reagent.ACID)) * 1000 < MIN_MOL_PER_BUCKET
				&& deicer(liquor) * 1000 < MIN_DEICER ? Status.WEAK
			: spraying > 0 ? Status.SPRAYING : Status.READY;
	}

	/** Liquor goes in at the top and the two sides without a shaft. */
	private final class FeedPort implements IFluidHandler {
		@Override public int getTanks() { return 1; }
		@Override public FluidStack getFluidInTank(int i) { return liquor().copy(); }
		@Override public int getTankCapacity(int i) { return TANK_CAPACITY; }
		@Override public boolean isFluidValid(int i, FluidStack stack) { return Mixture.isMixture(stack); }
		@Override public int fill(FluidStack stack, FluidAction action) {
			return Mixture.isMixture(stack) ? tank.fill(stack, action) : 0;
		}
		@Override public FluidStack drain(FluidStack stack, FluidAction action) { return FluidStack.EMPTY; }
		@Override public FluidStack drain(int max, FluidAction action) { return FluidStack.EMPTY; }
	}

	@Override
	public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
		if (cap == ForgeCapabilities.FLUID_HANDLER && side != Direction.DOWN
			&& (side == null || side.getAxis() != getBlockState().getValue(SprayerBlock.HORIZONTAL_AXIS))) return feed.cast();
		return super.getCapability(cap, side);
	}

	@Override
	public void invalidate() {
		super.invalidate();
		feed.invalidate();
	}

	@Override
	protected AABB createRenderBoundingBox() {
		return new AABB(worldPosition).inflate(1);
	}

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		tag.put("Tank", tank.serializeNBT());
		tag.putInt("Spraying", spraying);
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		tank.deserializeNBT(tag.getCompound("Tank"));
		spraying = tag.getInt("Spraying");
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
		Status status = getStatus();
		tooltip.add(Component.literal(" ").append(Component.translatable("block.chemicaladdon.sprayer")));
		tooltip.add(Component.literal(" ").append(Component.translatable("goggles.chemicaladdon.sprayer."
			+ status.name().toLowerCase(Locale.ROOT)))
			.withStyle(status == Status.READY || status == Status.SPRAYING ? ChatFormatting.GREEN : ChatFormatting.RED));
		FluidStack liquor = liquor();
		if (!liquor.isEmpty()) {
			tooltip.add(Component.literal(" ").append(liquor.getDisplayName())
				.append(" " + liquor.getAmount() + " / " + TANK_CAPACITY + " mB").withStyle(ChatFormatting.AQUA));
			for (Reagent reagent : Reagent.values()) {
				int items = (int) (strength(liquor, reagent) * liquor.getAmount() / MOL_PER_ITEM);
				if (items > 0) tooltip.add(Component.literal(" ").append(Component.translatable(
					"goggles.chemicaladdon.sprayer." + reagent.name().toLowerCase(Locale.ROOT), items)).withStyle(ChatFormatting.GOLD));
			}
			if (deicer(liquor) * 1000 >= MIN_DEICER) tooltip.add(Component.literal(" ").append(Component.translatable(
				"goggles.chemicaladdon.sprayer.deicer", (int) (deicer(liquor) * liquor.getAmount() / MOL_PER_MELT))).withStyle(ChatFormatting.GOLD));
		}
		super.addToGoggleTooltip(tooltip, isPlayerSneaking);
		return true;
	}
}
