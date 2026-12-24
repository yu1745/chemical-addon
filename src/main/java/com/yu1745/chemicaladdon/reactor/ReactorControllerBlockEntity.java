package com.yu1745.chemicaladdon.reactor;

import java.util.ArrayList;
import java.util.List;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.equipment.clipboard.ClipboardCloneable;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.composition.Chemistry;
import com.yu1745.chemicaladdon.composition.Speciation;
import com.yu1745.chemicaladdon.composition.parity.GasExchange;
import com.yu1745.chemicaladdon.control.ClosedPort;
import com.yu1745.chemicaladdon.control.GraphController;
import com.yu1745.chemicaladdon.control.graph.CardType;
import com.yu1745.chemicaladdon.fluid.Miscibility;
import com.yu1745.chemicaladdon.fluid.Mixture;
import com.yu1745.chemicaladdon.vessel.ShellCorrosion;
import com.yu1745.chemicaladdon.vessel.ShellMaterial;
import com.yu1745.chemicaladdon.fluid.Temperature;
import com.yu1745.chemicaladdon.recipe.ChemicalReactionRecipe;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;
import com.yu1745.chemicaladdon.vessel.Agitation;
import com.yu1745.chemicaladdon.vessel.VesselBlockEntity;
import com.yu1745.chemicaladdon.vessel.ProcessReadings;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.ItemHandlerHelper;

/**
 * Reaction vessel controller (U3: structure layer lives in
 * {@link VesselBlockEntity}). Holds the processing half of the vessel: the
 * multi-phase heat model, the sealed-vessel pressure model, open-top world
 * absorption and the reaction engine (auto-matching of whitelisted
 * chemical_reaction recipes with progress / intermediate completion /
 * delta-heat). Shape: hollow W x W x H shell, W,H = 3..7, open or sealed top.
 */
