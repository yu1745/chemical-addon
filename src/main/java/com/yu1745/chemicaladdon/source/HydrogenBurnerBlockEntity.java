package com.yu1745.chemicaladdon.source;

import java.util.List;

import javax.annotation.Nullable;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock.HeatLevel;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;
import com.yu1745.chemicaladdon.registry.AllFluids;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.templates.FluidTank;

/**
 * Burns piped hydrogen: every second it takes {@link #MB_PER_SECOND} and stays
 * SEETHING for that second; short of a full second's fuel it goes out. Intake
 * only — nothing can be drained back.
 */
public class HydrogenBurnerBlockEntity extends BlockEntity implements IHaveGoggleInformation {

	/** Hydrogen burned per second of superheat. */
	public static final int MB_PER_SECOND = 10;
	private static final int CAPACITY = 1000;

	private final FluidTank tank = new FluidTank(CAPACITY,
		s -> s.getFluid().isSame(AllFluids.HYDROGEN.get().getSource())) {
		@Override
		public FluidStack drain(int maxDrain, FluidAction action) {
			return FluidStack.EMPTY;
		}

		@Override
		public FluidStack drain(FluidStack resource, FluidAction action) {
			return FluidStack.EMPTY;
		}

		@Override
		protected void onContentsChanged() {
			setChanged();
		}
	};
	private final LazyOptional<FluidTank> fluidCap = LazyOptional.of(() -> tank);

	public HydrogenBurnerBlockEntity(BlockPos pos, BlockState state) {
		super(AllBlockEntities.HYDROGEN_BURNER.get(), pos, state);
	}

	public FluidTank getTank() {
		return tank;
	}

	void serverTick() {
		if (level.getGameTime() % 20 != 0) return;
		boolean lit = tank.getFluidAmount() >= MB_PER_SECOND;
		if (lit) {
			FluidStack fuel = tank.getFluid();
			fuel.shrink(MB_PER_SECOND);
			setChanged();
		}
		HeatLevel heat = lit ? HeatLevel.SEETHING : HeatLevel.NONE;
		if (getBlockState().getValue(BlazeBurnerBlock.HEAT_LEVEL) != heat) {
			level.setBlockAndUpdate(worldPosition, getBlockState().setValue(BlazeBurnerBlock.HEAT_LEVEL, heat));
		}
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
		boolean lit = getBlockState().getValue(BlazeBurnerBlock.HEAT_LEVEL) != HeatLevel.NONE;
		tooltip.add(Component.literal("    ").append(Component.translatable(lit
			? "goggles.chemicaladdon.hydrogen_burner.lit" : "goggles.chemicaladdon.hydrogen_burner.out")
			.withStyle(lit ? ChatFormatting.GOLD : ChatFormatting.GRAY)));
		tooltip.add(Component.literal("    ").append(Component.translatable(
			"goggles.chemicaladdon.hydrogen_burner.fuel", tank.getFluidAmount(), CAPACITY)
			.withStyle(ChatFormatting.AQUA)));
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
		tag.put("Fuel", tank.writeToNBT(new CompoundTag()));
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		tank.readFromNBT(tag.getCompound("Fuel"));
	}
}
