package com.yu1745.chemicaladdon.reactor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock.HeatLevel;
import com.yu1745.chemicaladdon.fluid.Mixture;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;
import com.yu1745.chemicaladdon.registry.AllItems;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

/** Dries caustic liquor into flakes; brine left over from the cell comes off as salt grains beside them. */
public class DrumFlakerBlockEntity extends KineticBlockEntity {

	public static final int TANK_CAPACITY = 4000;
	private static final int STEP_TICKS = 10;
	/** mB of liquor dried per step at 64 RPM over an ordinary flame; superheat doubles it */
	private static final double MB_PER_STEP_AT_64_RPM = 20;
	/** share of solutes other than caustic soda and salt above which the film will not come off the drum */
	private static final double MAX_IMPURITY = 0.02;
	/** loose item stacks in front of the blade at which the drum waits */
	private static final int MAX_LOOSE_STACKS = 12;
	/** neighbouring troughs level out only past this difference: mixing liquors costs a native solve */
	private static final int LEVEL_DIFFERENCE_MB = 500;

	public enum Status {
		EMPTY, NO_ROTATION, NO_HEAT, IMPURE, NOT_CAUSTIC, BLOCKED, RUNNING
	}

	private final ReactorTank tank = new ReactorTank(TANK_CAPACITY, this::setChanged);
	private final LazyOptional<IFluidHandler> feed = LazyOptional.of(FeedPort::new);
	private Status status = Status.EMPTY;
	private int ticks;
	private double budgetMb;
	/** dried but not yet a whole grain (mol) */
	private double causticMol;
	private double saltMol;

	public DrumFlakerBlockEntity(BlockPos pos, BlockState state) {
		super(AllBlockEntities.DRUM_FLAKER.get(), pos, state);
	}

	public ReactorTank getTank() {
		return tank;
	}

	public Status getStatus() {
		return status;
	}

	public Direction front() {
		return getBlockState().getValue(DrumFlakerBlock.HORIZONTAL_FACING);
	}

	/** Liquor goes in at the back only, and nothing is drawn from the trough. */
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

	private FluidStack liquor() {
		return tank.getFluids().stream().filter(Mixture::isMixture).findFirst().orElse(FluidStack.EMPTY);
	}

