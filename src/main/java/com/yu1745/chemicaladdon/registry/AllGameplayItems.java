package com.yu1745.chemicaladdon.registry;

import com.simibubi.create.foundation.data.CreateRegistrate;
import com.tterrag.registrate.util.entry.ItemEntry;
import com.yu1745.chemicaladdon.ChemicalAddon;

/**
 * Hand-written gameplay items (product uses, tools). Kept out of the generated
 * {@code AllItems} so {@code tools/gen_species.py} never overwrites them; their
 * textures still come from that script.
 */
public class AllGameplayItems {

	public static final CreateRegistrate REGISTRATE = ChemicalAddon.registrate();

	/** L5: slaked lime + chlorine; strips the dye from wool, concrete, glass, terracotta, beds, candles. */
	public static final ItemEntry<com.yu1745.chemicaladdon.item.BleachItem> BLEACHING_POWDER =
		REGISTRATE.item("bleaching_powder", com.yu1745.chemicaladdon.item.BleachItem::new)
			.lang("Bleaching Powder")
			.register();

	public static void register() {
	}
}
