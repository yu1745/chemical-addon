package com.yu1745.chemicaladdon.reactor;

import java.util.ArrayList;
import java.util.List;

import com.yu1745.chemicaladdon.fluid.Temperature;
import com.yu1745.chemicaladdon.fluid.Miscibility;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;
import com.yu1745.chemicaladdon.registry.AllBlocks;
import com.yu1745.chemicaladdon.vessel.ShellMaterial;
import com.yu1745.chemicaladdon.vessel.VesselThermal;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;

/**
 * segmented tower (plans/processes.md P5): a tall sealed vessel
 * whose interior the player divides with full layers of {@link AllBlocks#TOWER_TRAY}
 * into up to {@link #MAX_STAGES} stages. Each stage keeps its own native liquor and
 * temperature. Liquid fed from outside enters the top stage and overflows stage by
 * stage downward once a stage holds more than {@link #HOLDUP} of its volume; gas
 * enters the bottom stage and whatever a stage does not absorb bubbles up through
 * the tray above, at most {@link #FLOOD_MB_PER_CELL} per interior cell and step (the
 * flooding limit). Stage 0 is the inherited vessel tank, so ports, gauges, burners
 * and the drain all act on the bottom stage. Upper stages solve round-robin, one per
 * reaction step, with their time step scaled to match. A {@link AllBlocks#TOWER_JACKET}
 * in a stage's wall cools that stage hard toward ambient.
 */
public class TowerControllerBlockEntity extends ReactorControllerBlockEntity {

	@Override
	protected boolean hasControlGraph() {
		return false; // several stages per shell: ports and readings would need a stage each
	}

	public static final int MAX_RINGS = 24;
	public static final int MAX_STAGES = 6;
	/** An upper stage keeps this fraction of its volume as liquid (a shallow pool on the tray); the rest overflows down. */
	public static final double HOLDUP = 0.05;
	/** Gas that can rise through one interior cell of a tray per reaction step (mB). */
	public static final int FLOOD_MB_PER_CELL = 100;
	/** Share of a stage that gas may take up, so that a steady gas feed never shuts the liquor out. */
	public static final double GAS_SHARE = 0.6;
	/** Heat-loss multiplier of a stage with a cooling jacket. */
	public static final double JACKET_FACTOR = 100.0;
	private static final int LAYOUT_CHECK_TICKS = 100;
	private static final int MAX_SKIPPED_STEPS = 19;

	/** One stage: ring range from the floor, and (above stage 0) its own tank and temperature. */
	public static final class Stage {
		public final int bottomRing;
		public final int rings;
		public boolean jacket;
		public final ReactorTank tank;
		double thermalC = Double.NaN;
		double pendingHeatJ;
		double ph = Double.NaN;
		String quiet;
		int skipped;

		Stage(int bottomRing, int rings, ReactorTank tank) {
			this.bottomRing = bottomRing;
			this.rings = rings;
			this.tank = tank;
		}

		public int temperature() {
			long weighted = 0;
			int total = 0;
			for (FluidStack stack : tank.getFluids()) {
				weighted += (long) Temperature.get(stack) * stack.getAmount();
				total += stack.getAmount();
			}
			return Temperature.fromWeightedSum(weighted, total);
		}

		public double ph() {
			return ph;
		}
	}

	private final List<Stage> stages = new ArrayList<>();
	private int nextUpper;
	private int layoutTimer;
	private boolean flooding;

	public TowerControllerBlockEntity(BlockPos pos, BlockState state) {
		super(AllBlockEntities.TOWER_CONTROLLER.get(), pos, state);
	}

	// ------------------------------------------------------------ shape

	@Override
	protected int minRings() {
		return 3;
	}

	@Override
	protected int maxRings() {
		return MAX_RINGS;
	}

	@Override
	protected RoofMode roofMode() {
		return RoofMode.REQUIRED;
	}

