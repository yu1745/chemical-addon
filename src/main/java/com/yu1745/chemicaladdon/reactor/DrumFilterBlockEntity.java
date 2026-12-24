package com.yu1745.chemicaladdon.reactor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.annotation.Nullable;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.composition.parity.Kernel;
import com.yu1745.chemicaladdon.composition.parity.KernelSolutionState;
import com.yu1745.chemicaladdon.fluid.Mixture;
import com.yu1745.chemicaladdon.fluid.SolidColors;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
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
import net.minecraftforge.fluids.capability.templates.FluidTank;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Takes the crystals out of a slurry without a pause: washed on the drum they come off as clean grains,
 * and mother liquor and wash water leave together as filtrate, one batch of fixed composition at a time.
 */
public class DrumFilterBlockEntity extends KineticBlockEntity {

	public static final int TROUGH_CAPACITY = 8000, WASH_CAPACITY = 4000;
	private static final int BATCH_MB = 1000;
	/** ticks for a batch at 32 RPM */
	private static final int BATCH_TICKS = 100;
	private static final int WASH_MB_PER_MOL = 100;
	/** a trough holding less than a batch is worked off once nothing has come in for so long */
	private static final int LAST_DROPS_TICKS = 100;
	private static final int POUR_TICKS = 4;
	private static final int MAX_LOOSE_STACKS = 24;
	/** turns of the shaft to one of the drum */
	static final float GEARING = 4;
	static final int SEGMENTS = 16;

	public enum Status {
		EMPTY, NO_ROTATION, NO_WASH, FILTRATE_FULL, BLOCKED, RUNNING
	}

	private final ReactorTank trough = new ReactorTank(TROUGH_CAPACITY, this::setChanged);
	private final FluidTank wash = new FluidTank(WASH_CAPACITY, stack -> stack.getFluid() == Fluids.WATER) {
		@Override
		protected void onContentsChanged() {
			setChanged();
		}
	};
	/** waiting at the outlet, and the one the drum is sucking through */
	private FluidStack filtrate = FluidStack.EMPTY, next = FluidStack.EMPTY;
	/** crystals of the batch on the drum still to come off in this batch, and peeled off but not yet a whole grain (mol) */
	private final Map<String, Double> onDrum = new LinkedHashMap<>(), peeled = new LinkedHashMap<>();
	private double progress;
	private int ticks;
	private int still;
	private int lastAmount;
	private Status status = Status.EMPTY;
	private final LazyOptional<IFluidHandler> port = LazyOptional.of(Port::new);

	/** client: how much cake each strip of the drum carries, 0 to 1, and the drum's turn in degrees */
	final float[] cake = new float[SEGMENTS];
	float turn, lastTurn;
	int cakeColor = -1;

	public DrumFilterBlockEntity(BlockPos pos, BlockState state) {
		super(AllBlockEntities.DRUM_FILTER.get(), pos, state);
	}

	public Direction front() {
		return getBlockState().getValue(DrumFilterBlock.HORIZONTAL_FACING);
	}

	public Status getStatus() {
		return status;
	}

	public ReactorTank getTrough() {
		return trough;
	}

	public FluidStack getFiltrate() {
		return filtrate;
	}

	private FluidStack slurry() {
		return trough.getFluids().stream().filter(Mixture::isMixture).findFirst().orElse(FluidStack.EMPTY);
	}

	@Override
	public void tick() {
		super.tick();
		if (level == null) return;
		if (level.isClientSide) {
			turnDrum();
			return;
		}
		Status now = run();
		if (++ticks % 20 == 0 || now != status) {
			status = now;
			notifyUpdate();
		}
	}

	@Override
	@OnlyIn(Dist.CLIENT)
	public void tickAudio() {
		super.tickAudio();
		MachineSounds.hearFilter(this);
	}

	private Status run() {
		int amount = trough.getTotalAmount();
		still = amount == lastAmount ? still + 1 : 0;
		lastAmount = amount;
		if (getSpeed() == 0) return Status.NO_ROTATION;
		if (next.isEmpty()) {
			if (amount < BATCH_MB && (amount == 0 || still < LAST_DROPS_TICKS)) return amount == 0 ? Status.EMPTY : status;
			if (!takeUp()) return Status.NO_WASH;
		}
		if (level.getEntitiesOfClass(ItemEntity.class, landing()).size() >= MAX_LOOSE_STACKS) return Status.BLOCKED;
		if (progress < 1) {
			double step = Math.min(1 - progress, Math.abs(getSpeed()) / 32 / BATCH_TICKS);
			progress += step;
			onDrum.forEach((solid, mol) -> peeled.merge(solid, mol * step, Double::sum));
			if (progress > 1 - 1e-9) progress = 1;
			if (ticks % POUR_TICKS == 0 || progress == 1) peel();
		}
		if (progress < 1) return Status.RUNNING;
		if (!filtrate.isEmpty()) return Status.FILTRATE_FULL;
		filtrate = next;
		next = FluidStack.EMPTY;
		onDrum.clear();
		return Status.RUNNING;
	}

