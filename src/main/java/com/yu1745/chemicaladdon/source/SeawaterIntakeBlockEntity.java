package com.yu1745.chemicaladdon.source;

import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.yu1745.chemicaladdon.fluid.Mixture;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;

/**
 * L1 seawater source (plans/near-term.md, 核心产线 L1). Submerged next to water
 * in an ocean or beach biome, the intake is an endless, rate-limited source a
 * Create pump can draw seawater from. Nothing comes out anywhere else, and the
 * goggles say why.
 *
 * <p>Seawater is a native mixture of standard composition per kg of water
 * (Na 0.469, Cl ≈0.55, Mg 0.053, SO4 0.028, Ca 0.010, K 0.010, HCO3 0.002 mol).
 * Mixture NBT is held at a reference volume, so one solved bucket is copied at
 * any drained amount without touching the kernel again.
 */
public class SeawaterIntakeBlockEntity extends BlockEntity implements IHaveGoggleInformation {

	/** Standard seawater as neutral formulas per kg of water (mol). */
	public static final Map<String, Double> SEAWATER_PER_KG = Map.of(
		"NaCl", 0.469, "MgCl2", 0.0385, "MgSO4", 0.0143, "CaSO4", 0.0103,
		"K2SO4", 0.0036, "KCl", 0.003, "NaHCO3", 0.002);
	/** mB an intake delivers per tick (one bucket per second). */
	public static final int MB_PER_TICK = 50;
	private static final int BUFFER_MB = 1000;

	public enum Status {
		OK("ok"), NOT_SEA("not_sea"), NOT_SUBMERGED("not_submerged");

		final String key;

		Status(String key) {
			this.key = "goggles.chemicaladdon.seawater_intake." + key;
		}
	}

	private static FluidStack seawaterBucket;

	private Status status = Status.NOT_SUBMERGED;
	private int available;
	private final LazyOptional<IFluidHandler> fluidCap = LazyOptional.of(Outlet::new);

	public SeawaterIntakeBlockEntity(BlockPos pos, BlockState state) {
		super(AllBlockEntities.SEAWATER_INTAKE.get(), pos, state);
	}

	/** One bucket of native seawater at 20 °C; solved once, then copied. */
	public static FluidStack seawater(int amountMb) {
		if (seawaterBucket == null) {
			seawaterBucket = Mixture.fromDeclaredComposition(1.0, SEAWATER_PER_KG, 1000, 20, List.of());
		}
		FluidStack out = seawaterBucket.copy();
		out.setAmount(amountMb);
		return out;
	}

	void serverTick() {
		if (level.getGameTime() % 20 == 0) {
			Status next = evaluate();
			if (next != status) {
				status = next;
				setChanged();
				level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
			}
		}
		available = status == Status.OK ? Math.min(BUFFER_MB, available + MB_PER_TICK) : 0;
	}

	private Status evaluate() {
		var biome = level.getBiome(worldPosition);
		if (!biome.is(BiomeTags.IS_OCEAN) && !biome.is(BiomeTags.IS_BEACH)) {
			return Status.NOT_SEA;
		}
		for (Direction d : Direction.values()) {
			var fluid = level.getFluidState(worldPosition.relative(d));
			if (fluid.is(FluidTags.WATER) && fluid.isSource()) {
				return Status.OK;
			}
		}
		return Status.NOT_SUBMERGED;
	}

	public Status getStatus() {
		return status;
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
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
		tooltip.add(Component.literal("    ").append(Component.translatable("block.chemicaladdon.seawater_intake")));
		tooltip.add(Component.literal("     ").append(Component.translatable(status.key))
			.withStyle(status == Status.OK ? ChatFormatting.AQUA : ChatFormatting.GOLD));
		return true;
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		tag.putInt("status", status.ordinal());
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		status = Status.values()[Math.min(Status.values().length - 1, tag.getInt("status"))];
	}

	@Override
	public CompoundTag getUpdateTag() {
		CompoundTag tag = super.getUpdateTag();
		tag.putInt("status", status.ordinal());
		return tag;
	}

	@Override
	public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
		return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
	}

	/** Drain-only, endless while in the sea; pumps see the seawater it would give. */
	private class Outlet implements IFluidHandler {
		@Override
		public int getTanks() {
			return 1;
		}

		@Override
		public FluidStack getFluidInTank(int tank) {
			return available > 0 && level != null && !level.isClientSide ? seawater(available) : FluidStack.EMPTY;
		}

		@Override
		public int getTankCapacity(int tank) {
			return BUFFER_MB;
		}

		@Override
		public boolean isFluidValid(int tank, FluidStack stack) {
			return false;
		}

		@Override
		public int fill(FluidStack resource, FluidAction action) {
			return 0;
		}

		@Override
		public FluidStack drain(FluidStack resource, FluidAction action) {
			if (resource.isEmpty() || !Mixture.isMixture(resource)) {
				return FluidStack.EMPTY;
			}
			return drain(resource.getAmount(), action);
		}

		@Override
		public FluidStack drain(int maxDrain, FluidAction action) {
			int amount = Math.min(maxDrain, available);
			if (amount <= 0 || level == null || level.isClientSide) {
				return FluidStack.EMPTY;
			}
			if (action.execute()) {
				available -= amount;
			}
			return seawater(amount);
		}
	}
}
