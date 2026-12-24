package com.yu1745.chemicaladdon.registry;

import java.util.List;
import java.util.Set;

/**
 * Explicit creative-tab layout (pure Java, no Minecraft/Forge imports so JUnit can verify it).
 *
 * <p>Rows are 9 wide. Two tabs split buildable equipment from chemical substances:
 * <ul>
 *   <li><b>Equipment</b> (39 items — fits on one 45-slot page with no scrolling):
 *       controllers &amp; shells, vessel attachments &amp; filter press, rotary &amp; solids machines,
 *       process machines &amp; heaters, physical &amp; chemical gauges.</li>
 *   <li><b>Substances</b> (85 items — 10 rows):
 *       P1–P6 process materials grouped as {@code solid → grain → solution / slurry},
 *       then gases + thermal oil, sample vial + test papers, and secondary salts / precipitates.</li>
 * </ul>
 *
 * <p>Any registered {@code chemicaladdon} item omitted from both lists and from
 * {@link #HIDDEN_ITEMS} is appended automatically by {@link AllCreativeModeTabs} so new blocks
 * and items never vanish silently.
 */
public final class CreativeTabLayout {

	private CreativeTabLayout() {
	}

	/** Deliberately omitted from creative tabs (still obtainable via {@code /give}). */
	public static final Set<String> HIDDEN_ITEMS = Set.of(
		"temperature_debug", // dev-only temperature pinning stick (AllDebugItems)
		"mixture_bucket"     // internal meta-fluid carrier bucket; has no world block or default NBT
	);

	/** Tab 1: Chemical Equipment (39 items = 4 full rows + 3 items, single page). */
	public static final List<String> EQUIPMENT_ORDER = List.of(
		// Row 0 (9): Vessel controllers (4) & shells / glass (5)
		"reactor_controller",
		"settling_basin",
		"furnace_controller",
		"tower_controller",
		"vessel_steel",
		"tower_jacket",
		"tower_tray",
		"chemical_glass",
		"chemical_glass_pane",

		// Row 1 (9): Vessel attachments (5) & filter press kit (4)
		"stirring_head",
		"gas_distributor",
		"metering_inlet",
		"decant_port",
		"catalyst_tray",
		"filter_press",
		"filter_press_frame",
		"filter_press_screen",
		"filter_press_manifold",

		// Row 2 (9): Large solids-handling & rotary machines (in process order)
		"jaw_crusher",
		"rod_mill",
		"ball_mill",
		"vibrating_screen",
		"bucket_elevator",
		"rotary_kiln",
		"hearth_roaster",
		"drum_filter",
		"drum_flaker",

		// Row 3 (9): Process machines / sources / heaters (6) & physical gauges (3)
		"electrolyzer",
		"sprayer",
		"acid_synthesizer",
		"hydrogen_burner",
		"seawater_intake",
		"salt_rake",
		"thermometer_panel",
		"pressure_gauge_panel",
		"liquid_level_gauge_panel",

		// Row 4 (3): Chemical gauges (3)
		"ph_gauge_panel",
		"baume_gauge_panel",
		"turbidity_gauge_panel"
	);

	/** Tab 2: Chemical Substances (85 items = 9 full rows + 4 items). */
	public static final List<String> SUBSTANCES_ORDER = List.of(
		// Row 0 (9): P1 sea salt & brine (6) + P2 caustic soda (3)
		"salt_ore",
		"raw_salt",
		"washed_salt",
		"rock_salt",
		"rock_salt_grain",
		"brine_bucket",
		"caustic_soda",
		"caustic_soda_grain",
		"caustic_soda_solution_bucket",

		// Row 1 (9): P3 bleach & acid (3) + P4 lime solids (6)
		"sodium_hypochlorite_bucket",
		"bleaching_powder",
		"hydrochloric_acid_bucket",
		"limestone",
		"limestone_grain",
		"quicklime",
		"quicklime_grain",
		"slaked_lime",
		"slaked_lime_grain",

		// Row 2 (9): P4 lime liquids & gypsum (5) + calcium chloride (3) + mixed residue (1)
		"limewater_bucket",
		"milk_of_lime_bucket",
		"gypsum",
		"gypsum_grain",
		"gypsum_slurry_bucket",
		"calcium_chloride",
		"calcium_chloride_grain",
		"calcium_chloride_solution_bucket",
		"mixed_residue",

		// Row 3 (9): P5 soda ash, sodium bicarbonate & natron
		"soda_ash",
		"soda_ash_grain",
		"soda_ash_solution_bucket",
		"sodium_bicarbonate",
		"sodium_bicarbonate_grain",
		"sodium_bicarbonate_solution_bucket",
		"sodium_bicarbonate_slurry_bucket",
		"natron",
		"natron_grain",

		// Row 4 (9): P5 ammonia / NH4Cl (4) + P6 pyrite, sulfur, sulfuric acid & coke (5)
		"ammonia_water_bucket",
		"ammonium_chloride",
		"ammonium_chloride_grain",
		"ammonium_chloride_solution_bucket",
		"pyrite",
		"sulfur",
		"sulfur_grain",
		"sulfuric_acid_bucket",
		"coke",

		// Row 5 (9): Gases (8) + thermal oil (1)
		"hydrogen_bucket",
		"oxygen_bucket",
		"chlorine_bucket",
		"hydrogen_chloride_bucket",
		"carbon_dioxide_bucket",
		"ammonia_bucket",
		"sulfur_dioxide_bucket",
		"sulfur_trioxide_bucket",
		"thermal_oil_bucket",

		// Row 6 (9): Sample flask (1) + qualitative test papers (8)
		"fluid_vial",
		"litmus_paper",
		"phenolphthalein_paper",
		"wide_ph_paper",
		"silver_nitrate_paper",
		"barium_chloride_paper",
		"hypochlorite_paper",
		"ammonium_paper",
		"hardness_paper",

		// Row 7 (9): KCl, MgCl2 & MgSO4 — each [solid, grain, solution]
		"potassium_chloride",
		"potassium_chloride_grain",
		"potassium_chloride_solution_bucket",
		"magnesium_chloride",
		"magnesium_chloride_grain",
		"magnesium_chloride_solution_bucket",
		"magnesium_sulfate",
		"magnesium_sulfate_grain",
		"magnesium_sulfate_solution_bucket",

		// Row 8 (9): Catalyst (1) + Mg hydrox/carb (4) + Fe hydroxides (4)
		"vanadium_pentoxide",
		"magnesium_hydroxide",
		"magnesium_hydroxide_grain",
		"magnesium_carbonate",
		"magnesium_carbonate_grain",
		"iron_hydroxide",
		"iron_hydroxide_grain",
		"ferrous_hydroxide",
		"ferrous_hydroxide_grain",

		// Row 9 (4): Copper compounds
		"copper_carbonate",
		"copper_carbonate_grain",
		"copper_hydroxide",
		"copper_hydroxide_grain"
	);
}
