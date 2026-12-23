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
 *   <li><b>churn</b> — a surface draw beyond the standing supernatant
 *       ({@code clearCreditMb}) is an overdraw: the violence kicks the settled
 *       bed back into suspension (turbidity rises — S17 sees it);</li>
	 *   <li><b>gravity settling</b> — up to {@code area × FLUX_MB_PER_BLOCK_STEP}
	 *       mB of slurry is clarified, moving that slice's proportional share of
	 *       suspended solids into Sediment (the sludge bed),
 *       bounded by the bed capacity; a full bed stalls settling (nothing can
 *       leave suspension — withdraw the underflow);</li>
 *   <li>the freed volume grows the clear supernatant credit.</li>
 * </ol>
 *
 * <p>Two ports (plans/05 §2 进料/溢流/底泥分工), by pipe face: a horizontal side
 * face takes feed and is the <b>overflow</b> (skims clear supernatant; an overdrawn pull
 * entrains suspended solids — 夹带), the bottom face is the <b>underflow</b>
 * (thickened sludge at ~50% solids, reslurried so the filter press downstream
 * splits it again). The basin deliberately does not output dry cake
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
	/** mB of bed resuspended per mB of overdrawn surface lift (a disturbed bed
	 *  gives up twice the overdrawn volume — flocs break apart) */
	public static final double RESUSPEND_RATE = 2.0;

	/** ticks per solar evaporation step */
	public static final int SOLAR_INTERVAL = 40;
	/** mB of water the sun lifts per open interior block per solar step, at a biome temperature of 1.0 */
	public static final double SOLAR_MB_PER_BLOCK = 8;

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
	/** GameTest arenas are underground and share one clock and weather with ~100 parallel tests;
	 *  a test pool declares a clear noon sky (never saved) */
	private boolean openSkyForTest;
	private double solarBoostForTest = 1;
	/** standing clear supernatant (mB) — the clean-withdrawal budget an overflow may skim */
	private int clearCreditMb = 0;
	/** overdraw recorded since the last settle step (mB) — churned back up next step */
	private int overdrawMb = 0;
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
				markDrawn();
				FluidStack available = overflowDrain(resource.getAmount(), FluidAction.SIMULATE);
				if (available.isEmpty() || !available.isFluidEqual(resource)) {
					return FluidStack.EMPTY;
				}
				return overflowDrain(resource.getAmount(), action);
			}

			@Override
			public FluidStack drain(int maxDrain, FluidAction action) {
				markDrawn();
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
				return SettlingBasinBlockEntity.this.tank.drainThickenedUnderflow(1000,
					UNDERFLOW_SOLIDS_FRACTION, FluidAction.SIMULATE);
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
				FluidStack available = SettlingBasinBlockEntity.this.tank.drainThickenedUnderflow(
					resource.getAmount(), UNDERFLOW_SOLIDS_FRACTION, FluidAction.SIMULATE);
				if (available.isEmpty() || !available.isFluidEqual(resource)) {
					return FluidStack.EMPTY;
				}
				return SettlingBasinBlockEntity.this.tank.drainThickenedUnderflow(resource.getAmount(),
					UNDERFLOW_SOLIDS_FRACTION, action);
			}

			@Override
			public FluidStack drain(int maxDrain, FluidAction action) {
				return SettlingBasinBlockEntity.this.tank.drainThickenedUnderflow(maxDrain,
					UNDERFLOW_SOLIDS_FRACTION, action);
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
		// no process state to set (the pool has no status machine)
	}

	@Override
	protected void onStructureInvalidated() {
		clearCreditMb = 0;
		overdrawMb = 0;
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

	private void markDrawn() {
		if (level != null) lastDrawTime = level.getGameTime();
	}

	/** A running pump probes its source every tick, even before the first drop arrives. */
	private boolean isBeingDrawn() {
		return lastDrawTime != Long.MIN_VALUE && level.getGameTime() - lastDrawTime < SOLAR_INTERVAL;
	}

	/**
	 * The surface overflow: skims the clear supernatant (liquid only, the settled
	 * bed's pore liquor protected — same floor as the decant spout). A draw larger
	 * than the standing supernatant punches through into the slurry zone: the pull
	 * entrains suspended solids (夹带) and the violence is recorded as churn.
	 */
	FluidStack overflowDrain(int maxDrain, FluidAction action) {
		if (maxDrain <= 0) {
			return FluidStack.EMPTY;
		}
		if (maxDrain <= clearCreditMb) {
			FluidStack out = tank.decantClear(maxDrain, action);
			if (action.execute() && !out.isEmpty()) {
				clearCreditMb -= out.getAmount();
			}
			return out;
		}
		// overdrawn: the lift pulls tank-average slurry (liquid + suspended; the
		// bed stays) and kicks the bed — resuspended at the next settle step
		FluidStack out = tank.drainSlurryZone(maxDrain, action);
		if (action.execute() && !out.isEmpty()) {
			overdrawMb += Math.max(0, out.getAmount() - clearCreditMb);
			clearCreditMb = 0;
		}
		return out;
	}

	// ------------------------------------------------------------------ tick

	@Override
	protected void vesselTick() {
		if (!isAssembled()) {
			return;
		}
		if (++tickCounter % SETTLE_INTERVAL != 0) {
			return;
		}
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
		// 1) churn: the overdraw recorded since the last step kicks the bed back up
		boolean changed = overdrawMb > 0;
		if (overdrawMb > 0) {
			long resuspended = tank.resuspendSediment(Math.round(overdrawMb * RESUSPEND_RATE) * upmb,
				FluidAction.EXECUTE);
			unclarifiedMb = Math.min(currentTankMb,
				Math.max(unclarifiedMb, (int) Math.ceil(resuspended / (double) upmb)));
			overdrawMb = 0;
		}
		// 2) Process an area-scaled volume of slurry. Move only the proportional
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
		// 3) Once no suspended solid remains, all physically drawable liquor above
		// the bed is supernatant.  The old model added the volume of settled solids
		// to this credit, making e.g. 91 mB of settled solid look like only 91 mB
		// of clear liquor even though the whole liquid layer had clarified.
		if (tank.suspendedUnits() == 0) {
			clearCreditMb = drawableClearLiquid;
		} else {
			clearCreditMb = Math.min(drawableClearLiquid, clearCreditMb + processedMb);
		}
		changed |= clearCreditMb != oldClearCredit;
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
		double warmth = Math.max(0.2, Math.min(2.0, level.getBiome(worldPosition).value().getBaseTemperature()));
		Sun next = !tank.containsEngineBackedMixture() ? Sun.DRY
			: sky[0] == 0 ? Sun.COVERED
			: rain[0] && !openSkyForTest ? Sun.RAIN
			: !level.isDay() && !openSkyForTest ? Sun.NIGHT
			: isBeingDrawn() ? Sun.DRAWING
			: Sun.SUNNY;
		int lifted = 0;
		if (next == Sun.SUNNY && tank.getTotalAmount() == spentAtMb) {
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
				unclarifiedMb = tank.getTotalAmount(); // fresh crystals form throughout the liquid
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
		return AbstractBaumeGaugeBlockEntity.baumeOf(tank);
	}

	@Override
	public String getProcessStatus() {
		return sun.name();
	}

	@Override
	public float getProcessProgress() {
		return 0;
	}

	public void openSkyForTest() {
		openSkyForTest = true;
	}

	/** GameTest only: open sky and {@code boost} times the sunshine, so long drying runs finish quickly. */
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
			tank.getTotalAmount(), tank.getTankCapacity(0))).withStyle(ChatFormatting.GOLD));
		tooltip.add(Component.literal(space).append(Component.translatable("goggles.chemicaladdon.basin_clarification",
			clarificationPerStepMb())).withStyle(ChatFormatting.AQUA));
		tooltip.add(Component.literal(space).append(Component.translatable("goggles.chemicaladdon.basin_clear_credit",
			clearCreditMb)).withStyle(clearCreditMb > 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY));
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
		if (overdrawMb > 0) {
			tooltip.add(Component.literal(space).append(Component.translatable("goggles.chemicaladdon.basin_overdraw",
				overdrawMb)).withStyle(ChatFormatting.RED));
		}
		tooltip.add(Component.literal(space).append(Component.translatable("goggles.chemicaladdon.basin_ports"))
			.withStyle(ChatFormatting.DARK_GRAY));
		return true;
	}

	// ---------------------------------------------------------- serialization

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		tag.putInt("clearCredit", clearCreditMb);
		tag.putInt("overdraw", overdrawMb);
		tag.putInt("unclarified", unclarifiedMb);
		tag.putInt("observedTank", observedTankMb);
		tag.putInt("sun", sun.ordinal());
		tag.putInt("solarMb", solarMbPerStep);
		tag.putDouble("solarBudget", solarBudgetMb);
		tag.putInt("spentAt", spentAtMb);
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		clearCreditMb = Math.max(0, tag.getInt("clearCredit"));
		overdrawMb = Math.max(0, tag.getInt("overdraw"));
		unclarifiedMb = Math.max(0, tag.getInt("unclarified"));
		observedTankMb = Math.max(0, tag.getInt("observedTank"));
		sun = Sun.values()[Math.min(Sun.values().length - 1, tag.getInt("sun"))];
		solarMbPerStep = tag.getInt("solarMb");
		solarBudgetMb = tag.getDouble("solarBudget");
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
						basin.getClearCreditMb())), false);
				}
			}
			return InteractionResult.sidedSuccess(level.isClientSide);
		}
	}
}
