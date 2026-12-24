package com.yu1745.chemicaladdon.registry;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.fluid.Mixture;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.templates.FluidHandlerItemStack;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public class AllCreativeModeTabs {

	private static final DeferredRegister<CreativeModeTab> REGISTER =
		DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ChemicalAddon.MODID);

	public static final RegistryObject<CreativeModeTab> SUBSTANCES = REGISTER.register("substances",
		() -> CreativeModeTab.builder()
			.title(Component.translatable("itemGroup.chemicaladdon.substances"))
			.withTabsBefore(CreativeModeTabs.SPAWN_EGGS)
			.icon(AllCreativeModeTabs::substancesIcon)
			.displayItems((params, output) ->
				populate(output, CreativeTabLayout.SUBSTANCES_ORDER, false))
			.build());

	public static final RegistryObject<CreativeModeTab> EQUIPMENT = REGISTER.register("equipment",
		() -> CreativeModeTab.builder()
			.title(Component.translatable("itemGroup.chemicaladdon.equipment"))
			.withTabsBefore(SUBSTANCES.getKey())
			.icon(() -> new ItemStack(AllBlocks.ACID_SYNTHESIZER.get()))
			.displayItems((params, output) ->
				populate(output, CreativeTabLayout.EQUIPMENT_ORDER, true))
			.build());

	/** Pre-filled sample flask icon tinted bright chemical teal so the substances tab stands out. */
	private static ItemStack substancesIcon() {
		ItemStack stack = new ItemStack(AllContainers.FLUID_VIAL.get());
		FluidStack sample = new FluidStack(AllFluids.MIXTURE.get().getSource(), 1000);
		sample.getOrCreateTag().putInt(Mixture.KEY_COLOR, 0xFF28BFC8);
		stack.getOrCreateTag().put(FluidHandlerItemStack.FLUID_NBT_KEY, sample.writeToNBT(new CompoundTag()));
		return stack;
	}

	private static void populate(CreativeModeTab.Output output, List<String> explicitOrder, boolean blockFallback) {
		Set<String> placed = new HashSet<>();
		placed.addAll(CreativeTabLayout.EQUIPMENT_ORDER);
		placed.addAll(CreativeTabLayout.SUBSTANCES_ORDER);
		placed.addAll(CreativeTabLayout.HIDDEN_ITEMS);

		// getDefaultInstance() so pre-filled containers (solution/slurry buckets) carry their fluid NBT
		for (String path : explicitOrder) {
			Item item = BuiltInRegistries.ITEM.get(new ResourceLocation(ChemicalAddon.MODID, path));
			if (item != Items.AIR) {
				output.accept(item.getDefaultInstance());
			}
		}

		// Fallback: append any forgotten registered item so new additions never silently disappear.
		for (Item item : BuiltInRegistries.ITEM) {
			ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
			if (!ChemicalAddon.MODID.equals(id.getNamespace()) || placed.contains(id.getPath())) {
				continue;
			}
			boolean isBlock = item instanceof BlockItem;
			if (isBlock == blockFallback) {
				output.accept(item.getDefaultInstance());
			}
		}
	}

	public static void register(IEventBus modEventBus) {
		REGISTER.register(modEventBus);
	}
}