	/** Suck a batch onto the drum: its crystals, and its liquor together with the wash water. */
	private boolean takeUp() {
		FluidStack request = slurry().copy();
		request.setAmount(Math.min(BATCH_MB, request.getAmount()));
		KernelSolutionState state = Mixture.engineSolution(trough.drain(request, FluidAction.SIMULATE));
		if (state == null) return true;
		int amount = request.getAmount();
		double share = (double) amount / state.referenceMb();
		Map<String, Double> crystals = new LinkedHashMap<>();
		List<KernelSolutionState.SolidPhase> passing = new java.util.ArrayList<>();
		for (var solid : state.solids()) {
			if (item(solid.speciesId()) != Items.AIR) crystals.merge(solid.speciesId(), solid.mol() * share, Double::sum);
			else passing.add(new KernelSolutionState.SolidPhase(solid.speciesId(), solid.mol() * share, solid.location()));
		}
		int rinse = (int) Math.ceil(WASH_MB_PER_MOL * crystals.values().stream().mapToDouble(Double::doubleValue).sum());
		if (wash.getFluidAmount() < rinse) return false;
		FluidStack through = new FluidStack(Mixture.fluid(), amount + rinse);
		try {
			var q = Kernel.get();
			synchronized (q) {
				KernelSolutionState liquor = state.scale(q, amount).withSolids(passing);
				if (rinse > 0) liquor = KernelSolutionState.merge(q, List.of(liquor,
					KernelSolutionState.fromDeclaredFeed(q, rinse / 1000d, Map.of(), rinse)));
				Mixture.setEngineSolution(through, liquor);
			}
		} catch (RuntimeException ex) {
			ChemicalAddon.LOGGER.warn("Drum filter could not mix liquor and wash water: {}", ex.getMessage());
			return true;
		}
		trough.drain(request, FluidAction.EXECUTE);
		wash.drain(rinse, FluidAction.EXECUTE);
		next = through;
		onDrum.clear();
		onDrum.putAll(crystals);
		progress = 0;
		return true;
	}

	/** Grains of a solid, or the lump of one that has none. */
	private static Item item(String species) {
		ResourceLocation id = ResourceLocation.tryParse(species);
		if (id == null) return Items.AIR;
		Item grain = ForgeRegistries.ITEMS.getValue(new ResourceLocation(id.getNamespace(), id.getPath() + "_grain"));
		return grain != null && grain != Items.AIR ? grain : ForgeRegistries.ITEMS.getValue(id);
	}

	private void peel() {
		for (var solid : peeled.entrySet()) {
			Item item = item(solid.getKey());
			int perMol = ForgeRegistries.ITEMS.getKey(item).getPath().endsWith("_grain") ? MaterialUnits.GRAINS_PER_ITEM : 1;
			int count = (int) Math.floor(solid.getValue() * perMol + 1e-6);
			solid.setValue(Math.max(0, solid.getValue() - count / (double) perMol));
			for (; count > 0; count -= 64) drop(new ItemStack(item, Math.min(64, count)));
		}
	}

