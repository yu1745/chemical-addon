package com.yu1745.chemicaladdon.composition;

import net.minecraft.resources.ResourceLocation;

/**
 * One diagnostic line of the kernel's phase report. {@code si} is the saturation
 * index ({@code log10(Q/K)}): above 0 supersaturated, about 0 at equilibrium with
 * the solid present, below 0 undersaturated. {@code moved} is the net units moved
 * into the solid this step (negative = dissolved).
 */
public record Speciation(ResourceLocation target, double si, long moved) {}
