package com.yu1745.chemicaladdon.registry;

import com.simibubi.create.foundation.data.CreateRegistrate;
import com.tterrag.registrate.util.entry.ItemEntry;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.item.PotashFertilizerItem;

/**
 * Hand-written gameplay items (product uses, tools). Kept out of the generated
 * {@code AllItems} so {@code tools/gen_species.py} never overwrites them; their
 * textures still come from that script.
 */
public class AllGameplayItems {

	public static final CreateRegistrate REGISTRATE = ChemicalAddon.registrate();

	/** L1: KCl + bone meal; area growth that also works on cane, cactus and nether wart. */
	public static final ItemEntry<PotashFertilizerItem> POTASH_FERTILIZER =
		REGISTRATE.item("potash_fertilizer", PotashFertilizerItem::new)
			.lang("Potash Fertilizer")
			.register();

	/** L1 + L2: superphosphate + KCl; a 7×7 area brought to maturity. */
	public static final ItemEntry<PotashFertilizerItem> COMPOUND_FERTILIZER =
		REGISTRATE.item("compound_fertilizer", p -> new PotashFertilizerItem(p, 3, 8))
			.lang("Compound Fertilizer")
			.register();

	/** L3: slaked lime on a brush; whitewashes stone and wood. */
	public static final ItemEntry<com.yu1745.chemicaladdon.item.LimeBrushItem> LIME_BRUSH =
		REGISTRATE.item("lime_brush", com.yu1745.chemicaladdon.item.LimeBrushItem::new)
			.lang("Lime Brush")
			.register();

	/** L5: slaked lime + chlorine; strips the dye from wool, concrete, glass, terracotta, beds, candles. */
	public static final ItemEntry<com.yu1745.chemicaladdon.item.BleachItem> BLEACHING_POWDER =
		REGISTRATE.item("bleaching_powder", com.yu1745.chemicaladdon.item.BleachItem::new)
			.lang("Bleaching Powder")
			.register();

	public static void register() {
	}
}
