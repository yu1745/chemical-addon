package com.yu1745.chemicaladdon.fluid;

import com.yu1745.chemicaladdon.ChemicalAddon;

import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * What a Create pipe takes for one and the same stream. Create compares the whole NBT every tick; a liquor that is
 * still reacting, or a gas that is still warming up, would then restart the pipe over and over and never reach its
 * end, and two of them meeting would burst it. Our fluids are one stream whatever their composition and temperature.
 * Only the comparison is loosened: each transfer still moves the source's composition of that very tick.
 */
public final class PipeStream {

	private PipeStream() {}

	public static boolean same(FluidStack a, FluidStack b) {
		return a.isFluidEqual(b) || !a.isEmpty() && !b.isEmpty() && a.getFluid() == b.getFluid() && isOurs(a);
	}

	private static boolean isOurs(FluidStack stack) {
		var id = ForgeRegistries.FLUIDS.getKey(stack.getFluid());
		return id != null && ChemicalAddon.MODID.equals(id.getNamespace());
	}
}
