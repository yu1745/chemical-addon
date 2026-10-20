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

	public static void register() {
	}
}
