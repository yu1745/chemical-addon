package com.yu1745.chemicaladdon.client.jei;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.registry.AllBlocks;
import com.yu1745.chemicaladdon.registry.AllItems;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ItemLike;

/** JEI information pages: how to run the listed processes that have no recipe screen of their own. */
@JeiPlugin
public class ChemicalAddonJei implements IModPlugin {

	private static final ResourceLocation ID = new ResourceLocation(ChemicalAddon.MODID, "jei");

	@Override
	public ResourceLocation getPluginUid() {
		return ID;
	}

	@Override
	public void registerRecipes(IRecipeRegistration registration) {
		info(registration, AllItems.ROCK_SALT.get(), "sea_salt");
		info(registration, AllBlocks.SETTLING_BASIN.get(), "salt_pond", "sea_salt");
		info(registration, AllBlocks.SALT_RAKE.get(), "salt_rake");
		info(registration, AllBlocks.SEAWATER_INTAKE.get(), "seawater_intake");
		info(registration, AllBlocks.ELECTROLYZER.get(), "electrolyzer");
		info(registration, AllBlocks.DRUM_FLAKER.get(), "drum_flaker");
		info(registration, AllBlocks.ROTARY_KILN.get(), "rotary_kiln");
		info(registration, AllBlocks.BALL_MILL.get(), "ball_mill");
		info(registration, AllBlocks.ROD_MILL.get(), "rod_mill");
		info(registration, AllBlocks.DRUM_FILTER.get(), "drum_filter");
		info(registration, AllBlocks.HEARTH_ROASTER.get(), "hearth_roaster");
		info(registration, AllItems.SODA_ASH.get(), "soda");
		info(registration, AllBlocks.CATALYST_TRAY.get(), "sulfuric_acid");
		info(registration, AllItems.VANADIUM_PENTOXIDE.get(), "sulfuric_acid");
		info(registration, AllItems.PYRITE.get(), "sulfuric_acid");
		info(registration, AllBlocks.TOWER_CONTROLLER.get(), "soda");
		info(registration, AllBlocks.REACTOR_CONTROLLER.get(), "kettle_pipes");
		info(registration, AllBlocks.JAW_CRUSHER.get(), "jaw_crusher");
		info(registration, AllBlocks.VIBRATING_SCREEN.get(), "vibrating_screen");
		info(registration, AllBlocks.BUCKET_ELEVATOR.get(), "bucket_elevator");
		info(registration, AllBlocks.SPRAYER.get(), "sprayer");
		info(registration, AllBlocks.ACID_SYNTHESIZER.get(), "acid_synthesizer");
		info(registration, AllBlocks.GAS_DISTRIBUTOR.get(), "bleach");
		info(registration, AllItems.CAUSTIC_SODA.get(), "caustic_soda");
		info(registration, AllBlocks.BAUME_GAUGE_PANEL.get(), "baume");
	}

	private static void info(IRecipeRegistration registration, ItemLike item, String... pages) {
		for (String page : pages) {
			registration.addIngredientInfo(item, Component.translatable("jei.chemicaladdon.info." + page));
		}
	}
}
