package com.yu1745.chemicaladdon.reactor;

import java.util.List;
import java.util.Set;

import com.yu1745.chemicaladdon.fluid.Miscibility;

import net.minecraft.core.BlockPos;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;

/**
 * A pipe on the wall of a kettle. On a sealed kettle it draws what is behind it: gas above the liquid surface, liquid
 * below. A high port on a kettle without gas still gives liquid, but one that has drawn gas stays a gas port until the
 * liquid rises over it, so that no liquor follows when the gas runs out. The lowest ring always counts as submerged.
 */
final class KettlePort implements IFluidHandler {

	private final ReactorControllerBlockEntity kettle;
	private final BlockPos cell;
	private final IFluidHandler whole;
	/** ports of this kettle that have drawn gas (saved with it) */
	private final Set<BlockPos> gasPorts;

	KettlePort(ReactorControllerBlockEntity kettle, BlockPos cell, IFluidHandler whole, Set<BlockPos> gasPorts) {
		this.kettle = kettle;
		this.cell = cell;
		this.whole = whole;
		this.gasPorts = gasPorts;
	}

	private boolean onlyGas() {
		int ring = cell.getY() - kettle.getBlockPos().getY() - kettle.getInteriorBottomRelY();
		if (kettle.isOpen() || ring <= 0 || ring + .5 <= kettle.getLiquidDepth()) {
			gasPorts.remove(cell);
			return false;
		}
		return gasPorts.contains(cell) || kettle.getFluidPhases().stream().anyMatch(Miscibility::isGas);
	}

	private List<FluidStack> behind() {
		List<FluidStack> all = kettle.getFluidPhases();
		return onlyGas() ? all.stream().filter(Miscibility::isGas).toList() : all;
	}

	@Override
	public int getTanks() {
		return Math.max(1, behind().size());
	}

	@Override
	public FluidStack getFluidInTank(int i) {
		List<FluidStack> behind = behind();
		return i < behind.size() ? behind.get(i) : FluidStack.EMPTY;
	}

	@Override
	public int getTankCapacity(int i) {
		return whole.getTankCapacity(0);
	}

	@Override
	public boolean isFluidValid(int i, FluidStack stack) {
		return whole.isFluidValid(0, stack);
	}

	@Override
	public int fill(FluidStack stack, FluidAction action) {
		return whole.fill(stack, action);
	}

	@Override
	public FluidStack drain(FluidStack stack, FluidAction action) {
		if (!onlyGas()) return whole.drain(stack, action);
		return Miscibility.isGas(stack) ? drawGas(stack, action) : FluidStack.EMPTY;
	}

	@Override
	public FluidStack drain(int max, FluidAction action) {
		if (!onlyGas()) return whole.drain(max, action);
		List<FluidStack> gases = behind();
		if (gases.isEmpty() || max <= 0) return FluidStack.EMPTY;
		FluidStack gas = gases.get(0).copy();
		gas.setAmount(max);
		return drawGas(gas, action);
	}

	private FluidStack drawGas(FluidStack gas, FluidAction action) {
		FluidStack drawn = whole.drain(gas, action);
		if (action.execute() && !drawn.isEmpty()) gasPorts.add(cell);
		return drawn;
	}
}
