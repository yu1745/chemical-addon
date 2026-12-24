package com.yu1745.chemicaladdon.vessel;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.fluid.Miscibility;
import com.yu1745.chemicaladdon.reactor.ReactorTank;
import com.yu1745.chemicaladdon.reactor.SpillLogic;

import net.createmod.catnip.animation.LerpedFloat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;

/**
 * Structure layer shared by every vessel multiblock (U3, extracted verbatim
 * from the M1 reactor controller): hollow W x W x rings shell validated by the
 * {@code chemicaladdon:vessel_walls} tag, master binding of the shell blocks
 * ({@link IMasterBound}), grow/shrink lifecycle, breach-level spill, geometry
 * accessors, fluid-surface render math and the capability proxy. The shape is
 * parameterised by the subclass ({@link #minSize()}/{@link #maxSize()}/
 * {@link #minRings()}/{@link #maxRings()}/{@link #roofMode()}); processing
 * (heating, reactions, filtering, ...) lives in {@link #vesselTick()}.
 *
 * <p>Everything here is a pure migration of the reactor's M1–U1 structure
 * code; the 72-test suite is the safety net. Subclasses must not rename the
 * public accessors — gauges, the decant hose, the renderer and the GameTests
 * call them directly.
 */
public abstract class VesselBlockEntity extends SmartBlockEntity
	implements StructureAccess, LiquidProcessAccess {

	/**
	 * Interior internals allowlist (U3): extra block types allowed to occupy the
	 * hollow interior without failing validation as {@code INTERIOR_BLOCKED}.
	 * Empty by default — U6 packing/spargers and U4 kiln internals register
	 * here; GameTests add entries to cover the allowlist path.
	 */
	public static final Set<Block> INTERIOR_OVERRIDES = new HashSet<>();

	/** What exactly is wrong with an attempted assembly (for the failure message). */
	public enum AssembleIssue {
		BOTTOM_GAP, TOP_GAP, RING_GAP, INTERIOR_BLOCKED, TOO_SHORT, PARTIAL_TOP
	}

	/** Structured result of an assembly attempt: which face, which issue, where. */
	public record AssembleResult(boolean ok, @Nullable Direction face, @Nullable AssembleIssue issue,
		@Nullable BlockPos issuePos) {
		public static AssembleResult success() {
			return new AssembleResult(true, null, null, null);
		}
	}

	/** Whether the top layer above the wall rings may be sealed. */
	protected enum RoofMode {
		/** Full brick layer = sealed vessel, empty = open-topped, partial = error. */
		OPTIONAL,
		/** Full brick layer required; an empty or partial top is invalid. */
		REQUIRED,
		/** Roofless shape: the layer above the rings is not part of the structure. */
		FORBIDDEN
	}

	protected final ReactorTank tank;
	protected final ItemStackHandler items;
	private LazyOptional<IFluidHandler> fluidCap;
	private LazyOptional<IItemHandler> itemCap;

	/**
	 * Installed shell parts (B1): part id → bound block positions. Recorded
	 * while the shell is bound (assembly events only — never scanned per tick)
	 * and re-derived lazily once after a reload, because a reloaded save holds
	 * the assembled geometry but no part bookkeeping.
	 */
	private final Map<ResourceLocation, List<BlockPos>> shellParts = new LinkedHashMap<>();
	/** All bound shell parts, including parts that are misplaced or not submerged. */
	private final Set<ResourceLocation> boundParts = new java.util.LinkedHashSet<>();
	/** True until the part bookkeeping has been (re-)recorded for the current assembly. */
	private boolean shellPartsDirty = true;
	/** Weakest-block rating of the casing materials, recorded with the shell parts. */
	private ShellMaterial.Profile shellProfile = ShellMaterial.Profile.NONE;

	protected boolean assembled = false;
	protected boolean open = false; // open-topped (interior visible) vs sealed
	protected int size = 0; // shell footprint W (W x W base, 0 = not assembled)
	protected int height = 0; // interior ring-layer count; interior is (W-2)^2 x height
	protected int ringLayer = 0; // which ring layer the controller sits on (0 = bottom)
	@Nullable
	protected Direction inward = null; // direction from the controller into the vessel
	// progressive fluid spill after structural breakage (one source per few ticks)
	private final List<FluidStack> pendingSpill = new ArrayList<>();
	@Nullable
	private BlockPos spillLeakPos = null;
	private int spillTimer = 0;

	/**
	 * Client-side fluid surface animation: chases the ABSOLUTE surface height in
	 * blocks (fill × interior height), NOT the fill fraction. Create's FluidTank
	 * can chase the fraction because its geometry never changes — a vessel's
	 * height/capacity changes on brick break/place (shrink/extend) while the
	 * amount stays put, and a fraction chase would blend the old fraction with
	 * the new height mid-transition, twitching a surface that never physically
	 * moved. Null until first client use so the animation starts AT the true
	 * surface instead of rising from the floor on chunk load.
	 */
	private LerpedFloat renderedLevel;

	protected VesselBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, int initialCapacity,
		int itemSlots) {
		super(type, pos, state);
		this.tank = new ReactorTank(initialCapacity, this::onContentsChanged);
		this.items = new ItemStackHandler(itemSlots) {
			@Override
			protected void onContentsChanged(int slot) {
				VesselBlockEntity.this.onContentsChanged();
			}
		};
		this.fluidCap = LazyOptional.of(this::externalFluidHandler);
		this.itemCap = LazyOptional.of(() -> items);
	}

	// ------------------------------------------------------------ shape hooks

	/** Shell footprint bounds (W x W base). */
	protected abstract int minSize();

	protected abstract int maxSize();

	/** Interior ring-layer bounds (shell height minus floor and ceiling). */
	protected abstract int minRings();

	protected abstract int maxRings();

	protected RoofMode roofMode() {
		return RoofMode.OPTIONAL;
	}

	/** Tank capacity in mB for an assembled shell of footprint w and ring count rings. */
	protected abstract int capacityFor(int w, int rings);

	/**
	 * May this state occupy the hollow interior without failing validation?
	 * Default: air or fluid (a fluid poured before sealing is absorbed, not a
	 * blocker). {@link #INTERIOR_OVERRIDES} adds block types on top.
	 */
	protected boolean isInteriorAllowed(BlockState state) {
		return state.isAir() || !state.getFluidState().isEmpty() || INTERIOR_OVERRIDES.contains(state.getBlock());
	}

	/** Legacy save migration: derive the footprint W from a pre-geometry capacity tag. */
	protected int legacySizeFromCapacity(int capacityMb) {
		return 0;
	}

	/** Called on every successful assembly adoption (initial, extension, shrink). */
	protected abstract void onAssembled();

	/** Called when the structure is invalidated (subclass resets process state). */
	protected abstract void onStructureInvalidated();

	/** Sync the controller blockstate's open/sealed variant after adoption. */
	protected void applyOpenState(boolean topOpen) {}

	// ------------------------------------------------------------------ tick

	@Override
	public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
		// no behaviours yet (gauges/ValueSettings live on their own blocks)
	}

	@Override
	public void tick() {
		super.tick();
		if (level == null) {
			return;
		}
		if (level.isClientSide) {
			if (renderedLevel == null) {
				// first frame after the client learned of the vessel: start AT the
				// true surface (no rise-from-floor on chunk load / dimension entry)
				renderedLevel = LerpedFloat.linear().startWithValue(targetRenderedLevel());
			}
			// chase the ABSOLUTE surface height (see renderedLevel): a capacity
			// change with the amount unchanged (shrink on brick break, regrow on
			// placement) leaves this target exactly where it was, so the surface
			// only eases when fluid actually moves
			renderedLevel.chase(targetRenderedLevel(), 0.5, LerpedFloat.Chaser.EXP);
			renderedLevel.tickChaser();
			clientTick();
			return;
		}
		tickSpill();
		vesselTick();
	}

	/** Client-side visuals of the assembled vessel (particles); synced state only. */
	protected void clientTick() {
	}

	/** Server-side processing of the assembled vessel (heat / reactions / filtering). */
	protected void vesselTick() {
	}

	/** One source block trickles out of the breach every few ticks. */
	private void tickSpill() {
		if (pendingSpill.isEmpty()) {
			return;
		}
		if (++spillTimer % 5 != 0) {
			return;
		}
		SpillLogic.tryPlaceOne(level, spillLeakPos != null ? spillLeakPos : worldPosition, pendingSpill);
	}

	protected void onContentsChanged() {
		setChanged();
		if (level != null && !level.isClientSide) {
			sync();
		}
	}

	protected void sync() {
		if (level != null && !level.isClientSide) {
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
			// sendBlockUpdated does NOT carry BE nbt; push an explicit update packet
			// so the client BE (tank contents, structure state) refreshes
			if (level instanceof ServerLevel serverLevel) {
				ClientboundBlockEntityDataPacket packet = ClientboundBlockEntityDataPacket.create(this);
				serverLevel.getServer().getPlayerList()
					.broadcast(null, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), 64.0,
						serverLevel.dimension(), packet);
			}
		}
	}

	// -------------------------------------------------------- assembly engine

	/**
	 * Validates the hollow W x W x rings brick shell (largest complete cuboid
	 * wins — Tinkers smeltery style) and returns a structured result: on
	 * failure, the face that progressed furthest, the first broken spot on that
	 * face and its position. The controller sits in the middle of one wall and
	 * may be placed on ANY ring layer (the floor is k+1 layers below it); the
	 * interior is (W-2)^2 x rings and must be air, fluid or an allowlisted
	 * internal ({@link #isInteriorAllowed}).
	 */
	public AssembleResult tryAssemble() {
		return tryAssemble(maxRings(), Integer.MAX_VALUE, false);
	}

	/**
	 * {@link #tryAssemble()} with bounds used by the shrink path:
	 * {@code maxRings} caps the candidate interior height (a removed ceiling brick
	 * must shrink the vessel, not grow it), {@code ignoreAboveY} (controller-
	 * relative) marks the discarded top zone — layers at/above it are skipped
	 * entirely (their bricks become stray, outside the shell) and a candidate whose
	 * ceiling lies there is treated as open-topped. {@code allowShrink} gates
	 * adopting a SMALLER shell: only the removal path may shrink — a placement
	 * (sealing a half-finished ceiling) must never yank the vessel back down
	 * (that would flicker the height while building taller).
	 */
	private AssembleResult tryAssemble(int ringsCap, int ignoreAboveY, boolean allowShrink) {
		if (level == null || level.isClientSide) {
			return new AssembleResult(false, null, AssembleIssue.BOTTOM_GAP, null);
		}

		AssembleResult best = null;
		int bestProgress = -1;

		for (Direction inward : new Direction[] { Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST }) {
			Direction side = inward.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;

			// try the largest shell first: widest W first, then tallest ring count
			// (the shrink path caps the candidate rings via ringsCap)
			for (int w = maxSize(); w >= minSize(); w--) {
				int half = (w - 1) / 2;
				int sStart = -half;
				int sEnd = sStart + w - 1;
				for (int rings = Math.min(ringsCap, maxRings()); rings >= minRings(); rings--) {
					// the controller may sit on ANY ring layer (Tinkers-style): k = its
					// layer counting up from the floor, so the floor is k+1 below it
					for (int k = 0; k < rings; k++) {
						int bottomY = -k - 1;
						int ringY0 = -k;
						int ringY1 = rings - 1 - k;
						int topY = rings - k;

						boolean ok = true;
						int progress = 0;
						AssembleIssue firstIssue = null;
						BlockPos firstIssuePos = null;

						// bottom layer: full w x w of shell blocks
						for (int s = sStart; s <= sEnd && ok; s++) {
							for (int d = 0; d <= w - 1 && ok; d++) {
								BlockPos p = cell(s, d, bottomY, side, inward);
								if (!level.getBlockState(p).is(ChemicalAddon.VESSEL_WALLS)) {
									ok = false;
									firstIssue = AssembleIssue.BOTTOM_GAP;
									firstIssuePos = p;
								}
							}
						}
						if (ok) {
							progress++;
						}

						// ring layers ringY0..ringY1: the shell wall (s at either end, d=0/w-1)
						// must be a vessel block and the interior hollow; (y=0,s=0,d=0) is
						// the controller on its own layer
						for (int y = ringY0; y <= ringY1 && ok; y++) {
							if (y >= ignoreAboveY) {
								progress++; // discarded layer: counts as present, no checks
								continue;
							}
							boolean layerIsRing = true;
							for (int s = sStart; s <= sEnd && layerIsRing; s++) {
								for (int d = 0; d <= w - 1 && layerIsRing; d++) {
									if (y == 0 && s == 0 && d == 0) {
										continue; // the controller itself
									}
									BlockPos p = cell(s, d, y, side, inward);
									boolean wall = s == sStart || s == sEnd || d == 0 || d == w - 1;
									if (!wall) {
										BlockState interior = level.getBlockState(p);
										// interior must be hollow: only air, fluid or an
										// allowlisted internal is allowed. A fluid already sitting
										// inside (e.g. water poured before sealing) must NOT block
										// assembly — it is absorbed into the tank below.
										if (!isInteriorAllowed(interior)) {
											layerIsRing = false; // a solid block occupies the interior
											firstIssue = AssembleIssue.INTERIOR_BLOCKED;
											firstIssuePos = p;
										}
									} else if (!level.getBlockState(p).is(ChemicalAddon.VESSEL_WALLS)) {
											layerIsRing = false;
											firstIssue = AssembleIssue.RING_GAP;
											firstIssuePos = p;
										}
								}
							}
							if (layerIsRing) {
								progress++;
							} else {
								ok = false;
							}
						}

						// top layer: fully sealed (w*w blocks) or fully open — or not part
						// of the shape at all (FORBIDDEN roof), or discarded (shrink zone)
						boolean topOpen = false;
						if (ok) {
							if (roofMode() == RoofMode.FORBIDDEN || topY >= ignoreAboveY) {
								// roofless shape or ceiling in the discarded zone (shrink):
								// treat as open, no top-brick checks — bricks there are stray,
								// outside the shell
								topOpen = true;
								progress++;
							} else {
								int topBricks = 0;
								for (int s = sStart; s <= sEnd && ok; s++) {
									for (int d = 0; d <= w - 1 && ok; d++) {
										BlockPos p = cell(s, d, topY, side, inward);
										if (level.getBlockState(p).is(ChemicalAddon.VESSEL_WALLS)) {
											topBricks++;
										} else if (firstIssue == null) {
											firstIssue = AssembleIssue.PARTIAL_TOP;
											firstIssuePos = p;
										}
									}
								}
								if (topBricks == 0) {
									topOpen = true;
									if (roofMode() == RoofMode.REQUIRED) {
										ok = false;
										if (firstIssue == null) {
											firstIssue = AssembleIssue.PARTIAL_TOP;
											firstIssuePos = cell(sStart, 0, topY, side, inward);
										}
									}
								} else if (topBricks != w * w) {
									ok = false; // partially sealed top
								}
								if (ok) {
									progress++;
								}
							}
						}

						if (ok) {
							// A re-validation of a LIVE vessel adopts only strictly larger
							// (extension) or — on the REMOVAL path only — strictly smaller
							// (shrink after a bound brick was removed) shells. A placement
							// must never shrink: sealing a half-finished ceiling would
							// momentarily match a shorter open vessel and yank the height
							// back down (the build flicker). A tie (same volume AND same
							// open state — even a different orientation) keeps the current
							// assembly untouched; an open/sealed change always takes effect
							// (sealing/opening the top is the player's intent). Initial
							// assembly (assembled == false) adopts the largest cuboid.
							int newVol = w * w * rings;
							int curVol = size * size * height;
							if (assembled && newVol == curVol && topOpen == open) {
								// A same-size shell replacement is still a structural event.
								// Rebind the live BEs instead of letting the geometry tie
								// suppress the replacement part's binding.
								rebindCurrentShell();
								return AssembleResult.success();
							}
							if (assembled && newVol < curVol && !allowShrink) {
								return AssembleResult.success(); // placement must never shrink
							}
							boolean wasAssembled = assembled;
							boolean wasOpen = open;
							int oldSize = size;
							int oldHeight = height;
							assembled = true;
							this.inward = inward;
							this.open = topOpen;
							this.size = w;
							this.height = rings;
							this.ringLayer = k;
							onAssembled();
							tank.setCapacity(capacityFor(w, rings));
							if (wasAssembled && !wasOpen && topOpen) {
								// Losing the lid is still a pressure-boundary failure even when
								// the remaining shell is a valid open vessel. Gas cannot survive
								// this sealed -> open re-adoption; liquids remain governed by the
								// normal capacity/overflow rules below.
								tank.ventGases();
							}
							if (wasAssembled) {
								// re-bind: clear old-shell masters first so bricks that fell OUT
								// of the (shrunk) shell stop proxying capabilities — bindBricks
								// below re-binds the new shell (extension re-binds harmlessly).
								// The radius must cover the shell's vertical extent too (floor
								// is ringLayer+1 below the controller, ceiling rings-ringLayer
								// above): a footprint-only radius misses old floor/ceiling
								// bricks on tall narrow vessels (height > size)
								clearShellMasters(Math.max(Math.max(oldSize, w), Math.max(oldHeight, rings)) + 1);
							} else {
								// coming back from a break: the shell is intact again — stop
								// any leftover trickle from the breach (a repaired vessel must
								// not keep leaking). An extension of a live vessel keeps its
								// (empty) spill state untouched.
								pendingSpill.clear();
								spillLeakPos = null;
								spillTimer = 0;
							}
							// §D: rebuilt smaller than the retained contents -> the excess is
							// turned back into physical fluid (progressive trickle from the new
							// interior top), so the vessel never sits wedged in a permanent
							// over-capacity OUTPUT_FULL state
							int newCap = tank.getTankCapacity(0);
							int nowTotal = tank.getTotalAmount();
							if (nowTotal > newCap) {
								int overflowMb = nowTotal - newCap;
								List<FluidStack> overflow = new ArrayList<>();
								for (FluidStack stack : new ArrayList<>(tank.getFluids())) {
									int take = (int) Math.floor(stack.getAmount() * (double) overflowMb / nowTotal);
									if (take > 0) {
										FluidStack out = stack.copy();
										out.setAmount(take);
										overflow.add(out);
										stack.shrink(take);
									}
								}
								tank.pruneEmpty();
								pendingSpill.addAll(SpillLogic.queueFluids(overflow));
								spillLeakPos = topCenter(w, rings, inward);
								spillTimer = 4;
								SpillLogic.tryPlaceOne(level, spillLeakPos, pendingSpill);
							}
							bindBricks(worldPosition, inward, side, w, rings);
							// absorb any fluid already sitting in the interior (e.g. water poured
							// before the last brick closed the shell) into the tank — source blocks
							// become tank contents, flowing fluids simply evaporate. Without this a
							// sealed vessel would trap fluid invisibly inside (open-top absorption
							// only runs while the top is open).
							absorbInteriorOnAssemble(side, inward, w, sStart, sEnd, ringY0, ringY1);
							applyOpenState(topOpen);
							setChanged();
							sync();
							return AssembleResult.success();
						}
						// keep the failure diagnostic that progressed furthest
						if (progress > bestProgress) {
							bestProgress = progress;
							best = new AssembleResult(false, inward, firstIssue, firstIssuePos);
						}
					}
				}
			}
		}
		return best != null ? best : new AssembleResult(false, Direction.NORTH, AssembleIssue.TOO_SHORT, null);
	}

	/** World position of a shell cell (s, d, y) relative to the controller. */
	private BlockPos cell(int s, int d, int y, Direction side, Direction inward) {
		return worldPosition.offset(side.getStepX() * s + inward.getStepX() * d, y,
			side.getStepZ() * s + inward.getStepZ() * d);
	}

	/**
	 * §A: re-validate after a structural block was placed near an assembled
	 * vessel. The placed block may have completed a larger shell — adopt the
	 * result only when it is strictly larger (grow, never shrink or re-orient);
	 * {@link #tryAssemble} enforces that, and never spills on success, so the
	 * contents carry over untouched. Blocks far outside the shell's reach are
	 * rejected cheaply (a stray brick must not trigger a full re-validation).
	 */
	public boolean tryExtend(BlockPos placedPos) {
		if (level == null || level.isClientSide || !assembled) {
			return false;
		}
		// fast reject: the placed block must be within one block of the current
		// shell's bounding box to be able to complete a larger cuboid
		int reach = Math.max(size, height) + 2;
		if (Math.abs(placedPos.getX() - worldPosition.getX()) > reach
			|| Math.abs(placedPos.getY() - worldPosition.getY()) > reach
			|| Math.abs(placedPos.getZ() - worldPosition.getZ()) > reach) {
			return false;
		}
		return tryAssemble().ok();
	}

	/**
	 * §D: leak point for an overflow after rebuilding smaller — the top-centre
	 * of the (new) shell's interior, so the excess pours over the rim (open top)
	 * or seeps from the seam (sealed top; {@code SpillLogic.findFreeSpot} walks
	 * outward from the occupied cap block).
	 */
	private BlockPos topCenter(int w, int rings, Direction inward) {
		int dMid = (w - 1) / 2;
		return worldPosition.offset(inward.getStepX() * dMid, rings - ringLayer, inward.getStepZ() * dMid);
	}

	/**
	 * A bound shell block was removed. Before giving up on the vessel, try to
	 * keep it going at the least destructive step:
	 * 1) any legal (smaller or open-changed) shell from a full re-validation;
	 * 2) a CEILING brick removed -> the vessel stays the SAME height and simply
	 *    becomes open-topped (the ceiling layer is discarded, its bricks become
	 *    stray) — the height of a vessel is its ring count, not its lid;
	 * 3) a top RING brick removed -> shrink one ring (lower the vessel);
	 * 4) otherwise the shell has no legal remainder -> full de-assembly (§B
	 *    breach-level spill). Contents survive 1-3 (over-capacity overflows, §D).
	 */
	public void handleStructuralBlockRemoved(BlockPos removedPos) {
		if (level == null || level.isClientSide || !assembled) {
			return;
		}
		// 1) any legal shell from a full re-validation (smaller, or tie-with-open-change)
		if (tryAssemble(maxRings(), Integer.MAX_VALUE, true).ok()) {
			return;
		}
		// 2) ceiling brick removed -> same height, open-topped (discard only the lid
		// layer, keep every ring); no height change, no de-assembly
		int ceilingLine = height - ringLayer; // controller-relative y of the ceiling layer
		if (tryAssemble(height, ceilingLine, true).ok()) {
			return;
		}
		// 3) top ring brick removed -> drop the ceiling + highest ring (lower by one)
		if (tryShrink()) {
			return;
		}
		// 4) nothing legal remains -> full de-assembly with breach-level spill
		invalidateStructure(removedPos);
	}

	/**
	 * Swap one bound shell cell for another wall block in place (e.g. a casing for
	 * glass) without touching the structure: the vessel stays assembled with its
	 * contents, the cell is re-bound and the shell rating re-read. False when the
	 * cell is not part of this assembled vessel or the replacement is not a wall block.
	 */
	public boolean replaceShellBlock(BlockPos pos, BlockState replacement) {
		if (level == null || level.isClientSide || !assembled || !replacement.is(ChemicalAddon.VESSEL_WALLS)
			|| !(level.getBlockEntity(pos) instanceof IMasterBound bound) || !worldPosition.equals(bound.getMasterPos())) {
			return false;
		}
		com.yu1745.chemicaladdon.reactor.ShellConversion.whileConverting(() ->
			level.setBlock(pos, Block.updateFromNeighbourShapes(replacement, level, pos), Block.UPDATE_ALL));
		rebindCurrentShell();
		notifyUpdate();
		return true;
	}

	/**
	 * Shrink the vessel by one interior ring: the ceiling layer and the highest
	 * ring layer are treated as discarded (their bricks become stray, out of the
	 * shell) and the remaining shell is re-validated as an open-topped vessel one
	 * ring shorter. Adopts the largest legal result (w unchanged usually), so
	 * removing a top brick lowers the vessel instead of destroying it.
	 */
	private boolean tryShrink() {
		if (height <= 1) {
			return false; // already minimal height (a 3x3x3 has a single ring)
		}
		// controller-relative y of the new ceiling; everything at/above is discarded
		int dropLine = height - 1 - ringLayer;
		return tryAssemble(height - 1, dropLine, true).ok();
	}

	/** Clears master pointers on every brick within a box around the controller. */
	private void clearShellMasters(int radius) {
		if (level == null) {
			return;
		}
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dy = -radius; dy <= radius; dy++) {
				for (int dz = -radius; dz <= radius; dz++) {
					if (level.getBlockEntity(worldPosition.offset(dx, dy, dz)) instanceof IMasterBound bound
						&& worldPosition.equals(bound.getMasterPos())) { // a neighbour's shell stays bound
						bound.setMaster(null);
						setChamfer(worldPosition.offset(dx, dy, dz), 0);
					}
				}
			}
		}
	}

	/** Rebind the current geometry after a shell BE was replaced in-place. */
	private void rebindCurrentShell() {
		if (!assembled || inward == null || level == null) {
			return;
		}
		Direction side = inward.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
		bindBricks(worldPosition, inward, side, size, height);
	}

	/**
	 * Binds every structural shell block (any block in the vessel_walls tag —
	 * brick, glass, gauges, the B1 stirring head, ...) to this controller so it
	 * proxies capabilities and can report breakage, and records the shell parts
	 * installed in the structure (B1). The y range is controller-RELATIVE and
	 * must follow the controller's ring layer k: floor at -k-1, ceiling at
	 * rings-k. A hard-coded -1..rings (k=0 assumption) leaves the floor unbound
	 * when the controller is mounted higher — the decant hose scans down the
	 * interior column and falls through the unbound floor, never finding the
	 * vessel. Roofless shapes (FORBIDDEN) stop at the top of the wall ring:
	 * blocks above the rim are not part of the structure.
	 */
	private void bindBricks(BlockPos masterPos, Direction inward, Direction side, int w, int rings) {
		if (level == null) {
			return;
		}
		shellParts.clear(); // re-adoption replaces the recorded parts wholesale
		boundParts.clear();
		Set<ShellMaterial> materials = EnumSet.noneOf(ShellMaterial.class);
		forEachShellCell(side, inward, w, rings, shellCell -> {
			// vanilla copper / bricks become their framed casing once the shell validates
			com.yu1745.chemicaladdon.reactor.ShellConversion.convertInPlace(level, shellCell.pos());
			setChamfer(shellCell.pos(), shellCell.corner());
			bindBrick(shellCell.pos(), masterPos);
			if (level.getBlockEntity(shellCell.pos()) instanceof IShellPartEntity part) {
				boundParts.add(part.partId());
			}
			recordShellPart(shellCell);
			recordShellMaterial(shellCell, materials);
		});
		shellProfile = ShellMaterial.Profile.of(materials);
		shellPartsDirty = false;
	}

	/** A structural shell cell offered to binding / part bookkeeping. */
	private record ShellCell(BlockPos pos, boolean roofPlane, int corner) {
	}

	/** Round off (or square back) a casing on a vertical corner column; other shell blocks are left alone. */
	private void setChamfer(BlockPos pos, int corner) {
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof com.yu1745.chemicaladdon.reactor.VesselCasingBlock
			&& state.getValue(com.yu1745.chemicaladdon.reactor.VesselCasingBlock.CHAMFER) != corner) {
			level.setBlock(pos, state.setValue(com.yu1745.chemicaladdon.reactor.VesselCasingBlock.CHAMFER, corner),
				Block.UPDATE_CLIENTS);
		}
	}

	/** Chamfer index (see {@code VesselCasingBlock.CHAMFER}) of the outer corner a world step points at. */
	private static int cornerOf(int dx, int dz) {
		return dx > 0 ? (dz > 0 ? 1 : 4) : (dz > 0 ? 2 : 3);
	}

	/**
	 * Walk every structural cell of the shell (floor, rings, roof plane). The
	 * cell carries whether it lies on the roof plane (the ceiling layer —
	 * FORBIDDEN-roof shapes never iterate it, so no cell of a roofless shape is
	 * ever a roof cell).
	 */
	private void forEachShellCell(Direction side, Direction inward, int w, int rings, Consumer<ShellCell> action) {
		int half = (w - 1) / 2;
		int sStart = -half;
		int sEnd = sStart + w - 1;
		int yTop = roofMode() == RoofMode.FORBIDDEN ? rings - 1 - ringLayer : rings - ringLayer;
		int roofRelY = rings - ringLayer;
		for (int s = sStart; s <= sEnd; s++) {
			for (int d = 0; d <= w - 1; d++) {
				for (int y = -ringLayer - 1; y <= yTop; y++) {
					// skip only the controller cell itself — the shell blocks directly
					// above/below the controller (same s/d column, y != 0) are real wall
					// blocks and must be bound too (a gauge mounted there read nothing)
					if (s == 0 && d == 0 && y == 0) {
						continue;
					}
					int corner = 0;
					if ((s == sStart || s == sEnd) && (d == 0 || d == w - 1)) {
						int ss = s == sEnd ? 1 : -1;
						int dd = d == w - 1 ? 1 : -1;
						corner = cornerOf(ss * side.getStepX() + dd * inward.getStepX(), ss * side.getStepZ() + dd * inward.getStepZ());
					}
					action.accept(new ShellCell(cell(s, d, y, side, inward), y == roofRelY, corner));
				}
			}
		}
	}

	/** Every shell block of the assembled vessel except the controller. */
	public void forEachShellPosition(Consumer<BlockPos> action) {
		if (assembled && inward != null) {
			Direction side = inward.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
			forEachShellCell(side, inward, size, height, shellCell -> action.accept(shellCell.pos()));
		}
	}

	private void bindBrick(BlockPos pos, @Nullable BlockPos masterPos) {
		if (level == null) {
			return;
		}
		if (level.getBlockEntity(pos) instanceof IMasterBound bound) {
			bound.setMaster(masterPos);
		}
	}

	/**
	 * Absorbs fluid already sitting in the interior into the tank, called once on
	 * successful assembly. Source blocks become tank contents (1000 mB each);
	 * flowing (spreading) fluids carry no volume and are simply cleared to air so
	 * they don't linger invisibly inside a sealed shell. Allowlisted solid
	 * internals are skipped. Runs for both open and sealed vessels.
	 */
	private void absorbInteriorOnAssemble(Direction side, Direction inward, int w,
		int sStart, int sEnd, int ringY0, int ringY1) {
		if (level == null) {
			return;
		}
		for (int y = ringY0; y <= ringY1; y++) {
			for (int s = sStart + 1; s <= sEnd - 1; s++) { // interior columns (skip the two wall columns)
				for (int d = 1; d <= w - 2; d++) {          // interior depth  (skip the two wall layers)
					BlockPos p = cell(s, d, y, side, inward);
					BlockState bs = level.getBlockState(p);
					if (bs.isAir()) {
						continue;
					}
					net.minecraft.world.level.material.FluidState fs = bs.getFluidState();
					if (fs.isEmpty()) {
						continue; // allowlisted internal or a solid that slipped through; skip
					}
					if (fs.isSource()) {
						int filled = tank.fill(new FluidStack(fs.getType(), 1000), IFluidHandler.FluidAction.EXECUTE);
						if (filled == 1000) {
							level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
						}
					} else {
						// flowing fluid: no volume to absorb, just clear it
						level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
					}
				}
			}
		}
	}

	public void invalidateStructure(@Nullable BlockPos leakPos) {
		if (assembled) {
			boolean wasSealed = !open;
			assembled = false;
			int oldSize = size;
			if (inward != null) {
				Direction side0 = inward.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
				forEachShellCell(side0, inward, size, height, c -> setChamfer(c.pos(), 0)); // corners square up again
			}
			shellParts.clear(); // B1/B2: parts leave with the structure
			shellProfile = ShellMaterial.Profile.NONE;
			boundParts.clear();
			shellPartsDirty = true;
			// §C: keep size/height/inward as lastGeometry — the remaining lower shell
			// still stands and the residual fluid surface must keep rendering while
			// the vessel is de-assembled (see the renderer guard). All logical paths
			// (reactions, absorption, capability proxy) are gated on isAssembled(), so
			// the retained geometry only feeds rendering.
			onStructureInvalidated();
			// contents become physical again: items drop, fluids pour out of the breach.
			// §B: breach-level spill — only the fluid above the breach height pours
			// out; the portion below stays in the tank (auto-lowered surface, recovered
			// on rebuild). Breaking the controller itself keeps nothing: its NBT dies
			// with the block, so a retained remainder would silently vanish — fall
			// back to a full physical spill.
			BlockPos breach = leakPos != null ? leakPos : worldPosition;
			SpillLogic.spillItems(level, breach, items);
			pendingSpill.clear();
			if (wasSealed) {
				tank.ventGases(); // a broken pressure boundary cannot retain a gas inventory
			}
			int total = tank.getTotalAmount();
			if (total <= 0 || height <= 0 || breach.equals(worldPosition)) {
				// full spill: empty tank, no interior, or the controller itself broke
				pendingSpill.addAll(SpillLogic.queueFluids(tank)); // sub-bucket remainder lost by design
			} else {
				// interior ring the breach sits on (controller is on ringLayer; the ring
				// below it holds the fluid that survives — one full layer per ring)
				int ring = Math.max(0, Math.min(height, breach.getY() - worldPosition.getY() + ringLayer));
				int keepMb = (int) ((long) tank.getTankCapacity(0) * ring / height);
				int spillMb = Math.max(0, total - keepMb);
				if (spillMb >= total) {
					pendingSpill.addAll(SpillLogic.queueFluids(tank)); // bottom breach: drains everything
				} else if (spillMb > 0) {
					// proportional split preserves every phase's ratio (gases included)
					List<FluidStack> spilled = new ArrayList<>();
					for (FluidStack stack : new ArrayList<>(tank.getFluids())) {
						int take = (int) Math.floor(stack.getAmount() * (double) spillMb / total);
						if (take > 0) {
							FluidStack out = stack.copy();
							out.setAmount(take);
							spilled.add(out);
							stack.shrink(take);
						}
					}
					tank.pruneEmpty();
					pendingSpill.addAll(SpillLogic.queueFluids(spilled));
				}
				// spillMb == 0 (breach at/above the surface): keep everything
			}
			spillLeakPos = breach;
			spillTimer = 4; // first source appears almost immediately
			SpillLogic.tryPlaceOne(level, breach, pendingSpill);
			// clear master pointers on nearby shell blocks so they stop proxying
			// (radius covers the vertical extent too — height is retained as
			// lastGeometry here, so a tall vessel's floor/ceiling bricks are reached)
			clearShellMasters(Math.max(oldSize, height) + 1);
			setChanged();
			sync();
		}
	}

	// ------------------------------------------------------ geometry accessors

	public boolean isAssembled() {
		return assembled;
	}

	@Override
	public BlockPos getStructurePos() {
		return worldPosition;
	}

	/**
	 * Derive the A2 capability snapshot from the already-authoritative geometry
	 * fields.  Keeping this derived avoids another persisted representation that
	 * could drift from the legacy structure/NBT state.
	 *
	 * <p>B1: the snapshot additionally carries the installed shell parts and a
	 * live agitation reading. Both are conditioned on the part being
	 * <i>effective</i> (bound to this assembled vessel and actually running — a
	 * stationary or overstressed stirring head contributes nothing), so a recipe
	 * gating on {@code AGITATED} or {@code requiredParts: stirring_head}
	 * demands a working head, not a decorative block.</p>
	 */
	@Override
	public StructureCapabilities getStructureCapabilities() {
		if (!assembled) {
			return StructureCapabilities.unassembled();
		}
		ensureShellPartsScanned();
		Set<ProcessCapability> capabilities = EnumSet.of(ProcessCapability.MIXED_VOLUME,
			open ? ProcessCapability.OPEN_TOP : ProcessCapability.SEALED);
		Set<ResourceLocation> activeParts = new java.util.LinkedHashSet<>();
		Set<ProcessCapability> partCapabilities = EnumSet.noneOf(ProcessCapability.class);
		for (List<BlockPos> positions : shellParts.values()) {
			for (BlockPos pos : positions) {
				if (level != null && level.getBlockEntity(pos) instanceof IShellPartEntity part
					&& part.isPartEffective()) {
					activeParts.add(part.partId());
					partCapabilities.addAll(part.effectiveCapabilities());
				}
			}
		}
		capabilities.addAll(partCapabilities);
		if (effectiveAgitation() > 0f) {
			capabilities.add(ProcessCapability.AGITATED);
		}
		return StructureCapabilities.of(capabilities, tank.getTankCapacity(0), size, height, ringLayer,
			activeParts, boundParts, this::effectiveAgitation).withShell(shellProfile);
	}

	/**
	 * Live normalized effective agitation (0..1) delivered by the installed shell
	 * parts (B1 stirring head; the strongest contribution wins). Reads the bound
	 * part BEs at their recorded positions — no whole-structure scan.
	 */
	public float effectiveAgitation() {
		ensureShellPartsScanned();
		float best = 0f;
		for (List<BlockPos> positions : shellParts.values()) {
			for (BlockPos pos : positions) {
				if (level != null && level.getBlockEntity(pos) instanceof IShellPartEntity part
					&& part.isPartEffective()) {
					best = Math.max(best, part.effectiveAgitation());
				}
			}
		}
		return best;
	}

	/**
	 * Re-record the part bookkeeping once after a reload (a reloaded save holds
	 * the assembled geometry but no in-memory part map). No-op once recorded;
	 * assembly re-records directly via {@link #bindBricks}.
	 */
	private void ensureShellPartsScanned() {
		if (!shellPartsDirty || level == null || level.isClientSide || !assembled || inward == null) {
			return;
		}
		Direction side = inward.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
		shellParts.clear();
		boundParts.clear();
		Set<ShellMaterial> materials = EnumSet.noneOf(ShellMaterial.class);
		forEachShellCell(side, inward, size, height, shellCell -> {
			if (level.getBlockEntity(shellCell.pos()) instanceof IShellPartEntity part) {
				boundParts.add(part.partId());
			}
			recordShellPart(shellCell);
			recordShellMaterial(shellCell, materials);
		});
		shellProfile = ShellMaterial.Profile.of(materials);
		shellPartsDirty = false;
	}

	private void recordShellMaterial(ShellCell shellCell, Set<ShellMaterial> materials) {
		if (level != null && level.getBlockState(shellCell.pos()).getBlock() instanceof ShellMaterialSource source) {
			materials.add(source.shellMaterial());
		}
	}

	/**
	 * Goggle lines for the shell rating: materials, temperature ceiling, pressure
	 * rating and the media the weakest casing is vulnerable to.
	 */
	protected void addShellGoggle(List<net.minecraft.network.chat.Component> tooltip, String spacing) {
		ShellMaterial.Profile profile = getShellProfile();
		if (profile.isEmpty()) {
			return;
		}
		net.minecraft.network.chat.MutableComponent names = net.minecraft.network.chat.Component.empty();
		boolean first = true;
		for (ShellMaterial m : profile.materials()) {
			if (!first) names.append(" / ");
			names.append(net.minecraft.network.chat.Component.translatable(m.langKey()));
			first = false;
		}
		tooltip.add(net.minecraft.network.chat.Component.literal(spacing)
			.append(net.minecraft.network.chat.Component.translatable("goggles.chemicaladdon.shell", names))
			.withStyle(net.minecraft.ChatFormatting.GRAY));
		tooltip.add(net.minecraft.network.chat.Component.literal(spacing + " ")
			.append(net.minecraft.network.chat.Component.translatable("goggles.chemicaladdon.shell.rating",
				profile.maxTemperatureC()))
			.withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
		if (!profile.weaknesses().isEmpty()) {
			net.minecraft.network.chat.MutableComponent weak = net.minecraft.network.chat.Component.empty();
			first = true;
			for (ShellMaterial.Hazard h : profile.weaknesses()) {
				if (!first) weak.append("、");
				weak.append(net.minecraft.network.chat.Component.translatable(h.langKey()));
				first = false;
			}
			tooltip.add(net.minecraft.network.chat.Component.literal(spacing + " ")
				.append(net.minecraft.network.chat.Component.translatable("goggles.chemicaladdon.shell.weak", weak))
				.withStyle(net.minecraft.ChatFormatting.GOLD));
		}
	}

	/** Corroded casings of the shell: how many, and the worst stage (0..3). */
	public record ShellDamage(int damaged, int worstStage) {}

	/**
	 * Deepen corrosion on one random casing whose material is vulnerable to any of
	 * the attacking media; a casing already at the worst stage is perforated
	 * (removed, so the vessel breaches and spills). Returns the material hit, or
	 * null when no casing is vulnerable.
	 */
	public ShellMaterial corrodeOneCasing(java.util.Set<ShellMaterial.Hazard> attacking) {
		if (!assembled || inward == null || level == null || level.isClientSide) {
			return null;
		}
		java.util.List<BlockPos> candidates = new java.util.ArrayList<>();
		Direction side = inward.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
		forEachShellCell(side, inward, size, height, shellCell -> {
			if (level.getBlockState(shellCell.pos()).getBlock() instanceof com.yu1745.chemicaladdon.reactor.VesselCasingBlock casing
				&& casing.shellMaterial().weaknesses().stream().anyMatch(attacking::contains)) {
				candidates.add(shellCell.pos());
			}
		});
		if (candidates.isEmpty()) {
			return null;
		}
		BlockPos pos = candidates.get(level.random.nextInt(candidates.size()));
		BlockState state = level.getBlockState(pos);
		var casing = (com.yu1745.chemicaladdon.reactor.VesselCasingBlock) state.getBlock();
		int stage = casing.corrosionStage(state);
		if (stage >= ShellCorrosion.MAX_STAGE) {
			level.destroyBlock(pos, false); // perforated: the existing breach spill takes over
		} else {
			level.setBlock(pos, casing.withCorrosionStage(state, stage + 1), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
		}
		return casing.shellMaterial();
	}

	/** Reads the casings' block states, so it works on the client for the goggles. */
	public ShellDamage shellDamage() {
		if (!assembled || inward == null || level == null) {
			return new ShellDamage(0, 0);
		}
		int[] acc = new int[2];
		Direction side = inward.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
		forEachShellCell(side, inward, size, height, shellCell -> {
			BlockState state = level.getBlockState(shellCell.pos());
			if (state.getBlock() instanceof com.yu1745.chemicaladdon.reactor.VesselCasingBlock casing) {
				int stage = casing.corrosionStage(state);
				if (stage > 0) {
					acc[0]++;
					acc[1] = Math.max(acc[1], stage);
				}
			}
		});
		return new ShellDamage(acc[0], acc[1]);
	}

	/** Weakest-block rating of the assembled shell's casing materials. */
	public ShellMaterial.Profile getShellProfile() {
		if (!assembled) {
			return ShellMaterial.Profile.NONE;
		}
		ensureShellPartsScanned(); // server only; the client keeps the synced profile
		return shellProfile;
	}

	private void recordShellPart(ShellCell shellCell) {
		if (level == null || !(level.getBlockEntity(shellCell.pos()) instanceof IShellPartEntity part)) {
			return;
		}
		if (part.requiresRoofPlane() && !shellCell.roofPlane()) {
			// B1 placement rule: a roof-penetrating part (the stirring head) placed
			// in a wall/floor cell stays a bound shell block but is NOT an installed
			// part — it never publishes its part id, AGITATED or agitation
			return;
		}
		shellParts.computeIfAbsent(part.partId(), id -> new ArrayList<>()).add(shellCell.pos());
	}

	/** mB still queued to pour out of the breach (server-side spill state; tests/debug). */
	public int getPendingSpillAmount() {
		int total = 0;
		for (FluidStack f : pendingSpill) {
			total += f.getAmount();
		}
		return total;
	}

	/**
	 * The interior (fluid surface + floating items) renders up to 7 blocks away
	 * from the controller block. Without an expanded render bounding box, MC's
	 * frustum cull tests only the controller's own 1×1×1 cell — so the moment the
	 * controller leaves the viewport (even with the fluid surface still on
	 * screen) the whole BE is culled and the contents vanish. Cover the entire
	 * shell footprint (Create FluidTank pattern, FluidTankBlockEntity:372).
	 */
	@Override
	protected AABB createRenderBoundingBox() {
		// §C: a broken-but-not-empty vessel keeps rendering its residual surface
		// in the remaining shell, so the box must stay as large as the last
		// assembly (size/height/inward are retained on invalidation as lastGeometry).
		if ((!assembled && tank.getTotalAmount() <= 0) || size < minSize() || inward == null) {
			return super.createRenderBoundingBox();
		}
		// controller sits at the wall centre (s=0, d=0, k-th ring). The shell
		// spans s ∈ [-(half), +half] along the wall axis, d ∈ [0, size-1] inward,
		// and the controller can be on any ring layer k ∈ [0, rings-1] — so y may
		// extend up to (height+1) below and above the controller. Cover the worst
		// case in every axis; frustum tests are cheap.
		Direction side = inward.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
		int half = (size - 1) / 2;
		int reach = size - 1; // 0..size-1 blocks of shell in the inward/±side directions
		int dy = height + 1;  // floor below / ceiling above the controller's layer
		int minX = worldPosition.getX() - half;
		int maxX = worldPosition.getX() + half;
		int minZ = worldPosition.getZ() - half;
		int maxZ = worldPosition.getZ() + half;
		if (side.getAxis() == Direction.Axis.X) {
			minX = worldPosition.getX() - half;
			maxX = worldPosition.getX() + half;
			minZ = worldPosition.getZ();
			maxZ = worldPosition.getZ() + reach * inward.getStepZ();
			if (inward.getStepZ() < 0) { minZ = worldPosition.getZ() + reach * inward.getStepZ(); maxZ = worldPosition.getZ(); }
		} else {
			minX = worldPosition.getX();
			maxX = worldPosition.getX() + reach * inward.getStepX();
			if (inward.getStepX() < 0) { minX = worldPosition.getX() + reach * inward.getStepX(); maxX = worldPosition.getX(); }
			minZ = worldPosition.getZ() - half;
			maxZ = worldPosition.getZ() + half;
		}
		int minY = worldPosition.getY() - dy;
		int maxY = worldPosition.getY() + dy;
		return new AABB(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1);
	}

	/** Direction from the controller into the vessel interior (for item rendering). */
	@Nullable
	public Direction getInward() {
		return inward;
	}

	@Override
	public int getRingLayer() {
		return ringLayer;
	}

	/** true when the vessel is open-topped (interior visible from above). */
	public boolean isOpen() {
		return open;
	}

	/** Shell footprint W of the assembled cuboid (W x W base; 0 when not assembled). */
	public int getSize() {
		return size;
	}

	/** Interior height in blocks (ring-layer count). */
	public int getHeight() {
		return Math.max(height, 0);
	}

	/** Every position directly under the W×W floor (where burners heat the vessel); none when unassembled. */
	public void forEachUnderFloor(Consumer<BlockPos> action) {
		if (!assembled || inward == null) {
			return;
		}
		Direction side = inward.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
		int half = (size - 1) / 2;
		for (int s = -half; s <= -half + size - 1; s++) {
			for (int d = 0; d < size; d++) {
				action.accept(cell(s, d, getFloorRelY() - 1, side, inward));
			}
		}
	}

	/** Every interior column's cell in the layer just above the top ring (open sky over a roofless vessel). */
	public void forEachInteriorTop(Consumer<BlockPos> action) {
		if (!assembled || inward == null) {
			return;
		}
		Direction side = inward.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
		int half = (size - 1) / 2;
		for (int s = -half + 1; s <= -half + size - 2; s++) {
			for (int d = 1; d < size - 1; d++) {
				action.accept(cell(s, d, getRoofRelY(), side, inward));
			}
		}
	}

	/**
	 * Every cell of one ring layer ({@code ring} counted up from the floor, 0 = lowest
	 * interior layer): the hollow interior cells, or the wall cells around them.
	 */
	public void forEachRingCell(int ring, boolean interior, Consumer<BlockPos> action) {
		if (!assembled || inward == null) {
			return;
		}
		Direction side = inward.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
		int half = (size - 1) / 2;
		int y = getInteriorBottomRelY() + ring;
		for (int s = -half; s <= -half + size - 1; s++) {
			for (int d = 0; d < size; d++) {
				boolean wall = s == -half || s == -half + size - 1 || d == 0 || d == size - 1;
				if (wall != interior) {
					action.accept(cell(s, d, y, side, inward));
				}
			}
		}
	}

	/** Y of the floor layer relative to the controller (negative; floor is ringLayer+1 below). */
	public int getFloorRelY() {
		return -ringLayer - 1;
	}

	/**
	 * Controller-relative Y where the fluid body's bottom rests: the TOP face of
	 * the floor blocks (= {@code -ringLayer}). The controller may sit on ANY ring
	 * layer, so this is NOT always 0 — rendering, the liquid-surface math and the
	 * absorb polling all measure from here, never from the controller's own layer.
	 */
	public int getInteriorBottomRelY() {
		return -ringLayer;
	}

	/** Y of the roof layer relative to the controller (positive). */
	public int getRoofRelY() {
		return height - ringLayer;
	}

	/**
	 * B2 placement gate: a gas distributor may occupy a side-wall cell (with its
	 * nozzle pointing into the hollow) or any bottom-shell cell (pointing UP).
	 * Roof cells and outward-facing nozzles intentionally fail this test.
	 */
	public boolean isGasDistributorPosition(BlockPos pos, Direction facing) {
		if (!assembled || inward == null || pos == null || facing == null || pos.equals(worldPosition)) {
			return false;
		}
		Direction side = inward.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
		int dx = pos.getX() - worldPosition.getX();
		int dz = pos.getZ() - worldPosition.getZ();
		int s = dx * side.getStepX() + dz * side.getStepZ();
		int d = dx * inward.getStepX() + dz * inward.getStepZ();
		int half = (size - 1) / 2;
		int sStart = -half;
		int sEnd = sStart + size - 1;
		if (s < sStart || s > sEnd || d < 0 || d >= size) {
			return false;
		}
		int y = pos.getY() - worldPosition.getY();
		if (y == getFloorRelY()) {
			return facing == Direction.UP;
		}
		if (y < -ringLayer || y > height - 1 - ringLayer) {
			return false; // includes the roof plane
		}
		if (s == sStart && facing == side) {
			return true;
		}
		if (s == sEnd && facing == side.getOpposite()) {
			return true;
		}
		if (d == 0 && facing == inward) {
			return true;
		}
		if (d == size - 1 && facing == inward.getOpposite()) {
			return true;
		}
		return false;
	}

	/**
	 * B3 placement gate: a catalyst tray may occupy a side-wall shell cell with
	 * its bed FACING strictly into the hollow interior. Floor, roof and
	 * outward/vertical facings intentionally fail this test.
	 */
	public boolean isCatalystTrayPosition(BlockPos pos, Direction facing) {
		if (!assembled || inward == null || pos == null || facing == null || pos.equals(worldPosition)
			|| facing.getAxis().isVertical()) {
			return false;
		}
		Direction side = inward.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
		int dx = pos.getX() - worldPosition.getX();
		int dz = pos.getZ() - worldPosition.getZ();
		int s = dx * side.getStepX() + dz * side.getStepZ();
		int d = dx * inward.getStepX() + dz * inward.getStepZ();
		int half = (size - 1) / 2;
		int sStart = -half;
		int sEnd = sStart + size - 1;
		if (s < sStart || s > sEnd || d < 0 || d >= size) {
			return false;
		}
		int y = pos.getY() - worldPosition.getY();
		if (y < -ringLayer || y > height - 1 - ringLayer) {
			return false; // excludes the floor and the roof plane — wall rings only
		}
		if (s == sStart && facing == side) {
			return true;
		}
		if (s == sEnd && facing == side.getOpposite()) {
			return true;
		}
		if (d == 0 && facing == inward) {
			return true;
		}
		return d == size - 1 && facing == inward.getOpposite();
	}

	/**
	 * B4 placement gate: a metering inlet is the liquid counterpart of the
	 * catalyst tray — a side-wall shell cell with FACING strictly into the
	 * hollow interior (floor/roof/outward/vertical facings fail).
	 */
	public boolean isMeteringInletPosition(BlockPos pos, Direction facing) {
		return isCatalystTrayPosition(pos, facing);
	}

	/**
	 * Recorded positions of one installed shell part id, in deterministic
	 * assembly order (B3: charging the first tray when several are installed).
	 * Reads the recorded bookkeeping — never a whole-structure scan.
	 */
	public List<BlockPos> getShellPartPositions(ResourceLocation partId) {
		ensureShellPartsScanned();
		return List.copyOf(shellParts.getOrDefault(partId, List.of()));
	}

	/**
	 * B3 catalyst ledger: one catalyst-required recipe batch completed
	 * successfully. Charges the FIRST effective part with that id in
	 * deterministic assembly order; returns false when no effective part
	 * carried the charge.
	 */
	public boolean chargePartBatch(ResourceLocation partId) {
		if (level == null) {
			return false;
		}
		for (BlockPos pos : getShellPartPositions(partId)) {
			if (level.getBlockEntity(pos) instanceof IShellPartEntity part
				&& part.partId().equals(partId) && part.isPartEffective() && part.recordBatchCompletion()) {
				return true;
			}
		}
		return false;
	}

	public ReactorTank getTank() {
		return tank;
	}

	@Override
	public List<FluidStack> getFluidPhases() {
		return java.util.Collections.unmodifiableList(tank.getFluids());
	}

	@Override
	public int getLiquidCapacity() {
		return tank.getTankCapacity(0);
	}

	public ItemStackHandler getItems() {
		return items;
	}

	/** Tank fill fraction (0..1); capacity is height-scaled, so this maps onto the interior height.
	 *  Clamped: an older save may hold more fluid than the current (smaller) capacity, and an
	 *  over-1 fraction would render the surface above the vessel rim. */
	public float getFillState() {
		int cap = tank.getTankCapacity(0);
		if (cap <= 0) {
			return 0;
		}
		float f = (float) tank.getTotalAmount() / cap;
		return Math.max(0, Math.min(1, f));
	}

	/**
	 * The height the client animates the fluid surface toward: fill × interior
	 * height, in blocks above the interior floor. Deliberately ABSOLUTE (not the
	 * bare fill fraction) so that a ring-count change (shrink/extend) with the
	 * amount unchanged produces the SAME target — the rendered surface stays put
	 * instead of dipping/spiking while the LerpedFloat re-converges.
	 */
	protected float targetRenderedLevel() {
		return getFillState() * getHeight();
	}

	/** Animated fluid surface height in blocks (interpolated for smooth rendering; client only). */
	public float getRenderedLevel(float partialTicks) {
		return renderedLevel == null ? targetRenderedLevel() : renderedLevel.getValue(partialTicks);
	}

	/** Depth of the liquid over the interior floor, in blocks; gas does not count. */
	public double getLiquidDepth() {
		int liquid = tank.getFluids().stream().filter(f -> !Miscibility.isGas(f)).mapToInt(FluidStack::getAmount).sum();
		return (double) liquid / Math.max(1, tank.getTankCapacity(0)) * getHeight();
	}

	/**
	 * World-space Y of the liquid (non-gas) surface — the height the decant hose
	 * tracks. Mirrors the vessel renderer's surface math (interpolated fill
	 * fraction scaled by the interior height, gases excluded) so the hose tip
	 * lands exactly on the rendered surface. Empty vessels report the floor.
	 */
	public float getLiquidSurfaceY(float partialTicks) {
		float levelHeight = getRenderedLevel(partialTicks);
		List<FluidStack> fluids = tank.getFluids();
		int total = tank.getTotalAmount();
		// measure from the interior floor, ringLayer below the controller (the
		// controller may be mounted on any ring — never from its own layer)
		int floorY = worldPosition.getY() + getInteriorBottomRelY();
		if (levelHeight <= 1 / 1024f || fluids.isEmpty() || total <= 0) {
			return floorY; // empty: surface rests on the interior floor
		}
		int liquidAmount = 0;
		for (FluidStack f : fluids) {
			if (!Miscibility.isGas(f)) {
				liquidAmount += f.getAmount();
			}
		}
		return floorY + levelHeight * liquidAmount / total;
	}

	@Override
	public FluidStack drain(FluidStack resource, IFluidHandler.FluidAction action) {
		return tank.drain(resource, action);
	}

	@Override
	public FluidStack decantClear(int maxDrain, IFluidHandler.FluidAction action) {
		return tank.decantClear(maxDrain, action);
	}

	// --------------------------------------------- capability + serialization

	/** The wiring graph of this controller, or null for controllers that have none. */
	@Nullable
	public com.yu1745.chemicaladdon.control.GraphController control() {
		return null;
	}

	/** A part the graph controls opened, shut, or came under or out of control. */
	public void onControlGateChanged(com.yu1745.chemicaladdon.control.graph.CardType type, BlockPos pos) {}

	/** Whether the graph keeps this part shut; a part no graph controls never is. */
	public boolean isBlocked(com.yu1745.chemicaladdon.control.graph.CardType type, BlockPos pos) {
		return control() != null && control().isBlocked(type, pos);
	}

	/** What the shell block at {@code cell} hands out for this vessel. */
	public <T> LazyOptional<T> shellCapability(BlockPos cell, Capability<T> cap, @Nullable Direction side) {
		return getCapability(cap, side);
	}

	/** Subclasses may reserve selected inputs for a dedicated physical port. */
	protected boolean allowsExternalFill(FluidStack stack) {
		return true;
	}

	protected IFluidHandler externalFluidHandler() {
		return new IFluidHandler() {
			@Override
			public int getTanks() {
				return tank.getTanks();
			}

			@Override
			public FluidStack getFluidInTank(int tankIndex) {
				return tank.getFluidInTank(tankIndex);
			}

			@Override
			public int getTankCapacity(int tankIndex) {
				return tank.getTankCapacity(tankIndex);
			}

			@Override
			public boolean isFluidValid(int tankIndex, FluidStack stack) {
				return allowsExternalFill(stack) && tank.isFluidValid(tankIndex, stack);
			}

			@Override
			public int fill(FluidStack resource, FluidAction action) {
				return allowsExternalFill(resource) ? tank.fill(resource, action) : 0;
			}

			@Override
			public FluidStack drain(FluidStack resource, FluidAction action) {
				return tank.drain(resource, action);
			}

			@Override
			public FluidStack drain(int maxDrain, FluidAction action) {
				return tank.drain(maxDrain, action);
			}
		};
	}

	@Override
	public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
		if (!assembled && (cap == ForgeCapabilities.FLUID_HANDLER || cap == ForgeCapabilities.ITEM_HANDLER)) {
			return LazyOptional.empty();
		}
		if (cap == ForgeCapabilities.FLUID_HANDLER) {
			if (side == Direction.UP) {
				return LazyOptional.empty(); // vessel top never accepts a pipe (side + bottom only)
			}
			return fluidCap.cast();
		}
		if (cap == ForgeCapabilities.ITEM_HANDLER) {
			return itemCap.cast();
		}
		return super.getCapability(cap, side);
	}

	@Override
	public void invalidateCaps() {
		super.invalidateCaps();
		fluidCap.invalidate();
		itemCap.invalidate();
	}

	@Override
	public void reviveCaps() {
		super.reviveCaps();
		fluidCap = LazyOptional.of(this::externalFluidHandler);
		itemCap = LazyOptional.of(() -> items);
	}

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		tag.putBoolean("assembled", assembled);
		tag.put("tank", tank.serializeNBT());
		tag.putInt("tankCapacity", tank.getTankCapacity(0)); // survive reloads (volume-scaled)
		tag.putInt("size", size);
		tag.putInt("height", height);
		tag.putInt("ringLayer", ringLayer);
		tag.put("items", items.serializeNBT());
		tag.putBoolean("open", open);
		if (inward != null) {
			tag.putString("inward", inward.getSerializedName());
		}
		if (clientPacket) {
			// the client never scans the shell: ship the casing materials for the goggle rating
			int mask = 0;
			for (ShellMaterial m : getShellProfile().materials()) {
				mask |= 1 << m.ordinal();
			}
			tag.putInt("shellMaterials", mask);
		}
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		assembled = tag.getBoolean("assembled");
		tank.deserializeNBT(tag.getCompound("tank"));
		if (clientPacket) {
			int mask = tag.getInt("shellMaterials");
			Set<ShellMaterial> materials = EnumSet.noneOf(ShellMaterial.class);
			for (ShellMaterial m : ShellMaterial.values()) {
				if ((mask & 1 << m.ordinal()) != 0) {
					materials.add(m);
				}
			}
			shellProfile = ShellMaterial.Profile.of(materials);
		}
		if (tag.contains("tankCapacity")) {
			tank.setCapacity(tag.getInt("tankCapacity"));
		}
		if (tag.contains("size")) {
			size = tag.getInt("size");
		} else {
			size = legacySizeFromCapacity(tag.getInt("tankCapacity"));
		}
		// legacy saves had no height (cube shells): height = size - 2
		height = tag.contains("height") ? tag.getInt("height") : (size > 0 ? size - 2 : 0);
		ringLayer = tag.getInt("ringLayer"); // legacy saves default 0 (bottom ring)
		items.deserializeNBT(tag.getCompound("items"));
		inward = tag.contains("inward") ? Direction.byName(tag.getString("inward")) : null;
		open = tag.getBoolean("open");
		// a sync packet may have changed structure geometry (size/height/inward/
		// assembled) — drop the cached render bounding box so createRenderBoundingBox
		// recomputes it against the new dimensions (Create FluidTank pattern).
		if (clientPacket && level != null && level.isClientSide) {
			invalidateRenderBoundingBox();
		}
	}
}