public class ReactorControllerBlockEntity extends VesselBlockEntity
	implements IHaveGoggleInformation, ProcessReadings, ClipboardCloneable {

	private final GraphController control = hasControlGraph() ? new GraphController(this) : null;
	/** One per shell cell with a pipe query, all backed by the same tank handler, so shutting a port can revoke just that one. */
	private final Map<BlockPos, LazyOptional<IFluidHandler>> ports = new java.util.HashMap<>();

	/** Wall ports that have drawn gas, see {@link KettlePort}. */
	private final java.util.Set<BlockPos> gasPorts = new java.util.HashSet<>();

	/** Subclasses that are not wired yet return false. */
	protected boolean hasControlGraph() {
		return true;
	}

	@Nullable
	@Override
	public GraphController control() {
		return control;
	}

	@Override
	public void onControlGateChanged(CardType type, BlockPos pos) {
		LazyOptional<IFluidHandler> old = type == CardType.PORT ? ports.remove(pos) : null;
		if (old != null) {
			old.invalidate(); // pipes ask again at once instead of at their next refresh
		}
	}

	@Override
	public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
		return shellCapability(worldPosition, cap, side);
	}

	@Override
	public <T> LazyOptional<T> shellCapability(BlockPos cell, Capability<T> cap, @Nullable Direction side) {
		LazyOptional<T> tankAccess = super.getCapability(cap, side);
		if (control == null || cap != ForgeCapabilities.FLUID_HANDLER || side == null || !tankAccess.isPresent()) {
			return tankAccess; // side-less queries are hands and buckets: never shut
		}
		return ports.computeIfAbsent(cell.immutable(), p -> isBlocked(CardType.PORT, p) ? LazyOptional.of(() -> ClosedPort.INSTANCE)
			: LazyOptional.of(() -> new KettlePort(this, p, super.getCapability(ForgeCapabilities.FLUID_HANDLER, null).orElse(ClosedPort.INSTANCE), gasPorts))).cast();
	}

	@Override
	public void invalidateCaps() {
		super.invalidateCaps();
		ports.values().forEach(LazyOptional::invalidate);
		ports.clear();
	}

	@Override
	public String getClipboardKey() {
		return "chemicaladdon_control";
	}

	@Override
	public boolean writeToClipboard(CompoundTag tag, Direction side) {
		return control != null && control.copyTo(tag);
	}

	@Override
	public boolean readFromClipboard(CompoundTag tag, Player player, Direction side, boolean simulate) {
		return control != null && control.pasteFrom(tag, simulate);
	}

	@Override
	protected boolean allowsExternalFill(FluidStack stack) {
		// External gas must enter through a submerged gas distributor. Internal
		// recipe/physical outputs write to ReactorTank directly and remain valid.
		return stack.isEmpty() || !Miscibility.isGas(stack);
	}

	public static final int TANK_CAPACITY = 1000; // mB per interior block (1 bucket — small enough that a few buckets visibly raise the surface)
	public static final int AMBIENT_TEMP = 20;
	public static final int ITEM_SLOTS = 4;
	public static final int MAX_TEMP = 1000;
	public static final int MIN_SIZE = 3; // shell footprint W and height H both in [3, 7]
	public static final int MAX_SIZE = 7;

	private static final int HEAT_TICK = 20;
	private static final int REACTION_TICK = 10;

	/** Why the vessel is (not) reacting; shown in the goggles HUD. */
	public enum ReactorStatus {
		NOT_ASSEMBLED, REACTING, TEMPERATURE, OUTPUT_FULL, NO_RECIPE
	}

	private int tickCounter = 0;
	private float progress = 0;
	private ReactorStatus status = ReactorStatus.NOT_ASSEMBLED;
	@Nullable
	private ResourceLocation activeRecipe = null;
	/** Debug temperature pin (-1 = unpinned; when ≥0 the vessel is held at this °C regardless of the burner). */
	private int pinnedTemperature = -1;
	/** Last solve's speciation report (per-solid saturation indices) — goggles diagnostics. */
	private List<Speciation> speciation = List.of();

	public ReactorControllerBlockEntity(BlockPos pos, BlockState state) {
		this(AllBlockEntities.REACTOR_CONTROLLER.get(), pos, state);
	}

	/** Subclass form (M08 crystalliser): the vessel template with a different BE type. */
	protected ReactorControllerBlockEntity(net.minecraft.world.level.block.entity.BlockEntityType<?> type,
			BlockPos pos, BlockState state) {
		super(type, pos, state, TANK_CAPACITY, ITEM_SLOTS);
	}

	// ------------------------------------------------------------ shape hooks

	@Override
	protected int minSize() {
		return MIN_SIZE;
	}

	@Override
	protected int maxSize() {
		return MAX_SIZE;
	}

	@Override
	protected int minRings() {
		return MIN_SIZE - 2; // 1 ring (3x3x3) .. 5 rings (7-tall interior)
	}

	@Override
	protected int maxRings() {
		return MAX_SIZE - 2;
	}

	@Override
	protected int capacityFor(int w, int rings) {
		return TANK_CAPACITY * (w - 2) * (w - 2) * rings; // 1 bucket per interior block
	}

	@Override
	protected int legacySizeFromCapacity(int capacityMb) {
		// legacy save: capacity was TANK_CAPACITY * height with a 1x1 interior -> n = height + 2
		return capacityMb > 0 ? (int) Math.round(Math.cbrt(capacityMb / (double) TANK_CAPACITY)) + 2 : 0;
	}

	@Override
	protected void onAssembled() {
		setStatus(ReactorStatus.REACTING);
	}

	@Override
	protected void onStructureInvalidated() {
		setStatus(ReactorStatus.NOT_ASSEMBLED);
		setProgress(0, null);
		if (control != null) {
			control.onStructureLost();
		}
	}

	@Override
	protected void applyOpenState(boolean topOpen) {
		// update the controller block state so the open/sealed variant shows
		if (level == null) {
			return;
		}
		BlockState state = level.getBlockState(worldPosition);
		if (state.hasProperty(ReactorControllerBlock.OPEN) && state.getValue(ReactorControllerBlock.OPEN) != topOpen) {
			level.setBlock(worldPosition, state.setValue(ReactorControllerBlock.OPEN, topOpen), 3);
		}
	}

	// ------------------------------------------------------------------ tick

	@Override
	protected void vesselTick() {
		long started = System.nanoTime();
		vesselTickTimed();
		com.yu1745.chemicaladdon.vessel.VesselPerf.TICK_NANOS.addAndGet(System.nanoTime() - started);
		com.yu1745.chemicaladdon.vessel.VesselPerf.TICKS.incrementAndGet();
		com.yu1745.chemicaladdon.vessel.VesselPerf.TICKED.add(worldPosition.immutable());
	}

	private void vesselTickTimed() {
		tickCounter++;
		if (tickCounter % HEAT_TICK == 0) {
			updateHeat();
		}
		// each vessel steps on its own phase of the 10-tick cycle, so vessels built
		// together do not all hit the kernel on the same server tick
		if ((tickCounter + Math.floorMod(worldPosition.hashCode(), REACTION_TICK)) % REACTION_TICK == 0) {
			tickReaction();
		}
		absorbFromWorld();
		if (control != null) {
			control.tick();
		}
		// settle multi-fluid contents into a single mixture (or degrade to pure);
		// runs after absorb/fill so coexisting species collapse same-tick
		tank.collapseIfNeeded();
	}

	/**
	 * Open-topped vessels absorb physical contents dropped/poured into the
	 * interior (the in-world side of the spill loop): item entities become
	 * buffer data (rendered floating inside), fluid source blocks become tank
	 * data — same tick, so "throwing things in" feels immediate.
	 */
	private void absorbFromWorld() {
		if (level == null || level.isClientSide || !isAssembled() || !isOpen() || getInward() == null) {
			return;
		}
		int size = getSize();
		int iw = size - 2; // interior footprint (iw x iw)
		Direction inward = getInward();
		Direction side = inward.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
		int sStart = -((size - 1) / 2) + 1; // interior s range starts one in from the wall
		BlockPos core = worldPosition.offset(
			side.getStepX() * sStart + inward.getStepX(), 0,
			side.getStepZ() * sStart + inward.getStepZ());
		// absorb area = the interior column (from its FLOOR, which sits ringLayer
		// below the controller — the controller may be mounted on ANY ring) up
		// through the open rim and one block above it: a bucket click from inside
		// the vessel (or from below the rim) places the source on the far side of
		// the clicked block, i.e. at the rim layer or one above — those must be in
		// range or poured fluids land outside the polled area and are never absorbed
		int yBottom = getInteriorBottomRelY();
		int yTop = getRoofRelY() + 1;
		var area = new net.minecraft.world.phys.AABB(core.getX(), core.getY() + yBottom, core.getZ(),
			core.getX() + iw, core.getY() + yTop + 1, core.getZ() + iw);

		// items thrown in through the open top
		boolean absorbed = false;
		for (net.minecraft.world.entity.item.ItemEntity entity : level
			.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, area)) {
			ItemStack stack = entity.getItem();
			if (stack.isEmpty()) {
				entity.discard();
				continue;
			}
			ItemStack remainder = ItemHandlerHelper.insertItemStacked(items, stack.copy(), false);
			if (remainder.getCount() < stack.getCount()) {
				entity.setItem(remainder); // partially absorbed
				absorbed = true;
			}
			if (remainder.isEmpty()) {
				entity.discard();
			}
		}

		// fluids poured in (source blocks only; flowing fluid is left to drain)
		for (int dx = 0; dx < iw; dx++) {
			for (int dz = 0; dz < iw; dz++) {
				for (int y = yBottom; y <= yTop; y++) {
					BlockPos p = core.offset(dx, y, dz);
					BlockState bs = level.getBlockState(p);
					if (bs.isAir()) {
						continue;
					}
					net.minecraft.world.level.material.FluidState fs = bs.getFluidState();
					if (fs.isEmpty() || !fs.isSource()) {
						continue;
					}
					int filled = tank.fill(new FluidStack(fs.getType(), 1000), IFluidHandler.FluidAction.EXECUTE);
					if (filled == 1000) {
						level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
						absorbed = true;
					}
				}
			}
		}

		if (absorbed) {
			level.playSound((Player) null, worldPosition, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.2f, 1.2f);
		}
	}

	// ------------------------------------------------------------------ heat

	private void updateHeat() {
		// debug pin: hold the contents at a fixed temperature (the debug item sets
		// this to take control away from the Blaze Burner / ambient relaxation)
		if (pinnedTemperature >= 0) {
			for (FluidStack stack : tank.getFluids()) {
				if (Temperature.get(stack) != pinnedTemperature) {
					Temperature.set(stack, pinnedTemperature);
					setChanged();
					sync();
				}
			}
			// the pin plays an unlimited burner: an open pot pinned at the boiling
			// point keeps boiling at the fixed rate (50 mB per reaction step)
			boolean pinBoils = isOpen() && pinnedTemperature >= com.yu1745.chemicaladdon.vessel.VesselThermal.BOILING_C;
			if (pinBoils) {
				boilOffMb = Math.min(1000, boilOffMb + MaterialUnits.EVAPORATION_RATE_MB * (double) HEAT_TICK / REACTION_TICK);
			}
			if (pinBoils != boiling) {
				boiling = pinBoils;
				setChanged();
				sync();
			}
			thermalC = pinnedTemperature;
			pendingHeatJ = 0; // the pin absorbs any reaction heat
			return;
		}
		int stored = getTemperature();
		if (Double.isNaN(thermalC) || Math.round(thermalC) != stored) {
			thermalC = stored; // contents changed temperature from outside (hot fill, recipe heat)
		}
		int liquidMb = 0;
		for (FluidStack stack : tank.getFluids()) {
			if (!Miscibility.isGas(stack)) {
				liquidMb += stack.getAmount();
			}
		}
		if (liquidMb > 0 && pendingHeatJ != 0) {
			// gas absorbed since the last heat step (SO3 into water is strongly exothermic)
			thermalC += pendingHeatJ / (liquidMb * com.yu1745.chemicaladdon.vessel.VesselThermal.HEAT_CAPACITY_PER_MB);
		}
		pendingHeatJ = 0;
		double[] burners = burnerHeat(); // {watts, hottest flame}
		boolean burnersOn = heatTarget() > AMBIENT_TEMP && (control == null || !control.isHeatBlocked()); // the crystalliser gates its burners off at the endpoint
		ShellMaterial.Profile shell = getShellProfile();
		double lossWPerK = com.yu1745.chemicaladdon.vessel.VesselThermal.shellFaces(getSize(), heatRings())
			* com.yu1745.chemicaladdon.vessel.VesselThermal.LOSS_W_PER_FACE_K
			* (shell.isEmpty() ? 1.0 : shell.heatTransfer()) * heatLossFactor();
		var result = com.yu1745.chemicaladdon.vessel.VesselThermal.step(
			new com.yu1745.chemicaladdon.vessel.VesselThermal.Input(liquidMb, thermalC,
				burnersOn ? burners[0] : 0, burners[1], lossWPerK, AMBIENT_TEMP, isOpen()),
			HEAT_TICK / 20.0);
		thermalC = result.tempC();
		boilOffMb = Math.min(1000, boilOffMb + result.boiledMb()); // bounded if evaporation keeps failing
		boolean nowBoiling = result.boiledMb() > 0;
		int nextTemp = (int) Math.round(thermalC);
		boolean changed = nowBoiling != boiling || (int) Math.round(result.netWatts()) / 100 != netHeatW / 100;
		boiling = nowBoiling;
		netHeatW = (int) Math.round(result.netWatts());
		for (FluidStack stack : tank.getFluids()) {
			if (Temperature.get(stack) != nextTemp) {
				Temperature.set(stack, nextTemp);
				changed = true;
			}
		}
		if (changed) {
			setChanged();
			sync();
		}
	}

	/** Ring layers whose shell exchanges heat with the contents (a tower: only its bottom stage). */
	protected int heatRings() {
		return getHeight();
	}

	/** Extra multiplier on shell heat loss (a cooling jacket). */
	protected double heatLossFactor() {
		return 1.0;
	}

	/** Lumped temperature carried between heat steps (°C, fractional); NaN until first read. */
	private double thermalC = Double.NaN;
	/** Heat of gas absorption since the last heat step (J), folded into the next one. */
	private double pendingHeatJ;
	/** Water owed to boiling (mB, fractional); the reaction step evaporates the whole part. */
	private double boilOffMb;
	/** Synced for the goggles and the steam particles. */
	private boolean boiling;
	/** An open vessel lost gas to the air this step (goggles, surface bubbles). */
	private boolean gasEscaping;

	private int gasInTankMb() {
		int gas = 0;
		for (FluidStack stack : tank.getFluids()) {
			if (Miscibility.isGas(stack)) {
				gas += stack.getAmount();
			}
		}
		return gas;
	}
	private int netHeatW;

	/** Steam rising out of an open, boiling vessel: the in-world sign that heat is going into evaporation. */
	@Override
	protected void clientTick() {
		if (!(boiling || gasEscaping) || !isOpen() || getInward() == null || level.random.nextInt(3) != 0) {
			return;
		}
		Direction inward = getInward();
		Direction side = inward.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
		int inner = Math.max(1, getSize() - 2);
		double s = (level.random.nextDouble() - 0.5) * inner;
		double d = 1 + level.random.nextDouble() * inner;
		double x = worldPosition.getX() + 0.5 + side.getStepX() * s + inward.getStepX() * d;
		double z = worldPosition.getZ() + 0.5 + side.getStepZ() * s + inward.getStepZ() * d;
		double y = worldPosition.getY() + getRoofRelY() + 0.1;
		if (boiling) {
			level.addParticle(net.minecraft.core.particles.ParticleTypes.CLOUD, x, y, z, 0, 0.06, 0);
		}
		if (gasEscaping) {
			// bubbles burst at the liquid surface as undissolved gas leaves
			double surface = worldPosition.getY() + getInteriorBottomRelY() + getRenderedLevel(1f);
			level.addParticle(net.minecraft.core.particles.ParticleTypes.BUBBLE_POP, x, surface, z, 0, 0.02, 0);
		}
	}

	public boolean isBoiling() {
		return boiling;
	}

	public int getNetHeatWatts() {
		return netHeatW;
	}

	/** Summed nominal power of every Blaze Burner under the floor, and the hottest flame among them. */
	protected double[] burnerHeat() {
		double[] out = { 0, 0 };
		forEachUnderFloor(pos -> {
			var burner = switch (BlazeBurnerBlock.getHeatLevelOf(level.getBlockState(pos))) {
				case KINDLED -> com.yu1745.chemicaladdon.vessel.VesselThermal.Burner.KINDLED;
				case SEETHING -> com.yu1745.chemicaladdon.vessel.VesselThermal.Burner.SEETHING;
				default -> com.yu1745.chemicaladdon.vessel.VesselThermal.Burner.NONE;
			};
			out[0] += burner.watts;
			out[1] = Math.max(out[1], burner.flameC);
		});
		return out;
	}

	/**
	 * Flame temperature of the hottest Blaze Burner under the floor, else
	 * ambient. Returning ambient switches the burners off: the M08 crystalliser
	 * overrides this so its physical setpoint gates them.
	 */
	protected int heatTarget() {
		double flame = level == null ? 0 : burnerHeat()[1];
		return flame > AMBIENT_TEMP ? (int) flame : AMBIENT_TEMP;
	}

	/** Debug/dev: hold the vessel at {@code t} °C, or {@code -1} to resume normal heating. */
	public void setPinnedTemperature(int t) {
		int clamped = t < 0 ? -1 : Math.max(AMBIENT_TEMP, Math.min(MAX_TEMP, t));
		this.pinnedTemperature = clamped;
		if (clamped >= 0) {
			for (FluidStack stack : tank.getFluids()) {
				Temperature.set(stack, clamped);
			}
		}
		setChanged();
		sync();
	}

	/** The debug temperature pin, or -1 when unpinned. */
	public int getPinnedTemperature() {
		return pinnedTemperature;
	}

	// -------------------------------------------------------- reaction engine
	// (matching + completion live in ReactionLogic; this is the progress/status
	// orchestration)

	/**
	 * The vessel's live stirring coefficient (B1): {@code 1.0} without an
	 * effective stirring head (the pre-B1 compatibility baseline every existing
	 * tune targets); an installed, effectively rotating head maps its |RPM| onto
	 * {@code 1 + normalized agitation}, capped at {@link Agitation#MAX_COEFFICIENT}
	 * (= 2.0, reached at 256 RPM). Feeds the recipe progress rate
	 * ({@code ReactionLogic.rateCoefficient}) and the physical steps
	 * (crystallisation / dissolution stirring, {@code PhysicalSteps}).
	 */
	protected float stirringCoefficient() {
		return Agitation.coefficient(effectiveAgitation());
	}

	protected void tickReaction() {
		if (!isAssembled()) {
			setStatus(ReactorStatus.NOT_ASSEMBLED);
			setProgress(0, null);
			return;
		}
		// 化学权威 = IPhreeqc RAW state：内核步进和状态写回后，PhysicalSteps
		// 只执行原生投料、气液传质、蒸水和固相 ledger 事务。
		stepKernelChemistry();
		updateShellCorrosion();
		ChemicalReactionRecipe recipe = ReactionLogic.findRecipe(this);
		if (recipe == null) {
			// no fully-matching recipe: diagnose whether it is a heat problem
			setStatus(ReactionLogic.matchesIgnoringHeat(this) ? ReactorStatus.TEMPERATURE : ReactorStatus.NO_RECIPE);
			setProgress(0, null);
			return;
		}
		if (!ReactionLogic.canFitOutputs(this, recipe)) {
			setStatus(ReactorStatus.OUTPUT_FULL);
			setProgress(0, null);
			return;
		}
		setStatus(ReactorStatus.REACTING);
		float next = progress + (float) REACTION_TICK / recipe.getProcessingDuration()
			* ReactionLogic.rateCoefficient(recipe, getTemperature(), stirringCoefficient());
		if (next >= 1.0f) {
			if (ReactionLogic.completeRecipe(this, recipe)) {
				setProgress(0, recipe.getId());
				sync();
			} else {
				// A native candidate rejected a removal/output. Do not report a
				// completed batch or consume the accumulated progress.
				setStatus(ReactorStatus.NO_RECIPE);
				setProgress(0, null);
			}
		} else {
			setProgress(next, recipe.getId());
		}
	}

	/** Store the last solve's speciation report — shared by the reactor and M08 solve loops. */
	protected void recordSpeciation(List<Speciation> report) {
		speciation = report;
	}

	/** Last kernel step's assay lines (per-solid SI / moved; goggles dev-assay + tests). */
	public List<Speciation> getSpeciation() {
		return speciation;
	}

	/**
	 * 内核步进（反应釜与 M08 共用主循环）：RAW state 求解和写回、读数发布，
	 * 随后执行 PhysicalSteps 的原生物料事务。
	 *
	 * @return 本拍开口蒸发的蒸汽量（mB；密封/未沸腾 = 0——M08 冷凝罐回收为馏出水）
	 */
	/** Fingerprint of the tank after a step that changed nothing; while it holds the step is skipped. */
	private String quiescentTank;
	private int quiescentTemperature;
	private boolean quiescentOpen;
	/** Fingerprint of contents whose solve failed; retried only on change or every few steps. */
	private String failedTank;
	private int failedTemperature;
	private int failedRetries;
	private int failedItems;

	private int itemsKey() {
		int h = 1;
		for (int i = 0; i < items.getSlots(); i++) {
			ItemStack stack = items.getStackInSlot(i);
			h = 31 * h + (stack.isEmpty() ? 0 : stack.getItem().hashCode() * 37 + stack.getCount());
		}
		return h;
	}
	/** Steps skipped since the last real one; their time is caught up by the next real step. */
	private int skippedSteps;
	/** A settled vessel still steps once per this many steps, so very slow kinetics are not frozen. */
	private static final int MAX_SKIPPED_STEPS = 19;

	private static final java.util.regex.Pattern LINE_BREAK = java.util.regex.Pattern.compile("\\\\n|\n");
	private static final java.util.regex.Pattern NUMBER = java.util.regex.Pattern.compile("-?\\d+\\.\\d+(?:[eE][-+]?\\d+)?");

	/**
	 * Material inventory of the tank with solver bookkeeping removed, so a settled
	 * solution compares equal from step to step. Dropped: the charge-balance
	 * residual ({@code -cb}, ~1e-10 noise), {@code -pe} and the {@code -activities}
	 * / {@code -gammas} sections (log activities of trace redox species such as
	 * C(-4) at 1e-74 drift with imperceptible slow kinetics). Remaining reals are
	 * compared at seven significant digits, and traces below 1e-8 (such as
	 * 4e-10 mol nitrate slowly forming in ammoniated brine) as zero; the forced catch-up step still
	 * integrates whatever slow change this hides.
	 */
	public static String settledFingerprint(CompoundTag tank) {
		StringBuilder kept = new StringBuilder();
		boolean skipSection = false;
		for (String line : LINE_BREAK.split(tank.toString())) {
			String t = line.trim();
			if (t.startsWith("-")) {
				skipSection = t.startsWith("-activities") || t.startsWith("-gammas");
				if (skipSection || t.startsWith("-cb") || t.startsWith("-pe")) {
					continue;
				}
			} else if (skipSection) {
				continue;
			}
			kept.append(line).append('\n');
		}
		java.util.regex.Matcher m = NUMBER.matcher(kept);
		StringBuilder out = new StringBuilder(kept.length());
		while (m.find()) {
			double v = Double.parseDouble(m.group());
			m.appendReplacement(out, Math.abs(v) < 1e-8 ? "0" : String.format(java.util.Locale.ROOT, "%.7g", v));
		}
		m.appendTail(out);
		return out.toString();
	}

	private boolean noBufferedItems() {
		for (int i = 0; i < items.getSlots(); i++) {
			if (!items.getStackInSlot(i).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	protected long stepKernelChemistry() {
		CompoundTag before = tank.serializeNBT();
		int temperatureNow = Math.round(getTemperature());
		boolean openNow = isOpen();
		if (quiescentTank != null && noBufferedItems() && boilOffMb < 1 && quiescentTemperature == temperatureNow
			&& quiescentOpen == openNow && skippedSteps < MAX_SKIPPED_STEPS
			&& quiescentTank.equals(settledFingerprint(before))) {
			skippedSteps++;
			com.yu1745.chemicaladdon.vessel.VesselPerf.KERNEL_SKIPS.incrementAndGet();
			return 0; // settled: same contents, temperature and lid as a step that changed nothing
		}
		if (failedTank != null && failedItems == itemsKey() && failedTemperature == temperatureNow && failedRetries < MAX_SKIPPED_STEPS
			&& failedTank.equals(settledFingerprint(before))) {
			failedRetries++;
			return 0; // the same contents failed to converge last step: a solve would fail again
		}
		failedTank = null;
		failedRetries = 0;
		boolean catchUp = quiescentTank != null && skippedSteps > 0;
		double seconds = com.yu1745.chemicaladdon.composition.parity.TickDriver.SECONDS_PER_STEP
			* (catchUp ? skippedSteps + 1 : 1);
		quiescentTank = null;
		skippedSteps = 0;
		long started = System.nanoTime();
		var step = com.yu1745.chemicaladdon.composition.parity.TickDriver.step(
				tank.getFluids(), seconds, getTemperature());
		com.yu1745.chemicaladdon.vessel.VesselPerf.KERNEL_NANOS.addAndGet(System.nanoTime() - started);
		com.yu1745.chemicaladdon.vessel.VesselPerf.KERNEL_STEPS.incrementAndGet();
		boolean committed = step.valid
			&& com.yu1745.chemicaladdon.composition.parity.WriteBack.firstOf(tank.getFluids(), step);
		if (committed) {
			com.yu1745.chemicaladdon.composition.parity.EngineReadings.publish(step, worldPosition);
			recordSpeciation(speciationOf(step)); // P7.4：内核 SI/相增量 → 护目镜化验行
		} else {
			com.yu1745.chemicaladdon.composition.parity.EngineReadings.invalidate();
			if (!step.valid) {
				failedTank = settledFingerprint(before);
				failedTemperature = temperatureNow;
				failedItems = itemsKey();
			}
			return 0;
		}
		long[] vented = new long[1];
		int boil = (int) Math.floor(boilOffMb);
		int distributors = 0;
		for (BlockPos position : getShellPartPositions(GasDistributorBlockEntity.PART_ID)) {
			if (level.getBlockEntity(position) instanceof GasDistributorBlockEntity distributor
				&& distributor.isPartEffective()) distributors++;
		}
		double[] absorbedJ = new double[1];
		boolean escaping = PhysicalSteps.apply(tank, isOpen(), items, stirringCoefficient(), vented, getTemperature(), boil,
			PhysicalSteps.gasTransferCapMb(stirringCoefficient(), distributors), absorbedJ);
		pendingHeatJ += absorbedJ[0];
		if (escaping != gasEscaping) {
			gasEscaping = escaping;
			setChanged();
			sync();
		}
		boilOffMb -= vented[0] / (double) Chemistry.QUANTA_PER_MB;
		if (boilOffMb < 0 || !isOpen()) {
			boilOffMb = 0;
		}
		CompoundTag after = tank.serializeNBT();
		if (!before.equals(after)) {
			setChanged();
			sync();
		}
		String settled = settledFingerprint(after);
		if (vented[0] == 0 && settled.equals(settledFingerprint(before))) {
			quiescentTank = settled;
			quiescentTemperature = temperatureNow;
			quiescentOpen = openNow;
		}
		return vented[0] / Chemistry.QUANTA_PER_MB;
	}

	// ------------------------------------------------------------- shell corrosion

	/** Corrosion points toward the next casing hit (0..{@link ShellCorrosion#HIT_EVERY}). */
	private int corrosion;
	/** Media currently attacking this shell (synced for the goggles). */
	private Set<ShellMaterial.Hazard> attacking = EnumSet.noneOf(ShellMaterial.Hazard.class);

	/**
	 * Detect corrosive media from the derived display concentrations and the
	 * pH this vessel just published, and advance corrosion where the shell is
	 * vulnerable. Every {@link ShellCorrosion#HIT_EVERY} points one vulnerable
	 * casing corrodes a stage (or perforates) and sheds a little of its material
	 * into the contents as an impurity the engine then dissolves.
	 */
	private void updateShellCorrosion() {
		ShellMaterial.Profile shell = getShellProfile();
		Set<ShellMaterial.Hazard> now = EnumSet.noneOf(ShellMaterial.Hazard.class);
		if (!shell.isEmpty()) {
			var reading = com.yu1745.chemicaladdon.composition.parity.EngineReadings.peek(worldPosition);
			double ph = reading.valid ? reading.ph : Double.NaN;
			now = ShellCorrosion.attacking(shell, ShellCorrosion.detect(ph, getTemperature(), permilleOfWater()));
		}
		ShellCorrosion.Advance step = ShellCorrosion.advance(corrosion, now);
		for (int i = 0; i < step.hits(); i++) {
			ShellMaterial hit = corrodeOneCasing(now);
			if (hit != null) {
				dissolveShell(hit);
			}
		}
		int next = step.accumulator();
		if (next != corrosion || !now.equals(attacking)) {
			corrosion = next;
			attacking = now;
			setChanged();
			sync();
		}
	}

	/** Corroded shell material enters the liquid as a declared neutral solid. */
	private void dissolveShell(ShellMaterial material) {
		FluidStack liquid = tank.getFluids().stream().filter(Mixture::isMixture).findFirst().orElse(null);
		var state = liquid == null ? null : Mixture.engineSolution(liquid);
		if (state == null) {
			return;
		}
		try {
			var q = com.yu1745.chemicaladdon.composition.parity.Kernel.get();
			synchronized (q) {
				var actual = state.scale(q, liquid.getAmount());
				Mixture.setEngineSolution(liquid, actual.reactDeclared(q,
					Map.of(ShellCorrosion.dissolvedFormula(material), ShellCorrosion.DISSOLVED_PER_HIT_MOL)));
			}
		} catch (RuntimeException ex) {
			com.yu1745.chemicaladdon.ChemicalAddon.LOGGER.warn("Shell dissolution rejected for {}: {}", material, ex.getMessage());
		}
	}

	/** Derived ion and dissolved-gas amounts per 1000 water units (display cache only). */
	private Map<String, Double> permilleOfWater() {
		Map<String, Double> out = new java.util.HashMap<>();
		long water = 0;
		Map<String, Long> raw = new java.util.HashMap<>();
		for (FluidStack stack : tank.getFluids()) {
			if (!Mixture.isMixture(stack)) {
				continue;
			}
			water += Mixture.deriveUnitAmounts(stack).getOrDefault(Chemistry.WATER, 0);
			Mixture.deriveUnitIonAmounts(stack).forEach((k, v) -> raw.merge(k, (long) v, Long::sum));
			Mixture.deriveUnitAmounts(stack).forEach((k, v) -> {
				if (k.getPath().equals("ammonia")) raw.merge("NH3", (long) v, Long::sum);
				if (k.getPath().equals("chlorine")) raw.merge("Cl2", (long) v, Long::sum);
			});
		}
		if (water <= 0) {
			return out;
		}
		final long w = water;
		raw.forEach((k, v) -> out.put(k, v * 1000.0 / w));
		return out;
	}

	public int getCorrosion() {
		return corrosion;
	}

	public Set<ShellMaterial.Hazard> getAttackingHazards() {
		return attacking;
	}

	/** 内核步进 → 化验行（有事件的相才进报告；SI 单位无、moved 单位 = 旧解算单位制）。 */
	private static List<Speciation> speciationOf(
			com.yu1745.chemicaladdon.composition.parity.TickDriver.Step step) {
		List<Speciation> out = new ArrayList<>();
		for (com.yu1745.chemicaladdon.composition.parity.PhaseBridge.PhaseDef d
				: com.yu1745.chemicaladdon.composition.parity.PhaseBridge.all()) {
			Double si = step.phaseSi.get(d.phaseName());
			Double movedMol = step.phaseDelta.get(d.phaseName());
			if (si == null && movedMol == null) {
				continue;
			}
			double s = si != null ? si : 0;
			long moved = movedMol != null ? Math.round(movedMol * 1.0e7) : 0; // mol → 旧解算单位制（1e7/mol）
			if (si != null && (moved != 0 || s >= -3)) {
				out.add(new Speciation(d.species(), s, moved));
			}
		}
		return out;
	}

	private void setStatus(ReactorStatus value) {
		if (status != value) {
			status = value;
			sync();
		}
	}

	private void setProgress(float value, @Nullable ResourceLocation recipeId) {
		boolean changed = progress != value || !java.util.Objects.equals(activeRecipe, recipeId);
		progress = value;
		activeRecipe = recipeId;
		if (changed) {
			sync();
		}
	}

	// -------------------------------------------------- temperature / pressure

	/**
	 * The vessel's temperature (°C): the amount-weighted average across ALL
	 * phases (U1/G2 — a hot liquid under a cool gas head reads as the mix, not
	 * as whichever stack happens to be entry 0); ambient when empty. Storage
	 * stays per-stack NBT so transport keeps its proven identity.
	 */
	public int getTemperature() {
		long weighted = 0;
		int total = 0;
		for (FluidStack stack : tank.getFluids()) {
			weighted += (long) Temperature.get(stack) * stack.getAmount();
			total += stack.getAmount();
		}
		return Temperature.fromWeightedSum(weighted, total);
	}

	public static final int ATMOSPHERE_KPA = 101;

	public int getPressure() {
		if (!isAssembled() || isOpen()) return 0;
		int volume = PhysicalSteps.headspaceMb(tank);
		if (volume <= 0) return 0;
		double pressureAtm = gasInTankMb() * GasExchange.molarVolumeAtOneAtm(getTemperature()) / volume;
		return (int) Math.round(Math.max(0, pressureAtm - 1) * ATMOSPHERE_KPA);
	}

	/** Published aqueous pH reading for the narrow instrument contract. */
	@Override
	public int getPh() {
		return AbstractPhGaugeBlockEntity.phOf(tank, worldPosition);
	}

	/** Published four-bin suspended-solids reading for the narrow instrument contract. */
	@Override
	public int getTurbidity() {
		return AbstractTurbidityGaugeBlockEntity.turbidityOf(tank);
	}

	/** Published Baumé density reading for the narrow instrument contract. */
	@Override
	public int getBaume() {
		return AbstractBaumeGaugeBlockEntity.baumeOf(tank);
	}

	public ReactorStatus getStatus() {
		return status;
	}

	@Override
	public String getProcessStatus() {
		return status.name();
	}

	public float getProgress() {
		return progress;
	}

	@Override
	public float getProcessProgress() {
		return progress;
	}

	@Nullable
	public ResourceLocation getActiveRecipe() {
		return activeRecipe;
	}

	// ------------------------------------------------------------- serialization

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		if (control != null) {
			control.write(tag, clientPacket);
		}
		tag.putFloat("progress", progress);
		if (activeRecipe != null) {
			tag.putString("activeRecipe", activeRecipe.toString());
		}
		// status drives the goggles HUD (addToGoggleTooltip reads it client-side);
		// it must be in the sync tag or the client BE keeps its default NOT_ASSEMBLED forever
		tag.putString("status", status.name());
		tag.putInt("pinnedTemperature", pinnedTemperature);
		tag.putInt("corrosion", corrosion);
		tag.putBoolean("boiling", boiling);
		tag.putBoolean("gasEscaping", gasEscaping);
		tag.putLongArray("GasPorts", gasPorts.stream().mapToLong(BlockPos::asLong).toArray());
		tag.putInt("netHeatW", netHeatW);
		tag.putDouble("boilOffMb", boilOffMb);
		int attackMask = 0;
		for (ShellMaterial.Hazard h : attacking) {
			attackMask |= 1 << h.ordinal();
		}
		tag.putInt("corrosionMedia", attackMask);
		// P3b：内核态存档（ENGINE_READINGS 开启时，写入 DUMP 全精度文本）
		if (!clientPacket) {
		}
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		if (control != null) {
			control.read(tag, clientPacket);
		}
		progress = tag.getFloat("progress");
		activeRecipe = tag.contains("activeRecipe") ? ResourceLocation.tryParse(tag.getString("activeRecipe")) : null;
		// mirror of write(): restore status so the client HUD shows the real server value
		if (tag.contains("status")) {
			try {
				status = ReactorStatus.valueOf(tag.getString("status"));
			} catch (IllegalArgumentException ignored) {
				status = ReactorStatus.NOT_ASSEMBLED; // unknown enum (e.g. older/newer data pack) — safe default
			}
		} else {
			status = ReactorStatus.NOT_ASSEMBLED;
		}
		pinnedTemperature = tag.contains("pinnedTemperature") ? tag.getInt("pinnedTemperature") : -1;
		corrosion = tag.getInt("corrosion");
		boiling = tag.getBoolean("boiling");
		gasEscaping = tag.getBoolean("gasEscaping");
		gasPorts.clear();
		for (long port : tag.getLongArray("GasPorts")) gasPorts.add(BlockPos.of(port));
		netHeatW = tag.getInt("netHeatW");
		boilOffMb = tag.getDouble("boilOffMb");
		int attackMask = tag.getInt("corrosionMedia");
		attacking = EnumSet.noneOf(ShellMaterial.Hazard.class);
		for (ShellMaterial.Hazard h : ShellMaterial.Hazard.values()) {
			if ((attackMask & 1 << h.ordinal()) != 0) {
				attacking.add(h);
			}
		}
		// P3b：读回内核态 dump（供后续 KINETICS 步进/审计；不回写 Mixture）
		if (!clientPacket) {
		}
	}

	// ------------------------------------------------------------- goggles HUD

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
		String spacing = " ";
		tooltip.add(Component.literal(spacing)
			.append(Component.translatable("block.chemicaladdon.reactor_controller")));

		// temperature + heat tier
		int temperature = getTemperature();
		ChatFormatting heatColor = temperature >= 800 ? ChatFormatting.RED
			: temperature >= 400 ? ChatFormatting.GOLD : ChatFormatting.GRAY;
		tooltip.add(Component.literal(spacing).append(Component.translatable("goggles.chemicaladdon.temperature", temperature))
			.withStyle(ChatFormatting.WHITE));
		tooltip.add(Component.literal(spacing).append(Component.translatable(heatTierKey())).withStyle(heatColor));
		if (gasEscaping) {
			tooltip.add(Component.literal(spacing).append(Component.translatable("goggles.chemicaladdon.gas_escaping"))
				.withStyle(ChatFormatting.GOLD));
		}
		if (boiling) {
			tooltip.add(Component.literal(spacing).append(Component.translatable("goggles.chemicaladdon.boiling"))
				.withStyle(ChatFormatting.AQUA));
		} else if (Math.abs(netHeatW) >= 100) {
			tooltip.add(Component.literal(spacing).append(Component.translatable(netHeatW > 0
					? "goggles.chemicaladdon.heating" : "goggles.chemicaladdon.cooling",
					String.format(java.util.Locale.ROOT, "%.1f", Math.abs(netHeatW) / 1000.0)))
				.withStyle(ChatFormatting.GRAY));
		}

		// pressure (sealed builds up, open-topped vents to ambient)
		tooltip.add(isOpen()
			? Component.literal(spacing).append(Component.translatable("goggles.chemicaladdon.pressure_ambient"))
				.withStyle(ChatFormatting.GRAY)
			: Component.literal(spacing).append(Component.translatable("goggles.chemicaladdon.pressure", getPressure()))
				.withStyle(ChatFormatting.AQUA));

		addShellGoggle(tooltip, spacing);
		ShellMaterial.Profile shell = getShellProfile();
		if (!shell.isEmpty() && temperature > shell.maxTemperatureC()) {
			tooltip.add(Component.literal(spacing + " ")
				.append(Component.translatable("goggles.chemicaladdon.shell.overheated", shell.maxTemperatureC()))
				.withStyle(ChatFormatting.RED));
		}
		ShellDamage damage = shellDamage();
		if (damage.damaged() > 0 || !attacking.isEmpty()) {
			MutableComponent media = Component.empty();
			boolean first = true;
			for (ShellMaterial.Hazard h : attacking) {
				if (!first) media.append("、");
				media.append(Component.translatable(h.langKey()));
				first = false;
			}
			tooltip.add(Component.literal(spacing + " ")
				.append(Component.translatable(attacking.isEmpty() ? "goggles.chemicaladdon.shell.corrosion"
					: "goggles.chemicaladdon.shell.corroding", damage.damaged(), damage.worstStage(), media))
				.withStyle(attacking.isEmpty() ? ChatFormatting.GOLD : ChatFormatting.RED));
		}

		// status (why it is / is not reacting)
		addGoggleStatus(tooltip, spacing);
		if (control != null) {
			control.addControllerGoggle(tooltip);
		}

		// saturation lines (speciation diagnostics): U17 measurement honesty —
		// engine-internal knowledge is dev-assay only. A player reads endpoints
		// with instruments (S02–S18) and test papers, never with saturation
		// indices (plans/03 §6, plans/04 §9.5).
		if (ChemicalAddon.ASSAY_ON && !speciation.isEmpty()) {
			List<Component> satLines = new ArrayList<>();
			for (Speciation s : speciation) {
				boolean relevant = s.moved() != 0 || s.si() >= -3;
				if (!relevant) {
					continue;
				}
				var item = ForgeRegistries.ITEMS.getValue(s.target());
				String name = item != null && item != Items.AIR ? new ItemStack(item).getHoverName().getString()
					: s.target().getPath();
				ChatFormatting color = s.moved() > 0 || s.si() > 0.5 ? ChatFormatting.AQUA // precipitating / supersaturated
					: s.si() < -0.5 ? ChatFormatting.GOLD // approaching saturation
						: ChatFormatting.GREEN; // at equilibrium with the solid present
				satLines.add(Component.literal(spacing + " ")
					.append(Component.literal(name + "  SI " + String.format("%.1f", s.si())))
					.withStyle(color));
			}
			if (!satLines.isEmpty()) {
				tooltip.add(Component.literal(spacing).append(Component.translatable("goggles.chemicaladdon.saturation")));
				tooltip.addAll(satLines);
			}
		}

		// contents — the vessel's contents are deliberately unnamed: it holds a clear
		// solution, and "you cannot tell what is in it" is the point (plans/03 §6).
		// Only the total is reported; a pure (non-mixture) fluid keeps its name.
		tooltip.add(Component.literal(spacing).append(Component.translatable("goggles.chemicaladdon.contents")));
		int total = tank.getTotalAmount();
		if (total == 0) {
			tooltip.add(Component.literal(spacing + " ").append(Component.literal("0 mB")).withStyle(ChatFormatting.GRAY));
		} else {
			for (FluidStack stack : tank.getFluids()) {
				if (Mixture.isMixture(stack)) {
					tooltip.add(Component.literal(spacing + " ")
						.append(Component.translatable("goggles.chemicaladdon.solution"))
						.withStyle(ChatFormatting.GRAY));
					tooltip.add(Component.literal(spacing + "  ")
						.append(Component.literal(stack.getAmount() + " mB")).withStyle(ChatFormatting.GOLD)
						.append(Component.literal(" / " + tank.getTankCapacity(0) + " mB").withStyle(ChatFormatting.DARK_GRAY)));
					if (ChemicalAddon.ASSAY_ON) {
						// dev assay: full breakdown — dissolved molecular species, then ions,
						// then the two solid domains (suspended slurry / settled sediment)
						for (Map.Entry<ResourceLocation, Integer> e : Mixture.deriveAmounts(stack).entrySet()) {
							Fluid cf = ForgeRegistries.FLUIDS.getValue(e.getKey());
							if (cf == null) {
								continue;
							}
							String name = new FluidStack(cf, e.getValue()).getDisplayName().getString();
							tooltip.add(Component.literal(spacing + "   • " + name + "  " + e.getValue() + " mB")
								.withStyle(ChatFormatting.DARK_GRAY));
						}
						for (Map.Entry<String, Integer> e : Mixture.deriveIonAmounts(stack).entrySet()) {
							tooltip.add(Component.literal(spacing + "   • " + e.getKey() + "  " + e.getValue() + " u")
								.withStyle(ChatFormatting.DARK_GRAY));
						}
						for (Map.Entry<ResourceLocation, Integer> e : Mixture.deriveSuspendedAmounts(stack).entrySet()) {
							var item = ForgeRegistries.ITEMS.getValue(e.getKey());
							String name = item != null ? new ItemStack(item).getHoverName().getString()
								: e.getKey().toString();
							tooltip.add(Component.literal(spacing + "   • " + name + "  " + e.getValue()
									+ " mB " + Component.translatable("goggles.chemicaladdon.suspended").getString())
								.withStyle(ChatFormatting.GRAY));
						}
						for (Map.Entry<ResourceLocation, Integer> e : Mixture.deriveSedimentAmounts(stack).entrySet()) {
							var item = ForgeRegistries.ITEMS.getValue(e.getKey());
							String name = item != null ? new ItemStack(item).getHoverName().getString()
								: e.getKey().toString();
							tooltip.add(Component.literal(spacing + "   • " + name + "  " + e.getValue()
									+ " mB " + Component.translatable("goggles.chemicaladdon.sediment").getString())
								.withStyle(ChatFormatting.GRAY));
						}
					}
				} else {
					tooltip.add(Component.literal(spacing + " ").append(stack.getDisplayName())
						.withStyle(ChatFormatting.GRAY));
					tooltip.add(Component.literal(spacing + "  ")
						.append(Component.literal(stack.getAmount() + " mB")).withStyle(ChatFormatting.GOLD)
						.append(Component.literal(" / " + tank.getTankCapacity(0) + " mB").withStyle(ChatFormatting.DARK_GRAY)));
				}
			}
		}

		// item buffer
		tooltip.add(Component.literal(spacing).append(Component.translatable("goggles.chemicaladdon.items")));
		boolean anyItem = false;
		for (int i = 0; i < items.getSlots(); i++) {
			ItemStack stack = items.getStackInSlot(i);
			if (!stack.isEmpty()) {
				anyItem = true;
				tooltip.add(Component.literal(spacing + " ")
					.append(Component.literal(stack.getHoverName().getString() + " x" + stack.getCount()))
					.withStyle(ChatFormatting.GRAY));
			}
		}
		if (!anyItem) {
			tooltip.add(Component.literal(spacing + " ").append(Component.literal("-")).withStyle(ChatFormatting.DARK_GRAY));
		}

		// reaction progress
		if (status == ReactorStatus.REACTING && activeRecipe != null) {
			tooltip.add(Component.literal(spacing)
				.append(Component.translatable("goggles.chemicaladdon.progress", (int) (progress * 100),
					activeRecipe.getPath()))
				.withStyle(ChatFormatting.GREEN));
		}
		return true;
	}

	private String heatTierKey() {
		int temperature = getTemperature();
		if (temperature >= 800) {
			return "goggles.chemicaladdon.heat.superheated";
		}
		if (temperature >= 400) {
			return "goggles.chemicaladdon.heat.heated";
		}
		return "goggles.chemicaladdon.heat.none";
	}

	/**
	 * The status line of the goggles HUD — a protected hook because the M08
	 * crystalliser replaces it with its own physical-setpoint vocabulary
	 * (setpoint / current °Bé / endpoint state) instead of recipe states.
	 */
	protected void addGoggleStatus(List<Component> tooltip, String spacing) {
		ChatFormatting statusColor = switch (status) {
			case REACTING -> ChatFormatting.GREEN;
			case TEMPERATURE -> ChatFormatting.GOLD;
			case OUTPUT_FULL -> ChatFormatting.RED;
			case NOT_ASSEMBLED -> ChatFormatting.RED;
			case NO_RECIPE -> ChatFormatting.GRAY;
		};
		tooltip.add(Component.literal(spacing)
			.append(Component.translatable("goggles.chemicaladdon.status"))
			.append(Component.translatable("status.chemicaladdon." + status.name().toLowerCase()))
			.withStyle(statusColor));
	}

}