	@Override
	protected boolean isInteriorAllowed(BlockState state) {
		return state.is(AllBlocks.TOWER_TRAY.get()) || super.isInteriorAllowed(state);
	}

	@Override
	protected void onAssembled() {
		super.onAssembled();
		relayout();
	}

	@Override
	protected int capacityFor(int w, int rings) {
		return stages.isEmpty() ? super.capacityFor(w, rings) : stageCapacity(stages.get(0));
	}

	public int stageCapacity(Stage stage) {
		return TANK_CAPACITY * (getSize() - 2) * (getSize() - 2) * stage.rings;
	}

	public List<Stage> getStages() {
		return stages;
	}

	public boolean isFlooding() {
		return flooding;
	}

	/** The bottom stage's surface: its fill over its own height, not the whole tower's. */
	@Override
	protected float targetRenderedLevel() {
		if (stages.isEmpty() || tank.getTankCapacity(0) <= 0) {
			return super.targetRenderedLevel();
		}
		return Math.min(1f, tank.getTotalAmount() / (float) tank.getTankCapacity(0)) * stages.get(0).rings;
	}

	@Override
	protected int heatRings() {
		return stages.isEmpty() ? getHeight() : stages.get(0).rings;
	}

	@Override
	protected double heatLossFactor() {
		return !stages.isEmpty() && stages.get(0).jacket ? JACKET_FACTOR : 1.0;
	}

	/** Re-read the tray layers; contents of stages that no longer exist go to the bottom stage. */
	private void relayout() {
		if (level == null || level.isClientSide || !isAssembled()) {
			return;
		}
		List<int[]> ranges = new ArrayList<>();
		int start = -1;
		for (int ring = 0; ring < getHeight(); ring++) {
			boolean tray = isTrayLayer(ring);
			if (!tray && start < 0) {
				start = ring;
			}
			if (tray && start >= 0) {
				ranges.add(new int[] { start, ring - start });
				start = -1;
			}
		}
		if (start >= 0) {
			ranges.add(new int[] { start, getHeight() - start });
		}
		while (ranges.size() > MAX_STAGES) {
			// trays past the limit do not divide: the top two stages merge across them
			int[] top = ranges.remove(ranges.size() - 1);
			int[] below = ranges.get(ranges.size() - 1);
			ranges.set(ranges.size() - 1, new int[] { below[0], top[0] + top[1] - below[0] });
		}
		if (ranges.isEmpty()) {
			ranges.add(new int[] { 0, getHeight() });
		}
		boolean same = ranges.size() == stages.size();
		for (int i = 0; same && i < ranges.size(); i++) {
			same = stages.get(i).bottomRing == ranges.get(i)[0] && stages.get(i).rings == ranges.get(i)[1];
		}
		if (same) {
			refreshJackets();
			return;
		}
		List<Stage> old = new ArrayList<>(stages);
		stages.clear();
		for (int i = 0; i < ranges.size(); i++) {
			ReactorTank stageTank = i == 0 ? tank : new ReactorTank(0, this::onContentsChanged);
			Stage stage = new Stage(ranges.get(i)[0], ranges.get(i)[1], stageTank);
			stageTank.setCapacity(stageCapacity(stage));
			if (i > 0 && i < old.size()) {
				stageTank.setFluids(new ArrayList<>(old.get(i).tank.getFluids()));
			}
			stages.add(stage);
		}
		tank.setCapacity(stageCapacity(stages.get(0)));
		for (int i = stages.size(); i < old.size(); i++) {
			for (FluidStack stack : old.get(i).tank.getFluids()) {
				List<FluidStack> bottom = new ArrayList<>(tank.getFluids());
				bottom.add(stack.copy()); // may overfill: the bottom stage drains before it accepts more
				tank.setFluids(bottom);
			}
		}
		nextUpper = 0;
		refreshJackets();
		onContentsChanged();
	}

