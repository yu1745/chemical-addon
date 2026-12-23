package com.yu1745.chemicaladdon.reactor;

import javax.annotation.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.fluids.transfer.GenericItemEmptying;
import com.simibubi.create.content.fluids.transfer.GenericItemFilling;
import com.simibubi.create.foundation.fluid.FluidHelper;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.composition.Chemistry;
import com.yu1745.chemicaladdon.fluid.Mixture;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;
import com.yu1745.chemicaladdon.vessel.VesselBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Settling basin (M2 → 施工包 C): pool-shaped instance of the vessel template —
 * an open, wide, shallow gravity thickener. Geometry is now real (3×3 … 15×15
 * footprint, 1–4 ring depth): <b>area sets the clarification flux</b> (the
 * maximum sustained clear-liquid withdrawal), <b>depth sets the sludge bed
 * capacity</b> (the buffer between de-sludging rounds).
 *
 * <p>Process model (plans/05 §3, every {@link #SETTLE_INTERVAL} ticks):
 * <ol>
	 *   <li><b>gravity settling</b> — up to {@code area × FLUX_MB_PER_BLOCK_STEP}
	 *       mB of slurry is clarified, moving that slice's proportional share of
	 *       suspended solids into Sediment (the sludge bed),
 *       bounded by the bed capacity; a full bed stalls settling (nothing can
 *       leave suspension — withdraw the underflow);</li>
 *   <li>the freed volume grows the clear supernatant credit.</li>
 * </ol>
 *
 * <p>Two ports (plans/05 §2 进料/溢流/底泥分工), by pipe face: a horizontal side
 * face takes feed at any time and is the <b>overflow</b>, which only ever gives
 * settled clear liquor. With a Baumé gauge on the wall the pond works in batches:
 * once the liquor is clear and has reached the gauge's setpoint it becomes a separate
 * {@link #clearLayer} of fixed composition, the only thing the overflow then gives,
 * while new feed goes to the liquor below. The bottom face is the <b>underflow</b>
 * (thickened sludge at ~50% solids, reslurried so the filter press downstream
 * splits it again), handed out in {@link #sludge} batches. The basin deliberately does not output dry cake
 * (plans/05 §1) — the item slot is vestigial.
 */
public class SettlingBasinBlockEntity extends VesselBlockEntity
	implements IHaveGoggleInformation, com.yu1745.chemicaladdon.vessel.ProcessReadings {

	/** ticks per gravity-settling step */
	public static final int SETTLE_INTERVAL = 10;
	/** clarification flux: mB of slurry clarified per interior block per step */
	public static final int FLUX_MB_PER_BLOCK_STEP = 200;
	/** sludge bed capacity: mB of settled solids per interior block per ring of depth
	 *  (half the liquid volume — the compression zone at the bottom; plans/05 §3) */
	public static final int SLUDGE_MB_PER_BLOCK_RING = 500;
	/** underflow thickening target: solids volume fraction of the pumped sludge */
	public static final double UNDERFLOW_SOLIDS_FRACTION = 0.5;
	/** ticks per solar evaporation step */
	public static final int SOLAR_INTERVAL = 40;
	/** mB of water the sun lifts per open interior block per solar step, at a biome temperature of 1.0 */
	public static final double SOLAR_MB_PER_BLOCK = 8;

	/** mB of liquor that turns cloudy per mB of water the sun lifts, once salts crystallise */
	private static final int CRYSTAL_LAYER_PER_LIFTED_MB = 10;
	/** ticks before a pond that gave up almost no water is tried again, even if its volume changed */
	private static final int SPENT_RETRY_TICKS = 400;

	/** Why a pond is or is not evaporating in the sun (goggles). */
	public enum Sun {
		SUNNY("sunny"), NIGHT("night"), RAIN("rain"), COVERED("covered"), DRY("dry"),
		/** the mother liquor is as concentrated as the sun will make it (final bittern) */
		SPENT("spent"),
		/** a pump is drawing liquor: concentrating it meanwhile would keep breaking the flow */
		DRAWING("drawing");

		public final String key;

		Sun(String key) {
			this.key = "goggles.chemicaladdon.basin_sun." + key;
		}
	}

	private int tickCounter = 0;
	private Sun sun = Sun.DRY;
	/** mB lifted by the last solar step (goggles) */
	private int solarMbPerStep;
	private double solarBudgetMb;
	/** game time of the last pump draw or probe on a side face */
	private long lastDrawTime = Long.MIN_VALUE;
	/** tank volume at which solar evaporation last stalled (-1 = not stalled) */
	private int spentAtMb = -1;
	private long spentSince;
	/** GameTest arenas are underground and share one clock and weather with ~100 parallel tests;
	 *  a test pool declares a clear noon sky (never saved) */
	private boolean openSkyForTest;
	private double solarBoostForTest = 1;
	/** standing clear supernatant (mB) — the clean-withdrawal budget an overflow may skim */
	private int clearCreditMb = 0;
	/** finished batch waiting to be drawn; shares the pond's volume but neither evaporates nor mixes with feed */
	private FluidStack clearLayer = FluidStack.EMPTY;
	/** thickened sludge scraped together for the bottom outlet; one fixed composition until it is used up */
	private FluidStack sludge = FluidStack.EMPTY;
	/** largest sludge batch (mB): one filter press load */
	private static final int SLUDGE_BATCH_MB = 4000;
	/** ticks without a pump before a leftover sludge batch goes back to the bed */
	private static final int SLUDGE_HOLD_TICKS = 40;
	private long lastSludgeTime;
	/** °Bé at which liquor is released, from the Baumé gauge on the wall; only meaningful while {@link #gaugeTtl} runs */
	private int releaseBaume;
	private int gaugeTtl;
	private static final int GAUGE_TTL = 20;
	/** slurry volume which has not yet passed through the clarification flux */
	private int unclarifiedMb = 0;
	/** last observed tank volume, used to add newly filled slurry to the work queue */
	private int observedTankMb = 0;

	private final LazyOptional<IFluidHandler> overflowCap;
	private final LazyOptional<IFluidHandler> underflowCap;

	public SettlingBasinBlockEntity(BlockPos pos, BlockState state) {
		super(AllBlockEntities.SETTLING_BASIN.get(), pos, state, 1000, 1);
		IFluidHandler overflow = new IFluidHandler() {
			@Override
			public int getTanks() {
				return 1;
			}

			@Override
			public FluidStack getFluidInTank(int tank) {
				return overflowDrain(1000, FluidAction.SIMULATE);
			}

			@Override
			public int getTankCapacity(int tank) {
				return SettlingBasinBlockEntity.this.tank.getTankCapacity(0);
			}

			@Override
			public boolean isFluidValid(int tank, FluidStack stack) {
				return true;
			}

			@Override
			public int fill(FluidStack resource, FluidAction action) {
				return SettlingBasinBlockEntity.this.tank.fill(resource, action); // a pump pushing at the rim feeds the pond
			}

			@Override
			public FluidStack drain(FluidStack resource, FluidAction action) {
				if (resource.isEmpty()) {
					return FluidStack.EMPTY;
				}
				FluidStack available = overflowDrain(resource.getAmount(), FluidAction.SIMULATE);
				if (available.isEmpty() || !available.isFluidEqual(resource)) {
					return FluidStack.EMPTY;
				}
				return overflowDrain(resource.getAmount(), action);
			}

			@Override
			public FluidStack drain(int maxDrain, FluidAction action) {
				return overflowDrain(maxDrain, action);
			}
		};
		IFluidHandler underflow = new IFluidHandler() {
			@Override
			public int getTanks() {
				return 1;
			}

			@Override
			public FluidStack getFluidInTank(int tank) {
				return sludge.isEmpty() ? SettlingBasinBlockEntity.this.tank.drainThickenedUnderflow(1000,
					UNDERFLOW_SOLIDS_FRACTION, FluidAction.SIMULATE) : sludge.copy();
			}

			@Override
			public int getTankCapacity(int tank) {
				return SettlingBasinBlockEntity.this.tank.getTankCapacity(0);
			}

			@Override
			public boolean isFluidValid(int tank, FluidStack stack) {
				return true;
			}

			@Override
			public int fill(FluidStack resource, FluidAction action) {
				return 0; // underflow is outlet-only
			}

			@Override
			public FluidStack drain(FluidStack resource, FluidAction action) {
				if (resource.isEmpty()) {
					return FluidStack.EMPTY;
				}
				FluidStack available = underflowDrain(resource.getAmount(), FluidAction.SIMULATE);
				if (available.isEmpty() || !available.isFluidEqual(resource)) {
					return FluidStack.EMPTY;
				}
				return underflowDrain(resource.getAmount(), action);
			}

			@Override
			public FluidStack drain(int maxDrain, FluidAction action) {
				return underflowDrain(maxDrain, action);
			}
		};
		this.overflowCap = LazyOptional.of(() -> overflow);
		this.underflowCap = LazyOptional.of(() -> underflow);
	}

	// ------------------------------------------------------------ shape hooks

	@Override
	protected int minSize() {
		return 3;
	}

	@Override
	protected int maxSize() {
		return 15; // plans/05 §2: 底面 3×3 ~ 15×15
	}

	@Override
	protected int minRings() {
		return 1;
	}

	@Override
	protected int maxRings() {
		return 4; // plans/05 §2: 深 1 ~ 4
	}

	@Override
	protected RoofMode roofMode() {
		return RoofMode.FORBIDDEN; // roofless pool: the layer above the rim is not part of the shape
	}

	@Override
	protected int capacityFor(int w, int rings) {
		return (w - 2) * (w - 2) * rings * 1000; // 1 bucket per interior block (same rule as the reactor)
	}

	@Override
	protected void onAssembled() {
		mergeBatches();
	}

	@Override
	protected void onStructureInvalidated() {
		mergeBatches();
		clearCreditMb = 0;
		unclarifiedMb = 0;
		observedTankMb = tank.getTotalAmount();
	}

	// ------------------------------------------------------------------ ports

	@Override
	public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
		if (cap == ForgeCapabilities.FLUID_HANDLER) {
			if (!isAssembled()) {
				return LazyOptional.empty();
			}
			if (side == null) {
				return super.getCapability(cap, null); // hand/container input keeps the generic vessel path
			}
			if (side == Direction.UP) {
				return LazyOptional.empty(); // the open rim never accepts a pipe
			}
			// bottom face = thickened underflow; side (or side-less) = surface overflow
			return (side == Direction.DOWN ? underflowCap : overflowCap).cast();
		}
		return super.getCapability(cap, side);
	}

	@Override
	public void invalidateCaps() {
		super.invalidateCaps();
		overflowCap.invalidate();
		underflowCap.invalidate();
	}

	/** Called every tick by a Baumé gauge on the wall: its setpoint is the release point. */
	public void noteReleasePoint(int baume) {
		if (gaugeTtl <= 0 || releaseBaume != baume) {
			releaseBaume = baume;
			gaugeTtl = GAUGE_TTL;
			sync();
		}
		gaugeTtl = GAUGE_TTL;
	}

	public boolean worksInBatches() {
		return gaugeTtl > 0;
	}

	public FluidStack getClearLayer() {
		return clearLayer;
	}

	/** Everything in the pond: liquor, bed and the batches set aside (mB). */
	public int getContentsMb() {
		return tank.getTotalAmount() + clearLayer.getAmount() + sludge.getAmount();
	}

	/** The batches set aside take up pond volume. */
	private void updateCapacity() {
		tank.setCapacity(capacityFor(size, height) - clearLayer.getAmount() - sludge.getAmount());
	}

	private void setClearLayer(FluidStack layer) {
		clearLayer = layer.isEmpty() ? FluidStack.EMPTY : layer;
		updateCapacity();
	}

	private void setSludge(FluidStack batch) {
		sludge = batch.isEmpty() ? FluidStack.EMPTY : batch;
		updateCapacity();
		observedTankMb = tank.getTotalAmount(); // set aside, not fed or drawn
		setChanged();
		sync();
	}

	/**
	 * The bottom outlet. A pump asking for sludge gets a batch scraped together from the
	 * bed first and then draws that batch down: pipes only carry a liquid whose
	 * composition stays the same from one tick to the next.
	 */
	private FluidStack underflowDrain(int maxDrain, FluidAction action) {
		if (maxDrain <= 0) {
			return FluidStack.EMPTY;
		}
		lastSludgeTime = level.getGameTime();
		if (sludge.isEmpty()) {
			FluidStack batch = tank.drainThickenedUnderflow(SLUDGE_BATCH_MB, UNDERFLOW_SOLIDS_FRACTION, FluidAction.EXECUTE);
			if (batch.isEmpty()) {
				return FluidStack.EMPTY;
			}
			setSludge(batch);
		}
		FluidStack out = sludge.copy();
		out.setAmount(Math.min(maxDrain, sludge.getAmount()));
		if (action.execute()) {
			FluidStack left = sludge.copy();
			left.shrink(out.getAmount());
			setSludge(left);
		}
		return out;
	}

	/** The pump stopped: put the rest of the batch back so it settles and can be shovelled. */
	private void returnIdleSludge() {
		if (sludge.isEmpty() || level.getGameTime() - lastSludgeTime < SLUDGE_HOLD_TICKS) {
			return;
		}
		FluidStack rest = sludge;
		sludge = FluidStack.EMPTY;
		updateCapacity();
		int returned = tank.fill(rest, FluidAction.EXECUTE); // the tank tick sees it as fresh slurry
		if (returned < rest.getAmount()) {
			rest.shrink(returned);
			setSludge(rest);
		}
	}

	/** Split off all drawable liquor once it is settled and strong enough. */
	private boolean releaseBatch() {
		if (!worksInBatches() || !clearLayer.isEmpty() || unclarifiedMb > 0 || tank.suspendedUnits() > 0
			|| AbstractBaumeGaugeBlockEntity.baumeOf(tank) < releaseBaume) {
			return false;
		}
		FluidStack batch = tank.decantClear(tank.clearLiquidAvailable(), FluidAction.EXECUTE);
		if (batch.isEmpty()) return false;
		setClearLayer(batch);
		observedTankMb = tank.getTotalAmount();
		return true;
	}

	/** The structure changed: batches are ordinary contents again, so spilling and resizing see all of it. */
	private void mergeBatches() {
		if (clearLayer.isEmpty() && sludge.isEmpty()) return;
		List<FluidStack> batches = List.of(clearLayer, sludge);
		tank.setCapacity(getContentsMb());
		clearLayer = FluidStack.EMPTY;
		sludge = FluidStack.EMPTY;
		for (FluidStack batch : batches) tank.fill(batch, FluidAction.EXECUTE);
	}

	/** A running pump probes its source every tick, even before the first drop arrives. */
	private boolean isBeingDrawn() {
		return lastDrawTime != Long.MIN_VALUE && level.getGameTime() - lastDrawTime < SOLAR_INTERVAL;
	}

	/**
	 * The surface overflow. It never entrains solids: it gives the finished clear
	 * layer, or, in a pond without a Baumé gauge, whatever liquor has settled clear.
	 */
	FluidStack overflowDrain(int maxDrain, FluidAction action) {
		if (maxDrain <= 0) {
			return FluidStack.EMPTY;
		}
		if (!clearLayer.isEmpty()) {
			FluidStack out = clearLayer.copy();
			out.setAmount(Math.min(maxDrain, clearLayer.getAmount()));
			if (action.execute()) {
				FluidStack left = clearLayer.copy();
				left.shrink(out.getAmount());
				setClearLayer(left);
				setChanged();
				sync();
			}
			return out;
		}
		if (worksInBatches() || clearCreditMb <= 0) {
			return FluidStack.EMPTY;
		}
		lastDrawTime = level.getGameTime();
		FluidStack out = tank.decantClear(Math.min(maxDrain, clearCreditMb), action);
		if (action.execute() && !out.isEmpty()) {
			clearCreditMb -= out.getAmount();
		}
		return out;
	}

	// ------------------------------------------------------------------ tick

	@Override
	protected void vesselTick() {
		if (!isAssembled()) {
			return;
		}
		if (gaugeTtl > 0 && --gaugeTtl == 0) {
			sync(); // the gauge is gone
		}
		if (++tickCounter % SETTLE_INTERVAL != 0) {
			return;
		}
		returnIdleSludge();
		if (tickCounter % SOLAR_INTERVAL == 0) {
			solarEvaporate();
		}
		long upmb = Chemistry.UNIT_PER_MB;
		int currentTankMb = tank.getTotalAmount();
		int volumeDelta = currentTankMb - observedTankMb;
		if (volumeDelta > 0) {
			unclarifiedMb = Math.min(currentTankMb, unclarifiedMb + volumeDelta);
		} else if (volumeDelta < 0) {
			unclarifiedMb = Math.min(unclarifiedMb, currentTankMb);
		}
		observedTankMb = currentTankMb;
		boolean changed = false;
		// 1) Process an area-scaled volume of slurry. Move only the proportional
		// suspended-solid share of that volume; flux is not a solid-volume rate.
		int slurryBatchMb = Math.min(unclarifiedMb, clarificationPerStepMb());
		long bedCap = (long) interiorArea() * getHeight() * SLUDGE_MB_PER_BLOCK_RING * upmb;
		long room = Math.max(0, bedCap - tank.sedimentUnits());
		long suspendedBefore = tank.suspendedUnits();
		long requestedMove = slurryBatchMb <= 0 || suspendedBefore <= 0 ? 0
			: slurryBatchMb >= unclarifiedMb ? suspendedBefore
				: Math.max(1, Math.round(suspendedBefore * (double) slurryBatchMb / unclarifiedMb));
		long moved = tank.settleSuspended(Math.min(requestedMove, room), FluidAction.EXECUTE);
		int processedMb = requestedMove <= 0 ? slurryBatchMb
			: (int) Math.floor(slurryBatchMb * (double) moved / requestedMove);
		unclarifiedMb = Math.max(0, unclarifiedMb - processedMb);
		changed |= moved > 0;
		int oldClearCredit = clearCreditMb;
		int drawableClearLiquid = tank.clearLiquidAvailable();
		// 2) Once no suspended solid remains, all physically drawable liquor above
		// the bed is supernatant.  The old model added the volume of settled solids
		// to this credit, making e.g. 91 mB of settled solid look like only 91 mB
		// of clear liquor even though the whole liquid layer had clarified.
		if (tank.suspendedUnits() == 0) {
			clearCreditMb = drawableClearLiquid;
		} else {
			clearCreditMb = Math.min(drawableClearLiquid, clearCreditMb + processedMb);
		}
		changed |= clearCreditMb != oldClearCredit;
		if (releaseBatch()) {
			clearCreditMb = tank.clearLiquidAvailable();
			changed = true;
		}
		var bed = rakeableBed();
		changed |= updateCrust(bed == null ? 0 : bed.getValue());
		if (changed) sync();
	}

	/**
	 * solar pond (plans/processes.md P1): an open basin under the
	 * daytime sky loses water in proportion to its sunlit surface and the biome's
	 * warmth. The kernel decides what crystallises as the brine concentrates
	 * (gypsum first, then halite, leaving a Mg/K bittern); new crystals form
	 * throughout the liquid and settle like any other slurry.
	 */
	private void solarEvaporate() {
		int[] sky = new int[2];
		boolean[] rain = new boolean[1];
		forEachInteriorTop(p -> {
			sky[1]++;
			// heightmap, not sky light: any solid block overhead shades the cell
			if (openSkyForTest || level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ()) <= p.getY()) {
				sky[0]++;
				rain[0] |= level.isRainingAt(p);
			}
		});
		double warmth = openSkyForTest ? 1 : Math.max(0.2, Math.min(2.0, level.getBiome(worldPosition).value().getBaseTemperature()));
		Sun next = !tank.containsEngineBackedMixture() ? Sun.DRY
			: sky[0] == 0 ? Sun.COVERED
			: rain[0] && !openSkyForTest ? Sun.RAIN
			: !level.isDay() && !openSkyForTest ? Sun.NIGHT
			: isBeingDrawn() ? Sun.DRAWING
			: Sun.SUNNY;
		int lifted = 0;
		// a trickle of feed changes the volume at every step, and each failed solve near dryness is expensive
		boolean littleChanged = spentAtMb >= 0 && Math.abs(tank.getTotalAmount() - spentAtMb) * 20 <= spentAtMb;
		if (next == Sun.SUNNY && (tank.getTotalAmount() == spentAtMb
			|| littleChanged && level.getGameTime() - spentSince < SPENT_RETRY_TICKS)) {
			next = Sun.SPENT; // nothing has changed since the liquor stopped giving up water
		} else if (next == Sun.SUNNY) {
			solarBudgetMb += sky[0] * SOLAR_MB_PER_BLOCK * warmth * solarBoostForTest;
			int want = (int) Math.floor(solarBudgetMb);
			long suspendedBefore = tank.suspendedUnits();
			// a wide pond in a hot biome can want more than a shallow layer holds
			int reachable = Math.min(want, tank.getTotalAmount());
			lifted = PhysicalSteps.evaporate(tank, want);
			solarBudgetMb = lifted == want ? solarBudgetMb - lifted : 0;
			spentAtMb = -1;
			if (want > 0 && lifted * 4 < reachable) {
				// the native solve only manages a trickle: the bittern is spent until someone changes it
				spentAtMb = tank.getTotalAmount();
				spentSince = level.getGameTime();
				next = Sun.SPENT;
			}
			if (lifted > 0) {
				// evaporation only concentrates; the phase step is what lets saturated salts crystallise
				var step = com.yu1745.chemicaladdon.composition.parity.TickDriver.step(tank.getFluids(),
					com.yu1745.chemicaladdon.composition.parity.TickDriver.SECONDS_PER_STEP, 25);
				if (step.valid) {
					com.yu1745.chemicaladdon.composition.parity.WriteBack.firstOf(tank.getFluids(), step);
				}
			}
			if (tank.suspendedUnits() > suspendedBefore) {
				// crystals form at the surface the water left from, not throughout the pond: marking all of it
				// cloudy at every step kept a full pond from ever settling between two steps
				unclarifiedMb = Math.min(tank.getTotalAmount(), unclarifiedMb + CRYSTAL_LAYER_PER_LIFTED_MB * lifted);
			}
			observedTankMb = tank.getTotalAmount();
		} else {
			solarBudgetMb = 0;
		}
		if (next != sun || lifted != solarMbPerStep) {
			sun = next;
			solarMbPerStep = lifted;
			setChanged();
			sync();
		}
	}

	// ------------------------------------------------------------ raked salt bed

	/** mol of the bed lying on each interior cell, row by row from the minimum corner */
	private float[] crust = new float[0];
	/** renderer-side smoothed copy of {@link #crust} */
	float[] shownCrust = new float[0];

	public float[] getCrust() {
		return crust;
	}

	private BlockPos interiorCorner() {
		BlockPos[] min = new BlockPos[1];
		forEachInteriorTop(p -> min[0] = min[0] == null ? p.immutable()
			: new BlockPos(Math.min(min[0].getX(), p.getX()), p.getY(), Math.min(min[0].getZ(), p.getZ())));
		return min[0];
	}

	/** Interior cell index of a position, or -1 outside the pond. */
	private int crustIndex(BlockPos pos) {
		BlockPos corner = interiorCorner();
		if (corner == null || pos.getY() >= corner.getY() || pos.getY() < corner.getY() - height) return -1;
		int x = pos.getX() - corner.getX(), z = pos.getZ() - corner.getZ(), w = size - 2;
		return x < 0 || z < 0 || x >= w || z >= w ? -1 : x + z * w;
	}

	/** New salt settles evenly over the floor; losses thin every heap alike. */
	private boolean updateCrust(double bedMol) {
		if (crust.length != interiorArea()) crust = new float[interiorArea()];
		if (crust.length == 0) return false;
		double lying = 0;
		for (float mol : crust) lying += mol;
		double delta = bedMol - lying;
		if (Math.abs(delta) < 1e-3) return false;
		for (int i = 0; i < crust.length; i++)
			crust[i] = delta > 0 ? crust[i] + (float) (delta / crust.length) : (float) (crust[i] * bedMol / lying);
		return true;
	}

	/** A rake blade enters {@code pos}: push its salt into the next cell, or over the wall from the last one. */
	public void rakeCell(BlockPos pos, Direction heading) {
		var bed = rakeableBed();
		int from = crustIndex(pos);
		if (from < 0 || bed == null) return;
		updateCrust(bed.getValue());
		float heap = crust[from];
		if (heap < 1e-3) return;
		int to = crustIndex(pos.relative(heading));
		var serverLevel = (net.minecraft.server.level.ServerLevel) level;
		var dust = new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK,
			net.minecraft.world.level.block.Blocks.CALCITE.defaultBlockState());
		double x = pos.getX() + .5 + heading.getStepX() * .5, z = pos.getZ() + .5 + heading.getStepZ() * .5;
		serverLevel.sendParticles(dust, x, pos.getY() + .5, z, 12, .25, .2, .25, .05);
		level.playSound(null, pos, net.minecraft.sounds.SoundEvents.GRAVEL_BREAK, net.minecraft.sounds.SoundSource.BLOCKS, .5f, .8f);
		if (to >= 0) {
			crust[from] = 0;
			crust[to] += heap;
		} else {
			crust[from] = heap - (float) throwOverWall(pos, heading, bed.getKey(), bed.getValue(), heap);
		}
		setChanged();
		sync();
	}

	/** Throw all whole items in the last cell's heap over the wall. @return mol thrown; the rest stays in the cell */
	private double throwOverWall(BlockPos pos, Direction heading, String speciesId, double bedMol, double heap) {
		ResourceLocation id = ResourceLocation.tryParse(speciesId);
		var item = id == null ? null : ForgeRegistries.ITEMS.getValue(id);
		if (item == null || item == Items.AIR) return 0;
		double molPerItem = MaterialUnits.MB_PER_ITEM / 1000d;
		if (item == com.yu1745.chemicaladdon.registry.AllItems.ROCK_SALT.get()) {
			item = com.yu1745.chemicaladdon.registry.AllGameplayItems.RAW_SALT.get();
			molPerItem /= MaterialUnits.RAW_SALT_PER_ITEM;
		}
		int count = (int) Math.floor(heap / molPerItem + 1e-4);
		if (count <= 0) return 0;
		double thrown = Math.min(bedMol, count * molPerItem);
		tank.removeSediment(speciesId.equals(ROCK_SALT) ? null : speciesId, thrown / bedMol); // minor salts go with the raw salt
		observedTankMb = tank.getTotalAmount();
		spentAtMb = -1;
		((net.minecraft.server.level.ServerLevel) level).sendParticles(new net.minecraft.core.particles.ItemParticleOption(
			net.minecraft.core.particles.ParticleTypes.ITEM, new ItemStack(item)), pos.getX() + .5 + heading.getStepX() * .5,
			pos.getY() + height + .3, pos.getZ() + .5 + heading.getStepZ() * .5, 25, .3, .15, .3, .12);
		int lumps = Math.min(count, 3);
		for (int i = 0; i < lumps; i++) {
			ItemStack lump = new ItemStack(item, count / lumps + (i < count % lumps ? 1 : 0));
			double aside = (level.random.nextDouble() - .5) * .7;
			var entity = new net.minecraft.world.entity.item.ItemEntity(level,
				pos.getX() + .5 + heading.getStepX() * .45 + heading.getStepZ() * aside, pos.getY() + height + .3,
				pos.getZ() + .5 + heading.getStepZ() * .45 + heading.getStepX() * aside, lump);
			entity.setDeltaMovement(heading.getStepX() * .13, .22 + level.random.nextDouble() * .1, heading.getStepZ() * .13);
			entity.setDefaultPickUpDelay();
			level.addFreshEntity(entity);
		}
		return thrown;
	}

	/**
	 * Share of rock salt from which a rake takes the whole bed as raw salt: the gypsum and
	 * bittern salts in it wash out later. Without this a full bed just short of
	 * {@link #HARVEST_PURITY} could neither be raked nor take up more salt.
	 */
	public static final double RAW_SALT_PURITY = 0.8;

	/** What a rake can move: a nearly pure bed of anything, or a mostly rock salt bed. */
	@Nullable
	private Map.Entry<String, Double> rakeableBed() {
		var bed = tank.dominantSediment(RAW_SALT_PURITY);
		return bed != null && bed.getKey().equals(ROCK_SALT) ? bed : tank.dominantSediment(HARVEST_PURITY);
	}

	private static final String ROCK_SALT = ChemicalAddon.MODID + ":rock_salt";

	/** Share of the bed one crystal must make up to be raked out as clean product. */
	public static final double HARVEST_PURITY = 0.95;

	/**
	 * Hand off the settled bed as whole items: a near-pure crystal bed gives its
	 * crystal ({@link ReactorTank#harvestDominantSediment}), a mixed bed comes out
	 * as wet residue. Items that do not fit go to {@code overflow}.
	 *
	 * @return amount taken (0 when the bed holds less than one item)
	 */
	public long scoopSediment(java.util.function.Predicate<ItemStack> give, java.util.function.Consumer<ItemStack> overflow) {
		java.util.function.Consumer<ItemStack> sink = stack -> {
			if (!give.test(stack) && !stack.isEmpty()) overflow.accept(stack);
		};
		long taken = tank.harvestDominantSediment(sink, HARVEST_PURITY);
		if (taken == 0) {
			taken = tank.extractSolids(sink, true);
		}
		if (taken > 0) {
			observedTankMb = tank.getTotalAmount();
			spentAtMb = -1;
			setChanged();
			sync();
		}
		return taken;
	}

	// ---------------------------------------------------- instrument readings

	@Override
	public int getTemperature() {
		return com.yu1745.chemicaladdon.reactor.AbstractThermometerBlockEntity.AMBIENT_TEMP;
	}

	@Override
	public int getPressure() {
		return 0;
	}

	@Override
	public int getPh() {
		return 7;
	}

	@Override
	public int getTurbidity() {
		return AbstractTurbidityGaugeBlockEntity.turbidityOf(tank);
	}

	/** Brine density: the salt-works cue (gypsum from ~8 °Bé, rock salt from ~26, magnesium and potassium salts past ~36). */
	@Override
	public int getBaume() {
		return tank.getTotalAmount() <= 0 && !clearLayer.isEmpty() ? Mixture.baume(clearLayer)
			: AbstractBaumeGaugeBlockEntity.baumeOf(tank);
	}

	@Override
	public String getProcessStatus() {
		return sun.name();
	}

	@Override
	public float getProcessProgress() {
		return 0;
	}

	@Override
	public float getFillState() {
		int cap = capacityFor(size, height);
		return size < minSize() || cap <= 0 ? 0 : Math.min(1f, (float) getContentsMb() / cap);
	}

	public void openSkyForTest() {
		openSkyForTest = true;
	}

	/** GameTest only: open sky, a temperate climate whatever the random arena biome, and {@code boost} times the sunshine, so long drying runs finish quickly. */
	public void openSkyForTest(double boost) {
		openSkyForTest = true;
		solarBoostForTest = boost;
	}

	public Sun getSun() {
		return sun;
	}

	/** Interior footprint in blocks ((W-2)² — the settling area). */
	public int interiorArea() {
		return size >= 3 ? (size - 2) * (size - 2) : 0;
	}

	/** mB of suspended solids still in suspension (test/diagnostic view). */
	public int suspendedMb() {
		return (int) (tank.suspendedUnits() / Chemistry.UNIT_PER_MB);
	}

	/** mB of settled solids in the sludge bed (test/diagnostic view). */
	public int sedimentMb() {
		return (int) (tank.sedimentUnits() / Chemistry.UNIT_PER_MB);
	}

	/** Standing clear supernatant the overflow may skim (mB). */
	public int getClearCreditMb() {
		return clearCreditMb;
	}

	public int clarificationPerStepMb() {
		return interiorArea() * FLUX_MB_PER_BLOCK_STEP;
	}

	public int sludgeCapacityMb() {
		return interiorArea() * getHeight() * SLUDGE_MB_PER_BLOCK_RING;
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
		String space = " ";
		tooltip.add(Component.literal(space).append(Component.translatable("block.chemicaladdon.settling_basin")));
		if (!isAssembled()) {
			tooltip.add(Component.literal(space).append(Component.translatable("goggles.chemicaladdon.basin_not_assembled"))
				.withStyle(ChatFormatting.RED));
			return true;
		}
		tooltip.add(Component.literal(space).append(Component.translatable("goggles.chemicaladdon.basin_volume",
			getContentsMb(), capacityFor(size, height))).withStyle(ChatFormatting.GOLD));
		tooltip.add(Component.literal(space).append(Component.translatable("goggles.chemicaladdon.basin_clarification",
			clarificationPerStepMb())).withStyle(ChatFormatting.AQUA));
		int drawable = clearLayer.isEmpty() ? worksInBatches() ? 0 : clearCreditMb : clearLayer.getAmount();
		if (drawable > 0 || !worksInBatches()) {
			tooltip.add(Component.literal(space).append(Component.translatable("goggles.chemicaladdon.basin_clear_credit",
				drawable)).withStyle(drawable > 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY));
		} else {
			int baume = getBaume();
			tooltip.add(Component.literal(space).append(baume < releaseBaume
				? Component.translatable("goggles.chemicaladdon.basin_release_weak", baume, releaseBaume)
				: suspendedMb() > 0 ? Component.translatable("goggles.chemicaladdon.basin_release_settling")
				: Component.translatable("goggles.chemicaladdon.basin_release_none")).withStyle(ChatFormatting.GRAY));
		}
		tooltip.add(Component.literal(space).append(Component.translatable("goggles.chemicaladdon.basin_suspended",
			suspendedMb())).withStyle(suspendedMb() > 0 ? ChatFormatting.YELLOW : ChatFormatting.GRAY));
		tooltip.add(Component.literal(space).append(Component.translatable("goggles.chemicaladdon.basin_sludge",
			sedimentMb(), sludgeCapacityMb())).withStyle(
				sedimentMb() >= sludgeCapacityMb() && sludgeCapacityMb() > 0 ? ChatFormatting.RED : ChatFormatting.GOLD));
		if (ChemicalAddon.ASSAY_ON) {
			Map<ResourceLocation, Integer> sediment = new LinkedHashMap<>();
			for (FluidStack stack : tank.getFluids()) {
				for (Map.Entry<ResourceLocation, Integer> entry : Mixture.deriveSedimentAmounts(stack).entrySet()) {
					sediment.merge(entry.getKey(), entry.getValue(), Integer::sum);
				}
			}
			if (!sediment.isEmpty()) {
				tooltip.add(Component.literal(space + " ")
					.append(Component.translatable("goggles.chemicaladdon.basin_sludge_contents"))
					.withStyle(ChatFormatting.DARK_GRAY));
				for (Map.Entry<ResourceLocation, Integer> entry : sediment.entrySet()) {
					var item = ForgeRegistries.ITEMS.getValue(entry.getKey());
					String name = item != null && item != Items.AIR
						? new ItemStack(item).getHoverName().getString() : entry.getKey().toString();
					tooltip.add(Component.literal(space + "   • " + name + "  " + entry.getValue() + " mB")
						.withStyle(ChatFormatting.DARK_GRAY));
				}
			}
		}
		tooltip.add(Component.literal(space).append(Component.translatable(sun.key,
			Math.round(solarMbPerStep * 1200f / SOLAR_INTERVAL)))
			.withStyle(sun == Sun.SUNNY ? ChatFormatting.YELLOW : sun == Sun.SPENT ? ChatFormatting.AQUA : ChatFormatting.GRAY));
		tooltip.add(Component.literal(space).append(Component.translatable("goggles.chemicaladdon.basin_ports"))
			.withStyle(ChatFormatting.DARK_GRAY));
		return true;
	}

	// ---------------------------------------------------------- serialization

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		tag.putInt("clearCredit", clearCreditMb);
		tag.put("clearLayer", clearLayer.writeToNBT(new CompoundTag()));
		tag.put("sludge", sludge.writeToNBT(new CompoundTag()));
		tag.putInt("releaseBaume", releaseBaume);
		tag.putInt("gaugeTtl", gaugeTtl);
		tag.putInt("unclarified", unclarifiedMb);
		tag.putInt("observedTank", observedTankMb);
		tag.putInt("sun", sun.ordinal());
		tag.putInt("solarMb", solarMbPerStep);
		tag.putDouble("solarBudget", solarBudgetMb);
		tag.putInt("spentAt", spentAtMb);
		int[] bits = new int[crust.length];
		for (int i = 0; i < bits.length; i++) bits[i] = Float.floatToRawIntBits(crust[i]);
		tag.putIntArray("crust", bits);
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		clearCreditMb = Math.max(0, tag.getInt("clearCredit"));
		clearLayer = FluidStack.loadFluidStackFromNBT(tag.getCompound("clearLayer"));
		sludge = FluidStack.loadFluidStackFromNBT(tag.getCompound("sludge"));
		releaseBaume = tag.getInt("releaseBaume");
		gaugeTtl = tag.getInt("gaugeTtl");
		unclarifiedMb = Math.max(0, tag.getInt("unclarified"));
		observedTankMb = Math.max(0, tag.getInt("observedTank"));
		sun = Sun.values()[Math.min(Sun.values().length - 1, tag.getInt("sun"))];
		solarMbPerStep = tag.getInt("solarMb");
		solarBudgetMb = tag.getDouble("solarBudget");
		int[] bits = tag.getIntArray("crust");
		crust = new float[bits.length];
		for (int i = 0; i < bits.length; i++) crust[i] = Float.intBitsToFloat(bits[i]);
		spentAtMb = tag.contains("spentAt") ? tag.getInt("spentAt") : -1;
	}

	/** Controller block of the settling basin. */
	public static class SettlingBasinBlock extends Block implements EntityBlock {

		public SettlingBasinBlock(Properties properties) {
			super(properties);
		}

		@Override
		public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
			return new SettlingBasinBlockEntity(pos, state);
		}

		@Nullable
		@Override
		public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
			if (level.isClientSide) {
				return null;
			}
			return (lvl, pos, st, be) -> {
				if (be instanceof SettlingBasinBlockEntity basin) {
					basin.tick();
				}
			};
		}

		@Override
		public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
			BlockHitResult hit) {
			if (level.isClientSide) {
				return InteractionResult.SUCCESS;
			}
			if (level.getBlockEntity(pos) instanceof SettlingBasinBlockEntity basin) {
				if (!basin.isAssembled()) {
					boolean ok = basin.tryAssemble().ok();
					player.displayClientMessage(Component.literal(ok
						? "§a沉淀池成型！"
						: "§c结构不完整：需要铜块或红砖池底 + 一圈以上池壁（3×3 ~ 15×15，深 1~4），控制器嵌在壁中"),
						false);
				} else {
					ItemStack held = player.getItemInHand(hand);
					if (held.is(net.minecraft.tags.ItemTags.SHOVELS)) {
						// L1 manual path: rake the settled bed out by hand (whole items; the rest stays as seed)
						long taken = basin.scoopSediment(player::addItem, s -> player.drop(s, false));
						if (taken > 0) {
							held.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
						} else {
							player.displayClientMessage(Component.translatable("goggles.chemicaladdon.basin_scoop_empty"), true);
						}
						return InteractionResult.SUCCESS;
					}
					// Match Create Basin / reactor-controller container interaction. The
					// side-less capability deliberately resolves to the surface port.
					if (FluidHelper.tryEmptyItemIntoBE(level, player, hand, held, basin)
						|| FluidHelper.tryFillItemFromBE(level, player, hand, held, basin)) {
						return InteractionResult.SUCCESS;
					}
					if (GenericItemEmptying.canItemBeEmptied(level, held)
						|| GenericItemFilling.canItemBeFilled(level, held)) {
						return InteractionResult.SUCCESS;
					}
					player.displayClientMessage(Component.literal(String.format(
						"§7沉淀池 %d×%d×%d（澄清 %d mB/步，底泥 %d/%d mB，清液层 %d mB）—— 侧面溢流取清液，底下排泥",
						basin.getSize(), basin.getSize(), basin.getHeight(),
						basin.interiorArea() * FLUX_MB_PER_BLOCK_STEP,
						basin.sedimentMb(), basin.interiorArea() * basin.getHeight() * SLUDGE_MB_PER_BLOCK_RING,
						basin.getClearLayer().isEmpty() ? basin.getClearCreditMb() : basin.getClearLayer().getAmount())), false);
				}
			}
			return InteractionResult.sidedSuccess(level.isClientSide);
		}
	}
}
