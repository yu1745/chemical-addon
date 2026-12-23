package com.yu1745.chemicaladdon.fluid;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import com.yu1745.chemicaladdon.ChemicalAddon;

/** Solid species colour table (single source of truth: tools/gen_species.py SOLIDS).
 *  Used to weight-blend suspended-solid tint in a mixture. ARGB, fully opaque. */
public final class SolidColors {
	private SolidColors() {}
	private static final Map<ResourceLocation, Integer> COLORS = new HashMap<>();
	static {
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "rock_salt"), 0xFFE8E0D0);
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "caustic_soda"), 0xFFF4F4F0);
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "soda_ash"), 0xFFF0F0F0);
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "natron"), 0xFFDEE8EA);
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "sodium_bicarbonate"), 0xFFE0E8E0);
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "potassium_chloride"), 0xFFE8E8E0);
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "ammonium_chloride"), 0xFFE8F0E8);
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "limestone"), 0xFFD0D0C0);
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "quicklime"), 0xFFE0E0E0);
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "slaked_lime"), 0xFFE8E8E0);
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "gypsum"), 0xFFE0E0D0);
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "calcium_chloride"), 0xFFE0E8F0);
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "magnesium_chloride"), 0xFFE8E8F0);
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "magnesium_sulfate"), 0xFFF0F0F4);
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "magnesium_hydroxide"), 0xFFEEEEEE);
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "magnesium_carbonate"), 0xFFF0F0F0);
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "pyrite"), 0xFFC8A848);
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "iron_hydroxide"), 0xFFA0522D);
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "ferrous_hydroxide"), 0xFFB7CDC0);
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "copper_carbonate"), 0xFF2FA896);
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "copper_hydroxide"), 0xFF5AA8D8);
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "sulfur"), 0xFFD8D838);
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "coke"), 0xFF4A4A50);
		COLORS.put(new ResourceLocation(ChemicalAddon.MODID, "vanadium_pentoxide"), 0xFFC8963C);
	}

	/** @return the solid's ARGB colour, or -1 (white) if unknown. */
	public static int of(ResourceLocation id) {
		return COLORS.getOrDefault(id, 0xFFFFFFFF);
	}

	/** Whether {@code id} is one of the solid items (the creative tab groups them). */
	public static boolean isSolid(ResourceLocation id) {
		return COLORS.containsKey(id);
	}
}