	@Override
	public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
		if (cap == ForgeCapabilities.FLUID_HANDLER && (side == null || side == front().getOpposite())) return feed.cast();
		return super.getCapability(cap, side);
	}

	@Override
	public void invalidate() {
		super.invalidate();
		feed.invalidate();
	}

	@Override
	public void tick() {
		super.tick();
		if (level == null || level.isClientSide || ++ticks % STEP_TICKS != 0) return;
		shareWithNextDrum();
		int before = tank.getTotalAmount();
		Status next = step();
		if (next != status || before != tank.getTotalAmount() || ticks % 40 == 0) {
			status = next;
			notifyUpdate();
		}
	}

	private Status step() {
		FluidStack liquor = liquor();
		if (liquor.isEmpty()) return Status.EMPTY;
		if (getSpeed() == 0) return Status.NO_ROTATION;
		HeatLevel heat = BasinBlockEntity.getHeatLevelOf(level.getBlockState(worldPosition.below()));
		if (!heat.isAtLeast(HeatLevel.FADING)) return Status.NO_HEAT;
		Map<String, Double> perMb = solutesPerMb(liquor);
		double sodium = perMb.getOrDefault("Na", 0d), chloride = perMb.getOrDefault("Cl", 0d);
		double all = perMb.values().stream().mapToDouble(Double::doubleValue).sum();
		if (all - sodium - chloride > MAX_IMPURITY * all) return Status.IMPURE;
		if (sodium - chloride < 0.05 * sodium || sodium <= 0) return Status.NOT_CAUSTIC;
		if (level.getEntitiesOfClass(ItemEntity.class, dropArea()).size() >= MAX_LOOSE_STACKS) return Status.BLOCKED;

		budgetMb += Math.abs(getSpeed()) / 64 * MB_PER_STEP_AT_64_RPM * (heat.isAtLeast(HeatLevel.SEETHING) ? 2 : 1);
		int dried = Math.min((int) budgetMb, liquor.getAmount());
		budgetMb -= (int) budgetMb;
		if (dried <= 0) return Status.RUNNING;
		FluidStack request = liquor.copy();
		request.setAmount(dried);
		dried = tank.drain(request, FluidAction.EXECUTE).getAmount();
		saltMol += dried * chloride;
		causticMol += dried * (sodium - chloride);
		causticMol -= peel(AllItems.CAUSTIC_SODA_GRAIN.get(), causticMol);
		saltMol -= peel(AllItems.ROCK_SALT_GRAIN.get(), saltMol);
		if (level instanceof ServerLevel server) {
			server.sendParticles(ParticleTypes.CLOUD, worldPosition.getX() + .5, worldPosition.getY() + 1.45,
				worldPosition.getZ() + .5, 2, .3, .05, .3, .01);
		}
		return Status.RUNNING;
	}

	/** Mol of every dissolved element per mB of liquor, water's own H and O left out; solids count as impurity. */
	private static Map<String, Double> solutesPerMb(FluidStack liquor) {
		Map<String, Double> out = new HashMap<>();
		var state = Mixture.engineSolution(liquor);
		if (state == null) return out;
		state.elementTotals().forEach((element, mol) -> out.put(element, mol / state.referenceMb()));
		for (var solid : state.solids()) out.merge("solid", solid.mol() / state.referenceMb(), Double::sum);
		return out;
	}

	private AABB dropArea() {
		return new AABB(worldPosition.relative(front())).inflate(.2, 0, .2).expandTowards(0, -1, 0);
	}

	/** Drop whole grains off the blade. @return mol dropped */
	private double peel(Item item, double mol) {
		int grains = (int) Math.floor(mol * MaterialUnits.GRAINS_PER_ITEM + 1e-9);
		if (grains <= 0) return 0;
		Direction front = front();
		double along = (level.random.nextDouble() - .5) * .7;
		double x = worldPosition.getX() + .5 + front.getStepX() * .8 + front.getStepZ() * along;
		double y = worldPosition.getY() + .95;
		double z = worldPosition.getZ() + .5 + front.getStepZ() * .8 + front.getStepX() * along;
		for (int left = grains; left > 0; left -= 64) {
			ItemEntity flakes = new ItemEntity(level, x, y, z, new ItemStack(item, Math.min(64, left)));
			flakes.setDeltaMovement(front.getStepX() * .03, 0, front.getStepZ() * .03);
			level.addFreshEntity(flakes);
		}
		if (level instanceof ServerLevel server) {
			server.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(item)), x, y, z, 6, .2, .05, .2, .03);
		}
		return grains / (double) MaterialUnits.GRAINS_PER_ITEM;
	}

	/** Troughs of drums in a row connect, so one pipe feeds them all. */
	private void shareWithNextDrum() {
		for (Direction side : new Direction[] {front().getClockWise(), front().getCounterClockWise()}) {
			if (!(level.getBlockEntity(worldPosition.relative(side)) instanceof DrumFlakerBlockEntity other)
				|| other.front() != front()) continue;
			int difference = tank.getTotalAmount() - other.tank.getTotalAmount();
			if (difference < LEVEL_DIFFERENCE_MB) continue;
			FluidStack request = liquor().copy();
			if (request.isEmpty()) return;
			request.setAmount(difference / 2);
			request.setAmount(other.tank.fill(request, FluidAction.SIMULATE));
			if (!request.isEmpty()) other.tank.fill(tank.drain(request, FluidAction.EXECUTE), FluidAction.EXECUTE);
		}
	}

	@Override
	protected AABB createRenderBoundingBox() {
		return new AABB(worldPosition).inflate(1);
	}

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		tag.put("Trough", tank.serializeNBT());
		tag.putString("Status", status.name());
		tag.putDouble("CausticMol", causticMol);
		tag.putDouble("SaltMol", saltMol);
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		tank.deserializeNBT(tag.getCompound("Trough"));
		causticMol = tag.getDouble("CausticMol");
		saltMol = tag.getDouble("SaltMol");
		try {
			status = Status.valueOf(tag.getString("Status"));
		} catch (IllegalArgumentException ignored) {
			status = Status.EMPTY;
		}
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
		tooltip.add(Component.literal(" ").append(Component.translatable("block.chemicaladdon.drum_flaker")));
		tooltip.add(Component.literal(" ").append(Component.translatable("goggles.chemicaladdon.drum_flaker."
			+ status.name().toLowerCase(java.util.Locale.ROOT)))
			.withStyle(status == Status.RUNNING ? ChatFormatting.GREEN : ChatFormatting.RED));
		FluidStack liquor = liquor();
		if (!liquor.isEmpty()) {
			tooltip.add(Component.literal(" ").append(liquor.getDisplayName())
				.append(" " + liquor.getAmount() + " / " + TANK_CAPACITY + " mB").withStyle(ChatFormatting.AQUA));
		}
		super.addToGoggleTooltip(tooltip, isPlayerSneaking);
		return true;
	}
}