	private boolean isTrayLayer(int ring) {
		boolean[] all = { true };
		forEachRingCell(ring, true, p -> all[0] &= level.getBlockState(p).is(AllBlocks.TOWER_TRAY.get()));
		return all[0];
	}

	private void refreshJackets() {
		for (Stage stage : stages) {
			boolean[] jacket = { false };
			for (int r = stage.bottomRing; r < stage.bottomRing + stage.rings; r++) {
				forEachRingCell(r, false, p -> jacket[0] |= level.getBlockState(p).is(AllBlocks.TOWER_JACKET.get()));
			}
			stage.jacket = jacket[0];
		}
	}

	@Override
	protected void onStructureInvalidated() {
		super.onStructureInvalidated();
		// upper-stage contents fall to the bottom so the breach spill accounts for them
		for (int i = 1; i < stages.size(); i++) {
			List<FluidStack> bottom = new ArrayList<>(tank.getFluids());
			bottom.addAll(stages.get(i).tank.getFluids());
			tank.setFluids(bottom);
		}
		stages.clear();
	}

	// ------------------------------------------------------------ process

	@Override
	protected void tickReaction() {
		if (++layoutTimer % LAYOUT_CHECK_TICKS == 0 || (stages.isEmpty() && isAssembled())) {
			relayout();
		}
		super.tickReaction();
		if (!isAssembled() || stages.size() < 2) {
			return;
		}
		int upper = stages.size() - 1;
		Stage stage = stages.get(1 + nextUpper % upper);
		nextUpper++;
		stepUpperStage(stage, upper);
		transfer();
	}

	private void stepUpperStage(Stage stage, int upperCount) {
		double seconds = com.yu1745.chemicaladdon.composition.parity.TickDriver.SECONDS_PER_STEP * upperCount;
		int liquidMb = liquidMb(stage.tank);
		// heat first: absorption heat since the last step, shell loss (jacket) to ambient
		if (Double.isNaN(stage.thermalC) || Math.round(stage.thermalC) != stage.temperature()) {
			stage.thermalC = stage.temperature();
		}
		if (liquidMb > 0) {
			stage.thermalC += stage.pendingHeatJ / (liquidMb * VesselThermal.HEAT_CAPACITY_PER_MB);
			ShellMaterial.Profile shell = getShellProfile();
			double loss = 4.0 * getSize() * stage.rings * VesselThermal.LOSS_W_PER_FACE_K
				* (shell.isEmpty() ? 1.0 : shell.heatTransfer()) * (stage.jacket ? JACKET_FACTOR : 1.0);
			stage.thermalC = VesselThermal.step(new VesselThermal.Input(liquidMb, stage.thermalC, 0, 0, loss,
				AMBIENT_TEMP, false), seconds).tempC();
			int t = (int) Math.round(stage.thermalC);
			for (FluidStack stack : stage.tank.getFluids()) {
				Temperature.set(stack, t);
			}
		}
		stage.pendingHeatJ = 0;

		CompoundTag before = stage.tank.serializeNBT();
		String fingerprint = settledFingerprint(before);
		if (fingerprint.equals(stage.quiet) && stage.skipped < MAX_SKIPPED_STEPS) {
			stage.skipped++;
			return;
		}
		seconds *= stage.quiet != null ? stage.skipped + 1 : 1;
		stage.quiet = null;
		stage.skipped = 0;
		if (stage.tank.getFluids().stream().anyMatch(com.yu1745.chemicaladdon.fluid.Mixture::isMixture)) {
			var step = com.yu1745.chemicaladdon.composition.parity.TickDriver.step(stage.tank.getFluids(), seconds,
				stage.temperature());
			boolean committed = step.valid
				&& com.yu1745.chemicaladdon.composition.parity.WriteBack.firstOf(stage.tank.getFluids(), step);
			if (committed) {
				stage.ph = step.ph;
			} else {
				return;
			}
		}
		double[] heat = new double[1];
		PhysicalSteps.apply(stage.tank, false, null, 1.0, new long[1], stage.temperature(), 0,
			// a sieve tray bubbles gas through every interior cell; one solve covers upperCount steps
			PhysicalSteps.gasTransferCapMb(1.0, (getSize() - 2) * (getSize() - 2)) * upperCount, heat);
		stage.pendingHeatJ += heat[0];
		String after = settledFingerprint(stage.tank.serializeNBT());
		if (after.equals(fingerprint)) {
			stage.quiet = after;
		}
		if (!after.equals(fingerprint)) {
			onContentsChanged();
		}
	}

