package com.yu1745.chemicaladdon.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import com.simibubi.create.content.fluids.FluidTransportBehaviour;
import com.yu1745.chemicaladdon.fluid.PipeStream;

import net.minecraftforge.fluids.FluidStack;

/** See {@link PipeStream}. */
@Mixin(value = FluidTransportBehaviour.class, remap = false)
abstract class FluidTransportBehaviourMixin {

	@Redirect(method = "tick", at = @At(value = "INVOKE",
		target = "Lnet/minecraftforge/fluids/FluidStack;isFluidEqual(Lnet/minecraftforge/fluids/FluidStack;)Z"))
	private boolean chemicaladdon$sameStream(FluidStack a, FluidStack b) {
		return PipeStream.same(a, b);
	}
}
