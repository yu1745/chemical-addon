package com.yu1745.chemicaladdon.registry;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.fluid.SolidColors;
import com.yu1745.chemicaladdon.item.MixedResidueItem;
import com.yu1745.chemicaladdon.item.SolutionBucketItem;
import com.yu1745.chemicaladdon.item.TestPaperItem;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public class AllCreativeModeTabs {

	private static final DeferredRegister<CreativeModeTab> REGISTER =
		DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ChemicalAddon.MODID);

	public static final RegistryObject<CreativeModeTab> BASE = REGISTER.register("chemical",
		() -> CreativeModeTab.builder()
			.title(Component.translatable("itemGroup.chemicaladdon"))
			.withTabsBefore(CreativeModeTabs.SPAWN_EGGS)
			.icon(() -> new ItemStack(AllItems.SODA_ASH.get()))
			.displayItems((params, output) -> {
				List<Item> items = new ArrayList<>();
				for (Item item : BuiltInRegistries.ITEM) {
					if (ChemicalAddon.MODID.equals(BuiltInRegistries.ITEM.getKey(item).getNamespace())) {
						items.add(item);
					}
				}
				// same kind together; registration order (gen_species table order) within a group
				items.sort(Comparator.comparingInt(AllCreativeModeTabs::group));
				// getDefaultInstance() so pre-filled containers (the packed-mixture
				// solution buckets) carry their fluid NBT straight out of the tab —
				// accept(ItemLike) would build a bare `new ItemStack(item)` with no tag
				items.forEach(item -> output.accept(item.getDefaultInstance()));
			})
			.build());

	/** Tab order: blocks, tools and other items, fluid buckets, solution buckets, slurry buckets,
	 *  solids, grains, mixed residue, test papers. */
	private static int group(Item item) {
		ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
		if (item instanceof BlockItem) return 0;
		if (item instanceof BucketItem) return 2;
		if (item instanceof SolutionBucketItem) {
			return AllContainers.SLURRY_BUCKETS.stream().anyMatch(e -> e.get() == item) ? 4 : 3;
		}
		if (SolidColors.isSolid(id)) return 5;
		if (id.getPath().endsWith("_grain")) return 6;
		if (item instanceof MixedResidueItem) return 7;
		if (item instanceof TestPaperItem) return 8;
		return 1;
	}

	public static void register(IEventBus modEventBus) {
		REGISTER.register(modEventBus);
	}
}
