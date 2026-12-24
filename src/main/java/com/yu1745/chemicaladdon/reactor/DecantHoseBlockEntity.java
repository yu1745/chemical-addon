package com.yu1745.chemicaladdon.reactor;

import javax.annotation.Nullable;

import com.yu1745.chemicaladdon.fluid.Miscibility;
import com.yu1745.chemicaladdon.fluid.Mixture;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;
import com.yu1745.chemicaladdon.vessel.IMasterBound;

import net.createmod.catnip.animation.LerpedFloat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

/**
 * The decant hose's logic: find the open-topped vessel directly below, then expose
 * a one-way FLUID_HANDLER that draws the LIGHTEST (top) phase. Two wrench-toggled
 * modes (like a separatory funnel used from the top):
 * <ul>
 *   <li><b>only top</b> (default) — latches onto the lightest phase and runs dry
 *       when it is exhausted, so the denser phase below is left untouched;</li>
 *   <li><b>drain all</b> — {@code ReactorTank#drainLightest}, empties light-first.</li>
 * </ul>
 */
public class DecantHoseBlockEntity extends BlockEntity
	implements com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation {

	/** true = only the top (lightest) phase, latched; false = drain everything light-first. */
	private boolean onlyTop = true;
	private FluidStack latched = FluidStack.EMPTY;
	private final LazyOptional<IFluidHandler> fluidCap = LazyOptional.of(() -> new HoseHandler());

	/** Client-side hose length: eases toward the liquid surface rather than snapping. */
	private final LerpedFloat offset = LerpedFloat.linear().startWithValue(0);
	/** Exponential chase speed for the hose offset (higher = faster descent, tighter follow). */
	private static final float OFFSET_CHASE_SPEED = 0.25f;

	/** How far below the hose an open-topped vessel can sit (findReactorBelow reach). */
	private static final int REACTOR_SEARCH_RANGE = 32;

	public DecantHoseBlockEntity(BlockPos pos, BlockState state) {
		super(AllBlockEntities.DECANT_HOSE.get(), pos, state);
	}

	public void toggleMode() {
		onlyTop = !onlyTop;
		latched = FluidStack.EMPTY;
		setChanged();
	}

	public boolean isOnlyTop() {
		return onlyTop;
	}

	/** The open-topped reactor directly below {@code pos} (within reach), or null. */
	@Nullable
	public static ReactorControllerBlockEntity findReactorBelow(net.minecraft.world.level.Level level, BlockPos pos) {
		for (int dy = 1; dy <= REACTOR_SEARCH_RANGE; dy++) {
			BlockPos p = pos.below(dy);
			BlockEntity be = level.getBlockEntity(p);
			if (be instanceof ReactorControllerBlockEntity r && r.isOpen()) {
				return r;
			}
			if (be instanceof IMasterBound bound) {
				BlockEntity master = bound.getValidMaster();
				if (master instanceof ReactorControllerBlockEntity r && r.isOpen()) {
					return r;
				}
			}
		}
		return null;
	}

	@Nullable
	private ReactorControllerBlockEntity reactor() {
		return level == null ? null : findReactorBelow(level, worldPosition);
	}

	/** The vessel to draw from or feed: null while the controller keeps this hose shut. */
	@Nullable
	private ReactorControllerBlockEntity openReactor() {
		ReactorControllerBlockEntity r = reactor();
		return r != null && r.isBlocked(com.yu1745.chemicaladdon.control.graph.CardType.HOSE, worldPosition) ? null : r;
	}

	@Override
	public boolean addToGoggleTooltip(java.util.List<Component> tooltip, boolean isPlayerSneaking) {
		ReactorControllerBlockEntity r = reactor();
		return r != null && r.control() != null && r.control().addPartGoggle(tooltip, worldPosition);
	}

	/** Forget the chosen phase, so the next draw settles on what is on top then. */
	public void relatch() {
		latched = FluidStack.EMPTY;
		setChanged();
	}

	/** Client tick: ease the hose toward the liquid surface (or retract when there is none). */
	public void tick() {
		if (level == null || !level.isClientSide) {
			return;
		}
		ReactorControllerBlockEntity r = reactor();
		float target = 0;
		if (r != null && r.isAssembled()) {
			target = worldPosition.getY() - r.getLiquidSurfaceY(1.0f);
		}
		offset.chase(target, OFFSET_CHASE_SPEED, LerpedFloat.Chaser.EXP);
		offset.tickChaser();
	}

	/** Interpolated hose length for the renderer (min 3/16 — the pulley never fully retracts). */
	public float getInterpolatedOffset(float partialTicks) {
		return Math.max(offset.getValue(partialTicks), 3 / 16f);
	}

	/**
	 * The rope hangs from this block down into the vessel below — up to
	 * {@link #REACTOR_SEARCH_RANGE} blocks (see {@link #findReactorBelow}). MC's
	 * default render bounding box only covers this 1×1×1 cell, so the hose is
	 * frustum-culled the moment its own cell leaves the viewport (e.g. looking at
	 * the vessel from the ground without looking up) even though the rope is still
	 * on screen. Expand the box down the full search reach, so the hose is only
	 * culled when the whole vessel is out of view — the same whole-structure
	 * treatment as the reactor controller's {@code createRenderBoundingBox}, and
	 * Create's own pulley pattern ({@code PulleyBlockEntity#createRenderBoundingBox}
	 * expands by the rope length).
	 */
	@Override
	public AABB getRenderBoundingBox() {
		return super.getRenderBoundingBox().expandTowards(0, -REACTOR_SEARCH_RANGE, 0);
	}

	private void ensureLatched() {
		if (!latched.isEmpty()) {
			return;
		}
		ReactorControllerBlockEntity r = openReactor();
		if (r == null) {
			return;
		}
		FluidStack lightest = lightest(r.getTank());
		if (!lightest.isEmpty()) {
			latched = lightest;
		}
	}

	/** The lightest phase (top layer) — a copy, never the live stack. */
	private static FluidStack lightest(ReactorTank tank) {
		FluidStack best = FluidStack.EMPTY;
		for (FluidStack f : tank.getFluids()) {
			if (best.isEmpty() || Miscibility.densityOf(f) < Miscibility.densityOf(best)) {
				best = f;
			}
		}
		return best.copy();
	}

	@Override
	public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
		if (cap == ForgeCapabilities.FLUID_HANDLER) {
			return fluidCap.cast();
		}
		return super.getCapability(cap, side);
	}

	@Override
	public void invalidateCaps() {
		super.invalidateCaps();
		fluidCap.invalidate();
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		tag.putBoolean("onlyTop", onlyTop);
		if (!latched.isEmpty()) {
			tag.put("latched", latched.writeToNBT(new CompoundTag()));
		}
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		onlyTop = tag.contains("onlyTop") ? tag.getBoolean("onlyTop") : true;
		latched = tag.contains("latched")
			? FluidStack.loadFluidStackFromNBT(tag.getCompound("latched"))
			: FluidStack.EMPTY;
	}

	private final class HoseHandler implements IFluidHandler {

		@Override
		public int getTanks() {
			return 1;
		}

		@Override
		public FluidStack getFluidInTank(int tank) {
			ReactorControllerBlockEntity r = openReactor();
			if (r == null) {
				return FluidStack.EMPTY;
			}
			if (onlyTop && !latched.isEmpty()) {
				for (FluidStack f : r.getTank().getFluids()) {
					if (f.isFluidEqual(latched)) {
						return f.copy();
					}
				}
				return FluidStack.EMPTY; // latched phase drained out -> hose dry
			}
			return lightest(r.getTank());
		}

		@Override
		public int getTankCapacity(int tank) {
			ReactorControllerBlockEntity r = openReactor();
			return r == null ? 0 : r.getTank().getTankCapacity(0);
		}

		@Override
		public boolean isFluidValid(int tank, FluidStack stack) {
			return true;
		}

		@Override
		public int fill(FluidStack resource, FluidAction action) {
			// A hose is bidirectional: a pump can also push fluid back into the vessel
			// (it re-separates into phases on the next settle).
			ReactorControllerBlockEntity r = openReactor();
			return r == null ? 0 : r.getTank().fill(resource, action);
		}

		@Override
		public FluidStack drain(FluidStack resource, FluidAction action) {
			if (onlyTop) {
				ensureLatched();
				if (latched.isEmpty() || !latched.isFluidEqual(resource)) {
					return FluidStack.EMPTY;
				}
			}
			ReactorControllerBlockEntity r = openReactor();
			if (r == null) {
				return FluidStack.EMPTY;
			}
			// U16.5: a surface hose skims the mixture's liquid only, never the
			// settled bed or its pore liquor (the reslurry-washing primitive)
			if (Mixture.isMixture(resource.getFluid())) {
				return r.getTank().decantClear(resource.getAmount(), action);
			}
			return r.getTank().drain(resource, action);
		}

		@Override
		public FluidStack drain(int maxDrain, FluidAction action) {
			ReactorControllerBlockEntity r = openReactor();
			if (r == null) {
				return FluidStack.EMPTY;
			}
			if (!onlyTop) {
				return r.getTank().drainLightestClear(maxDrain, action);
			}
			ensureLatched();
			if (latched.isEmpty()) {
				return FluidStack.EMPTY;
			}
			if (Mixture.isMixture(latched)) {
				return r.getTank().decantClear(maxDrain, action);
			}
			FluidStack request = latched.copy();
			request.setAmount(maxDrain);
			return r.getTank().drain(request, action);
		}
	}
}