	/** Somewhere along the blade, two blocks wide. */
	private void drop(ItemStack stack) {
		Direction front = front(), side = front.getClockWise();
		Vec3 at = Vec3.atCenterOf(worldPosition).add(Vec3.atLowerCornerOf(front.getNormal()).scale(2.5 + .25))
			.add(Vec3.atLowerCornerOf(side.getNormal()).scale((level.random.nextDouble() - .5) * 1.7)).add(0, -.35, 0);
		ItemEntity flakes = new ItemEntity(level, at.x, at.y, at.z, stack);
		flakes.setDeltaMovement(Vec3.atLowerCornerOf(front.getNormal()).scale(.03));
		level.addFreshEntity(flakes);
		if (level instanceof ServerLevel server)
			server.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, stack), at.x, at.y + .3, at.z, 4, .2, .1, .2, .02);
	}

	private AABB landing() {
		return new AABB(worldPosition.relative(front(), 3)).inflate(1, 0, 1).expandTowards(0, -1.5, 0);
	}

	// client: the drum turns one way whatever the shaft does; the bottom goes back, the top comes forward

	/** Degrees from the top towards the front at which the cake leaves the slurry and meets the blade. */
	static final float EMERGES = -112, BLADE = 95;

	static float place(int segment, float turn) {
		return net.minecraft.util.Mth.wrapDegrees(segment * 360f / SEGMENTS + turn);
	}

	private void turnDrum() {
		lastTurn = turn;
		float step = Math.abs(getSpeed()) * .3f / GEARING;
		turn += step;
		if (turn > 360) {
			turn -= 360;
			lastTurn -= 360;
		}
		if (step == 0) return;
		boolean loading = status == Status.RUNNING && !onDrum.isEmpty();
		for (int i = 0; i < SEGMENTS; i++) {
			float at = place(i, turn);
			if (at > BLADE - 5 && at < 130) cake[i] = 0;
			else if (loading && (at >= 130 || at < EMERGES)) cake[i] = Math.min(1, cake[i] + step / 60);
		}
	}

	@Override
	public void destroy() {
		super.destroy();
		peeled.clear();
	}

	/** Slurry and wash water in, filtrate out, all round the back. */
	private final class Port implements IFluidHandler {
		@Override public int getTanks() { return 3; }
		@Override public FluidStack getFluidInTank(int i) { return (i == 0 ? slurry() : i == 1 ? wash.getFluid() : filtrate).copy(); }
		@Override public int getTankCapacity(int i) { return i == 0 ? TROUGH_CAPACITY : i == 1 ? WASH_CAPACITY : 2 * BATCH_MB; }
		@Override public boolean isFluidValid(int i, FluidStack stack) {
			return i == 0 ? Mixture.isMixture(stack) : i == 1 && wash.isFluidValid(stack);
		}
		@Override public int fill(FluidStack stack, FluidAction action) {
			return Mixture.isMixture(stack) ? trough.fill(stack, action) : wash.fill(stack, action);
		}
		@Override public FluidStack drain(FluidStack stack, FluidAction action) {
			return stack.isFluidEqual(filtrate) ? drain(stack.getAmount(), action) : FluidStack.EMPTY;
		}
		@Override public FluidStack drain(int max, FluidAction action) {
			if (filtrate.isEmpty() || max <= 0) return FluidStack.EMPTY;
			FluidStack out = filtrate.copy();
			out.setAmount(Math.min(max, filtrate.getAmount()));
			if (action.execute()) {
				filtrate.shrink(out.getAmount());
				if (filtrate.isEmpty()) filtrate = FluidStack.EMPTY;
				setChanged();
			}
			return out;
		}
	}

	@Override
	public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
		return cap == ForgeCapabilities.FLUID_HANDLER ? port.cast() : super.getCapability(cap, side);
	}

	@Override
	public void invalidate() {
		super.invalidate();
		port.invalidate();
	}

	@Override
	protected AABB createRenderBoundingBox() {
		return new AABB(worldPosition).inflate(4);
	}

	private static CompoundTag save(Map<String, Double> solids) {
		CompoundTag tag = new CompoundTag();
		solids.forEach(tag::putDouble);
		return tag;
	}

	private static void load(CompoundTag tag, Map<String, Double> solids) {
		solids.clear();
		for (String solid : tag.getAllKeys()) solids.put(solid, tag.getDouble(solid));
	}

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		tag.put("Trough", trough.serializeNBT());
		tag.put("Wash", wash.writeToNBT(new CompoundTag()));
		tag.put("Filtrate", filtrate.writeToNBT(new CompoundTag()));
		tag.put("Next", next.writeToNBT(new CompoundTag()));
		tag.put("OnDrum", save(onDrum));
		tag.put("Peeled", save(peeled));
		tag.putDouble("Progress", progress);
		tag.putString("Status", status.name());
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		trough.deserializeNBT(tag.getCompound("Trough"));
		wash.readFromNBT(tag.getCompound("Wash"));
		filtrate = FluidStack.loadFluidStackFromNBT(tag.getCompound("Filtrate"));
		next = FluidStack.loadFluidStackFromNBT(tag.getCompound("Next"));
		load(tag.getCompound("OnDrum"), onDrum);
		load(tag.getCompound("Peeled"), peeled);
		progress = tag.getDouble("Progress");
		try {
			status = Status.valueOf(tag.getString("Status"));
		} catch (IllegalArgumentException ignored) {
			status = Status.EMPTY;
		}
		onDrum.entrySet().stream().max(Map.Entry.comparingByValue()).ifPresent(most -> {
			ResourceLocation id = ResourceLocation.tryParse(most.getKey());
			if (id != null) cakeColor = SolidColors.of(id);
		});
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
		tooltip.add(Component.literal(" ").append(getBlockState().getBlock().getName()));
		tooltip.add(Component.literal(" ").append(Component.translatable("goggles.chemicaladdon.drum_filter." + status.name().toLowerCase(Locale.ROOT)))
			.withStyle(status == Status.RUNNING ? ChatFormatting.GREEN : ChatFormatting.RED));
		tooltip.add(Component.literal(" ").append(Component.translatable("goggles.chemicaladdon.drum_filter.slurry", trough.getTotalAmount(), TROUGH_CAPACITY)).withStyle(ChatFormatting.AQUA));
		tooltip.add(Component.literal(" ").append(Component.translatable("goggles.chemicaladdon.drum_filter.wash", wash.getFluidAmount(), WASH_CAPACITY)).withStyle(ChatFormatting.GRAY));
		tooltip.add(Component.literal(" ").append(Component.translatable("goggles.chemicaladdon.drum_filter.filtrate", filtrate.getAmount())).withStyle(ChatFormatting.GRAY));
		super.addToGoggleTooltip(tooltip, isPlayerSneaking);
		return true;
	}
}
