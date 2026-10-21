package com.yu1745.chemicaladdon.source;

import java.util.List;
import java.util.Objects;

import javax.annotation.Nullable;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.yu1745.chemicaladdon.composition.parity.EngineBridge;
import com.yu1745.chemicaladdon.composition.parity.Kernel;
import com.yu1745.chemicaladdon.composition.parity.KernelSolutionState;
import com.yu1745.chemicaladdon.fluid.Mixture;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;

/**
 * L6 effluent outfall (plans/near-term.md, 核心产线 L6). Disposes of spent
 * liquor so a line never clogs with waste — but only clear, near-neutral water:
 * pH {@link #MIN_PH}–{@link #MAX_PH}, no suspended or settled solids, no gas,
 * nothing that is not aqueous. Anything else is refused and the goggles say why,
 * so acids and caustics must be neutralised (lime, the L3 product) and slurries
 * settled or filtered first. Accepted fluid is gone.
 */
public class EffluentOutfallBlockEntity extends BlockEntity implements IHaveGoggleInformation {

	public static final double MIN_PH = 6.0;
	public static final double MAX_PH = 9.0;

	public enum Verdict {
		IDLE, OK, ACIDIC, ALKALINE, SOLIDS, GAS, NOT_AQUEOUS;

		String key() {
			return "goggles.chemicaladdon.effluent_outfall." + name().toLowerCase();
		}
	}

	private Verdict lastVerdict = Verdict.IDLE;
	private long disposedMb;
	/** The last judged stack's tag, so a pump's simulate/execute pair solves once. */
	@Nullable
	private CompoundTag judgedTag;
	private Verdict judged = Verdict.IDLE;
	private final LazyOptional<IFluidHandler> fluidCap = LazyOptional.of(Drain::new);

	public EffluentOutfallBlockEntity(BlockPos pos, BlockState state) {
		super(AllBlockEntities.EFFLUENT_OUTFALL.get(), pos, state);
	}

	public Verdict getLastVerdict() {
		return lastVerdict;
	}

	public long getDisposedMb() {
		return disposedMb;
	}

	/** Whether this stack may be discharged, and if not, why. */
	public Verdict judge(FluidStack stack) {
		if (stack.getFluid().isSame(Fluids.WATER)) return Verdict.OK;
		if (stack.getFluid().getFluidType().isLighterThanAir()) return Verdict.GAS;
		if (!Mixture.isMixture(stack)) return Verdict.NOT_AQUEOUS;
		if (judgedTag != null && Objects.equals(judgedTag, stack.getTag())) return judged;
		judgedTag = stack.getTag() == null ? null : stack.getTag().copy();
		judged = judgeMixture(stack);
		return judged;
	}

	private static Verdict judgeMixture(FluidStack stack) {
		if (!Mixture.getSuspended(stack).isEmpty() || !Mixture.getSediment(stack).isEmpty()) return Verdict.SOLIDS;
		KernelSolutionState state = Mixture.engineSolution(stack);
		if (state == null) return Verdict.NOT_AQUEOUS;
		double ph;
		try {
			ph = EngineBridge.derive(Kernel.get(), state, List.of()).ph();
		} catch (RuntimeException ex) {
			return Verdict.NOT_AQUEOUS;
		}
		return ph < MIN_PH ? Verdict.ACIDIC : ph > MAX_PH ? Verdict.ALKALINE : Verdict.OK;
	}

	private void record(Verdict verdict, int amount) {
		if (verdict != lastVerdict || amount > 0) {
			lastVerdict = verdict;
			disposedMb += amount;
			setChanged();
		}
	}

	private final class Drain implements IFluidHandler {
		@Override
		public int getTanks() {
			return 1;
		}

		@Override
		public FluidStack getFluidInTank(int tank) {
			return FluidStack.EMPTY;
		}

		@Override
		public int getTankCapacity(int tank) {
			return 1000;
		}

		@Override
		public boolean isFluidValid(int tank, FluidStack stack) {
			return judge(stack) == Verdict.OK;
		}

		@Override
		public int fill(FluidStack resource, FluidAction action) {
			if (resource.isEmpty()) return 0;
			Verdict verdict = judge(resource);
			int taken = verdict == Verdict.OK ? resource.getAmount() : 0;
			if (action.execute() || verdict != Verdict.OK) record(verdict, action.execute() ? taken : 0);
			return taken;
		}

		@Override
		public FluidStack drain(FluidStack resource, FluidAction action) {
			return FluidStack.EMPTY;
		}

		@Override
		public FluidStack drain(int maxDrain, FluidAction action) {
			return FluidStack.EMPTY;
		}
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
		tooltip.add(Component.literal("    ").append(Component.translatable(lastVerdict.key()))
			.withStyle(lastVerdict == Verdict.OK || lastVerdict == Verdict.IDLE ? ChatFormatting.GREEN : ChatFormatting.RED));
		tooltip.add(Component.literal("    ").append(Component.translatable(
			"goggles.chemicaladdon.effluent_outfall.disposed", disposedMb)).withStyle(ChatFormatting.GRAY));
		return true;
	}

	@Override
	public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
		return cap == ForgeCapabilities.FLUID_HANDLER ? fluidCap.cast() : super.getCapability(cap, side);
	}

	@Override
	public void invalidateCaps() {
		super.invalidateCaps();
		fluidCap.invalidate();
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		tag.putString("Verdict", lastVerdict.name());
		tag.putLong("Disposed", disposedMb);
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		try {
			lastVerdict = Verdict.valueOf(tag.getString("Verdict"));
		} catch (IllegalArgumentException ex) {
			lastVerdict = Verdict.IDLE;
		}
		disposedMb = tag.getLong("Disposed");
	}
}
