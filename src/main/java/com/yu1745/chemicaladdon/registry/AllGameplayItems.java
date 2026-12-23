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

	/** Salt as the rake throws it out of the pond, still wet with bittern (1/8 rock salt). */
	public static final ItemEntry<net.minecraft.world.item.Item> RAW_SALT =
		REGISTRATE.item("raw_salt", net.minecraft.world.item.Item::new)
			.lang("Raw Sea Salt")
			.register();
	/** Raw salt after fan washing; crushing makes 2 rock salt grains of it. */
	public static final ItemEntry<net.minecraft.world.item.Item> WASHED_SALT =
		REGISTRATE.item("washed_salt", net.minecraft.world.item.Item::new)
			.lang("Washed Sea Salt")
			.register();

	public static void register() {
	}
}
