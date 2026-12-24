package com.yu1745.chemicaladdon.registry;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.reactor.BaumeGaugePanelBlockEntity;
import com.yu1745.chemicaladdon.reactor.ChemicalBrickBlockEntity;
import com.yu1745.chemicaladdon.reactor.FurnaceControllerBlockEntity;
import com.yu1745.chemicaladdon.reactor.ElectrolyzerBlockEntity;
import com.yu1745.chemicaladdon.reactor.CatalystTrayBlockEntity;
import com.yu1745.chemicaladdon.reactor.DecantHoseBlockEntity;
import com.yu1745.chemicaladdon.reactor.DecantPortBlockEntity;
import com.yu1745.chemicaladdon.reactor.FilterPressBlockEntity;
import com.yu1745.chemicaladdon.reactor.FilterPressPartBlockEntity;
import com.yu1745.chemicaladdon.reactor.GasDistributorBlockEntity;
import com.yu1745.chemicaladdon.reactor.PhGaugePanelBlockEntity;
import com.yu1745.chemicaladdon.reactor.PressureGaugePanelBlockEntity;
import com.yu1745.chemicaladdon.reactor.ReactorControllerBlockEntity;
import com.yu1745.chemicaladdon.reactor.SettlingBasinBlockEntity;
import com.yu1745.chemicaladdon.reactor.StirringHeadBlockEntity;
import com.yu1745.chemicaladdon.reactor.ThermometerPanelBlockEntity;
import com.yu1745.chemicaladdon.reactor.MeteringInletBlockEntity;
import com.yu1745.chemicaladdon.reactor.LiquidLevelGaugePanelBlockEntity;
import com.yu1745.chemicaladdon.reactor.TurbidityGaugePanelBlockEntity;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public class AllBlockEntities {

	private static final DeferredRegister<BlockEntityType<?>> REGISTER =
		DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ChemicalAddon.MODID);

	public static final RegistryObject<BlockEntityType<ChemicalBrickBlockEntity>> VESSEL_CASING =
		REGISTER.register("vessel_casing",
			() -> BlockEntityType.Builder.of(ChemicalBrickBlockEntity::new,
				AllBlocks.VESSEL_COPPER.get(), AllBlocks.VESSEL_ACID_BRICK.get(), AllBlocks.VESSEL_STEEL.get(),
				AllBlocks.CHEMICAL_GLASS.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<DecantHoseBlockEntity>> DECANT_HOSE =
		REGISTER.register("decant_hose",
			() -> BlockEntityType.Builder.of(DecantHoseBlockEntity::new, AllBlocks.DECANT_HOSE.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<DecantPortBlockEntity>> DECANT_PORT =
		REGISTER.register("decant_port",
			() -> BlockEntityType.Builder.of(DecantPortBlockEntity::new, AllBlocks.DECANT_PORT.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<ReactorControllerBlockEntity>> REACTOR_CONTROLLER =
		REGISTER.register("reactor_controller",
			() -> BlockEntityType.Builder.of(ReactorControllerBlockEntity::new, AllBlocks.REACTOR_CONTROLLER.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<FilterPressBlockEntity>> FILTER_PRESS =
		REGISTER.register("filter_press",
			() -> BlockEntityType.Builder.of(FilterPressBlockEntity::new, AllBlocks.FILTER_PRESS.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<FilterPressPartBlockEntity>> FILTER_PRESS_PART =
		REGISTER.register("filter_press_part",
			() -> BlockEntityType.Builder.of(FilterPressPartBlockEntity::new,
				AllBlocks.FILTER_PRESS_FRAME.get(), AllBlocks.FILTER_PRESS_SCREEN.get(), AllBlocks.FILTER_PRESS_MANIFOLD.get()).build(null));

	public static final RegistryObject<BlockEntityType<SettlingBasinBlockEntity>> SETTLING_BASIN =
		REGISTER.register("settling_basin",
			() -> BlockEntityType.Builder.of(SettlingBasinBlockEntity::new, AllBlocks.SETTLING_BASIN.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<FurnaceControllerBlockEntity>> FURNACE_CONTROLLER =
		REGISTER.register("furnace_controller",
			() -> BlockEntityType.Builder.of(FurnaceControllerBlockEntity::new, AllBlocks.FURNACE_CONTROLLER.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<ElectrolyzerBlockEntity>> ELECTROLYZER =
		REGISTER.register("electrolyzer",
			() -> BlockEntityType.Builder.of(ElectrolyzerBlockEntity::new, AllBlocks.ELECTROLYZER.get())
				.build(null));


	public static final RegistryObject<BlockEntityType<ThermometerPanelBlockEntity>> THERMOMETER_PANEL =
		REGISTER.register("thermometer_panel",
			() -> BlockEntityType.Builder.of(ThermometerPanelBlockEntity::new, AllBlocks.THERMOMETER_PANEL.get())
				.build(null));


	public static final RegistryObject<BlockEntityType<PressureGaugePanelBlockEntity>> PRESSURE_GAUGE_PANEL =
		REGISTER.register("pressure_gauge_panel",
			() -> BlockEntityType.Builder.of(PressureGaugePanelBlockEntity::new, AllBlocks.PRESSURE_GAUGE_PANEL.get())
				.build(null));



	public static final RegistryObject<BlockEntityType<PhGaugePanelBlockEntity>> PH_GAUGE_PANEL =
		REGISTER.register("ph_gauge_panel",
			() -> BlockEntityType.Builder.of(PhGaugePanelBlockEntity::new, AllBlocks.PH_GAUGE_PANEL.get())
				.build(null));


	public static final RegistryObject<BlockEntityType<BaumeGaugePanelBlockEntity>> BAUME_GAUGE_PANEL =
		REGISTER.register("baume_gauge_panel",
			() -> BlockEntityType.Builder.of(BaumeGaugePanelBlockEntity::new, AllBlocks.BAUME_GAUGE_PANEL.get())
				.build(null));


	public static final RegistryObject<BlockEntityType<TurbidityGaugePanelBlockEntity>> TURBIDITY_GAUGE_PANEL =
		REGISTER.register("turbidity_gauge_panel",
			() -> BlockEntityType.Builder.of(TurbidityGaugePanelBlockEntity::new, AllBlocks.TURBIDITY_GAUGE_PANEL.get())
				.build(null));


	public static final RegistryObject<BlockEntityType<LiquidLevelGaugePanelBlockEntity>> LIQUID_LEVEL_GAUGE_PANEL =
		REGISTER.register("liquid_level_gauge_panel",
			() -> BlockEntityType.Builder.of(LiquidLevelGaugePanelBlockEntity::new, AllBlocks.LIQUID_LEVEL_GAUGE_PANEL.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<com.yu1745.chemicaladdon.reactor.TowerControllerBlockEntity>> TOWER_CONTROLLER =
			REGISTER.register("tower_controller",
				() -> BlockEntityType.Builder.of(com.yu1745.chemicaladdon.reactor.TowerControllerBlockEntity::new,
					AllBlocks.TOWER_CONTROLLER.get()).build(null));

	public static final RegistryObject<BlockEntityType<com.yu1745.chemicaladdon.source.SeawaterIntakeBlockEntity>> SEAWATER_INTAKE =
			REGISTER.register("seawater_intake",
				() -> BlockEntityType.Builder.of(com.yu1745.chemicaladdon.source.SeawaterIntakeBlockEntity::new,
					AllBlocks.SEAWATER_INTAKE.get()).build(null));

	public static final RegistryObject<BlockEntityType<com.yu1745.chemicaladdon.source.HydrogenBurnerBlockEntity>> HYDROGEN_BURNER =
			REGISTER.register("hydrogen_burner",
				() -> BlockEntityType.Builder.of(com.yu1745.chemicaladdon.source.HydrogenBurnerBlockEntity::new,
					AllBlocks.HYDROGEN_BURNER.get()).build(null));

	public static final RegistryObject<BlockEntityType<GasDistributorBlockEntity>> GAS_DISTRIBUTOR =
			REGISTER.register("gas_distributor",
				() -> BlockEntityType.Builder.of(GasDistributorBlockEntity::new, AllBlocks.GAS_DISTRIBUTOR.get())
					.build(null));

	public static final RegistryObject<BlockEntityType<com.yu1745.chemicaladdon.reactor.SprayerBlockEntity>> SPRAYER =
			REGISTER.register("sprayer",
				() -> BlockEntityType.Builder.of(com.yu1745.chemicaladdon.reactor.SprayerBlockEntity::new, AllBlocks.SPRAYER.get())
					.build(null));

	public static final RegistryObject<BlockEntityType<com.yu1745.chemicaladdon.source.AcidSynthesizerBlockEntity>> ACID_SYNTHESIZER =
			REGISTER.register("acid_synthesizer",
				() -> BlockEntityType.Builder.of(com.yu1745.chemicaladdon.source.AcidSynthesizerBlockEntity::new, AllBlocks.ACID_SYNTHESIZER.get())
					.build(null));

	public static final RegistryObject<BlockEntityType<com.yu1745.chemicaladdon.reactor.VibratingScreenBlockEntity>> VIBRATING_SCREEN =
			REGISTER.register("vibrating_screen",
				() -> BlockEntityType.Builder.of(com.yu1745.chemicaladdon.reactor.VibratingScreenBlockEntity::new, AllBlocks.VIBRATING_SCREEN.get())
					.build(null));

	public static final RegistryObject<BlockEntityType<com.yu1745.chemicaladdon.reactor.BucketElevatorBlockEntity>> BUCKET_ELEVATOR =
			REGISTER.register("bucket_elevator",
				() -> BlockEntityType.Builder.of(com.yu1745.chemicaladdon.reactor.BucketElevatorBlockEntity::new, AllBlocks.BUCKET_ELEVATOR.get())
					.build(null));

	public static final RegistryObject<BlockEntityType<com.yu1745.chemicaladdon.reactor.DrumFilterBlockEntity>> DRUM_FILTER =
			REGISTER.register("drum_filter",
				() -> BlockEntityType.Builder.of(com.yu1745.chemicaladdon.reactor.DrumFilterBlockEntity::new, AllBlocks.DRUM_FILTER.get())
					.build(null));

	public static final RegistryObject<BlockEntityType<com.yu1745.chemicaladdon.reactor.HearthRoasterBlockEntity>> HEARTH_ROASTER =
			REGISTER.register("hearth_roaster",
				() -> BlockEntityType.Builder.of(com.yu1745.chemicaladdon.reactor.HearthRoasterBlockEntity::new, AllBlocks.HEARTH_ROASTER.get())
					.build(null));

	public static final RegistryObject<BlockEntityType<com.yu1745.chemicaladdon.reactor.JawCrusherBlockEntity>> JAW_CRUSHER =
			REGISTER.register("jaw_crusher",
				() -> BlockEntityType.Builder.of(com.yu1745.chemicaladdon.reactor.JawCrusherBlockEntity::new, AllBlocks.JAW_CRUSHER.get())
					.build(null));

	public static final RegistryObject<BlockEntityType<com.yu1745.chemicaladdon.reactor.DrumMillBlockEntity>> DRUM_MILL =
			REGISTER.register("drum_mill",
				() -> BlockEntityType.Builder.of(com.yu1745.chemicaladdon.reactor.DrumMillBlockEntity::new, AllBlocks.BALL_MILL.get(), AllBlocks.ROD_MILL.get())
					.build(null));

	public static final RegistryObject<BlockEntityType<com.yu1745.chemicaladdon.reactor.LargeGearCasingBlock.Entity>> LARGE_GEAR_CASING =
			REGISTER.register("large_gear_casing",
				() -> BlockEntityType.Builder.of(com.yu1745.chemicaladdon.reactor.LargeGearCasingBlock.Entity::new, AllBlocks.LARGE_GEAR_CASING.get(),
					AllBlocks.LARGE_SHAFT_CASING.get())
					.build(null));

	public static final RegistryObject<BlockEntityType<com.yu1745.chemicaladdon.reactor.LargeCasingBlock.Entity>> LARGE_CASING =
			REGISTER.register("large_casing",
				() -> BlockEntityType.Builder.of(com.yu1745.chemicaladdon.reactor.LargeCasingBlock.Entity::new, AllBlocks.LARGE_CASING.get(), AllBlocks.LARGE_COLUMN_CASING.get())
					.build(null));

	public static final RegistryObject<BlockEntityType<com.yu1745.chemicaladdon.reactor.RotaryKilnBlockEntity>> ROTARY_KILN =
			REGISTER.register("rotary_kiln",
				() -> BlockEntityType.Builder.of(com.yu1745.chemicaladdon.reactor.RotaryKilnBlockEntity::new, AllBlocks.ROTARY_KILN.get())
					.build(null));

	public static final RegistryObject<BlockEntityType<com.yu1745.chemicaladdon.reactor.DrumFlakerBlockEntity>> DRUM_FLAKER =
			REGISTER.register("drum_flaker",
				() -> BlockEntityType.Builder.of(com.yu1745.chemicaladdon.reactor.DrumFlakerBlockEntity::new, AllBlocks.DRUM_FLAKER.get())
					.build(null));

	public static final RegistryObject<BlockEntityType<StirringHeadBlockEntity>> STIRRING_HEAD =
			REGISTER.register("stirring_head",
				() -> BlockEntityType.Builder.of(StirringHeadBlockEntity::new, AllBlocks.STIRRING_HEAD.get())
					.build(null));

	public static final RegistryObject<BlockEntityType<CatalystTrayBlockEntity>> CATALYST_TRAY =
			REGISTER.register("catalyst_tray",
				() -> BlockEntityType.Builder.of(CatalystTrayBlockEntity::new, AllBlocks.CATALYST_TRAY.get())
					.build(null));

	public static final RegistryObject<BlockEntityType<MeteringInletBlockEntity>> METERING_INLET =
			REGISTER.register("metering_inlet",
				() -> BlockEntityType.Builder.of(MeteringInletBlockEntity::new, AllBlocks.METERING_INLET.get())
					.build(null));

	public static void register(IEventBus modEventBus) {
		REGISTER.register(modEventBus);
	}
}