	/** Liquid overflows one stage down, unabsorbed gas rises one stage up (countercurrent). */
	private void transfer() {
		boolean moved = false;
		for (int s = 1; s < stages.size(); s++) {
			ReactorTank from = stages.get(s).tank;
			ReactorTank to = stages.get(s - 1).tank;
			int excess = liquidMb(from) - (int) (from.getTankCapacity(0) * HOLDUP);
			for (FluidStack stack : List.copyOf(from.getFluids())) {
				if (excess <= 0) {
					break;
				}
				if (Miscibility.isGas(stack)) {
					continue;
				}
				moved |= move(from, to, stack, Math.min(excess, stack.getAmount())) > 0;
				excess = liquidMb(from) - (int) (from.getTankCapacity(0) * HOLDUP);
			}
		}
		int flood = FLOOD_MB_PER_CELL * (getSize() - 2) * (getSize() - 2);
		boolean flooded = false;
		for (int s = stages.size() - 2; s >= 0; s--) {
			ReactorTank from = stages.get(s).tank;
			ReactorTank to = stages.get(s + 1).tank;
			int budget = flood;
			for (FluidStack stack : List.copyOf(from.getFluids())) {
				if (!Miscibility.isGas(stack)) {
					continue;
				}
				int want = stack.getAmount();
				int n = move(from, to, stack, Math.min(Math.min(want, budget), gasRoom(to)));
				budget -= n;
				moved |= n > 0;
				flooded |= n < want && budget <= 0;
			}
		}
		if (flooded != flooding) {
			flooding = flooded;
			moved = true;
		}
		if (moved) {
			onContentsChanged();
		}
	}

	private static int move(ReactorTank from, ReactorTank to, FluidStack stack, int amount) {
		if (amount <= 0) {
			return 0;
		}
		amount = Math.min(amount, to.getTankCapacity(0) - to.getTotalAmount());
		if (amount <= 0) {
			return 0;
		}
		FluidStack request = stack.copy();
		request.setAmount(amount);
		FluidStack drawn = from.drain(request, IFluidHandler.FluidAction.SIMULATE);
		if (drawn.isEmpty() || to.fill(drawn, IFluidHandler.FluidAction.SIMULATE) < drawn.getAmount()) {
			return 0;
		}
		drawn = from.drain(request, IFluidHandler.FluidAction.EXECUTE);
		int filled = to.fill(drawn, IFluidHandler.FluidAction.EXECUTE);
		return filled;
	}

	private static int gasRoom(ReactorTank tank) {
		return Math.max(0, (int) (tank.getTankCapacity(0) * GAS_SHARE) - (tank.getTotalAmount() - liquidMb(tank)));
	}

	private static int liquidMb(ReactorTank tank) {
		int mb = 0;
		for (FluidStack stack : tank.getFluids()) {
			if (!Miscibility.isGas(stack)) {
				mb += stack.getAmount();
			}
		}
		return mb;
	}

	public ReactorTank topTank() {
		return stages.isEmpty() ? tank : stages.get(stages.size() - 1).tank;
	}

	// ------------------------------------------------------------ ports

	/** Liquid in at the top, gas in at the bottom; liquid out of the bottom, gas out of the top. */
	@Override
	protected IFluidHandler externalFluidHandler() {
		return new IFluidHandler() {
			private List<FluidStack> listed() {
				List<FluidStack> out = new ArrayList<>(tank.getFluids());
				if (topTank() != tank) {
					topTank().getFluids().stream().filter(Miscibility::isGas).forEach(out::add);
				}
				return out;
			}

			@Override
			public int getTanks() {
				return Math.max(1, listed().size());
			}

			@Override
			public FluidStack getFluidInTank(int index) {
				List<FluidStack> l = listed();
				return index < l.size() ? l.get(index).copy() : FluidStack.EMPTY;
			}

			@Override
			public int getTankCapacity(int index) {
				return tank.getTankCapacity(0);
			}

			@Override
			public boolean isFluidValid(int index, FluidStack stack) {
				return tank.isFluidValid(0, stack);
			}

			@Override
			public int fill(FluidStack resource, FluidAction action) {
				if (!Miscibility.isGas(resource)) return topTank().fill(resource, action);
				FluidStack fits = resource.copy();
				fits.setAmount(Math.min(resource.getAmount(), gasRoom(tank)));
				return fits.isEmpty() ? 0 : tank.fill(fits, action);
			}

			@Override
			public FluidStack drain(FluidStack resource, FluidAction action) {
				return (Miscibility.isGas(resource) ? topTank() : tank).drain(resource, action);
			}

			@Override
			public FluidStack drain(int maxDrain, FluidAction action) {
				return tank.drain(maxDrain, action);
			}
		};
	}

	// ------------------------------------------------------------ save / goggles

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		ListTag list = new ListTag();
		for (int i = 0; i < stages.size(); i++) {
			Stage stage = stages.get(i);
			CompoundTag t = new CompoundTag();
			t.putInt("bottom", stage.bottomRing);
			t.putInt("rings", stage.rings);
			t.putBoolean("jacket", stage.jacket);
			if (!Double.isNaN(stage.ph)) {
				t.putDouble("ph", stage.ph);
			}
			if (i > 0) {
				t.put("tank", stage.tank.serializeNBT());
				t.putInt("capacity", stage.tank.getTankCapacity(0));
			}
			list.add(t);
		}
		tag.put("stages", list);
		tag.putBoolean("flooding", flooding);
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		stages.clear();
		ListTag list = tag.getList("stages", Tag.TAG_COMPOUND);
		for (int i = 0; i < list.size(); i++) {
			CompoundTag t = list.getCompound(i);
			ReactorTank stageTank = i == 0 ? tank : new ReactorTank(t.getInt("capacity"), this::onContentsChanged);
			if (i > 0) {
				stageTank.deserializeNBT(t.getCompound("tank"));
				stageTank.setCapacity(t.getInt("capacity"));
			}
			Stage stage = new Stage(t.getInt("bottom"), t.getInt("rings"), stageTank);
			stage.jacket = t.getBoolean("jacket");
			stage.ph = t.contains("ph") ? t.getDouble("ph") : Double.NaN;
			stages.add(stage);
		}
		flooding = tag.getBoolean("flooding");
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
		boolean shown = super.addToGoggleTooltip(tooltip, isPlayerSneaking);
		if (stages.size() > 1) {
			for (int i = stages.size() - 1; i >= 0; i--) {
				Stage stage = stages.get(i);
				String ph = Double.isNaN(stage.ph) || i == 0 ? "-" : String.format(java.util.Locale.ROOT, "%.1f", stage.ph);
				tooltip.add(Component.literal(" ").append(Component.translatable("goggles.chemicaladdon.tower_stage",
					i + 1, stage.tank.getTotalAmount(), stage.tank.getTankCapacity(0), stage.temperature(), ph))
					.withStyle(stage.jacket ? ChatFormatting.AQUA : ChatFormatting.GRAY));
			}
			if (flooding) {
				tooltip.add(Component.literal(" ").append(Component.translatable("goggles.chemicaladdon.tower_flooding"))
					.withStyle(ChatFormatting.GOLD));
			}
		}
		return shown;
	}
}
