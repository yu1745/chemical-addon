package com.yu1745.chemicaladdon.registry;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.reactor.BaumeGaugeBlockEntity;
import com.yu1745.chemicaladdon.reactor.BaumeGaugePanelBlockEntity;
import com.yu1745.chemicaladdon.reactor.ChemicalBrickBlockEntity;
import com.yu1745.chemicaladdon.reactor.FurnaceControllerBlockEntity;
import com.yu1745.chemicaladdon.reactor.ElectrolyzerBlockEntity;
import com.yu1745.chemicaladdon.reactor.HeatExchangerBlockEntity;
import com.yu1745.chemicaladdon.reactor.CompressorBlockEntity;
import com.yu1745.chemicaladdon.reactor.CatalystTrayBlockEntity;
import com.yu1745.chemicaladdon.reactor.ConductivityGaugeBlockEntity;
import com.yu1745.chemicaladdon.reactor.ConductivityGaugePanelBlockEntity;
import com.yu1745.chemicaladdon.reactor.CrystallizerControllerBlockEntity;
import com.yu1745.chemicaladdon.reactor.DecantHoseBlockEntity;
import com.yu1745.chemicaladdon.reactor.DecantPortBlockEntity;
import com.yu1745.chemicaladdon.reactor.FilterPressBlockEntity;
import com.yu1745.chemicaladdon.reactor.FilterPressPartBlockEntity;
import com.yu1745.chemicaladdon.reactor.GasDistributorBlockEntity;
import com.yu1745.chemicaladdon.reactor.PhGaugeBlockEntity;
import com.yu1745.chemicaladdon.reactor.PhGaugePanelBlockEntity;
import com.yu1745.chemicaladdon.reactor.PressureGaugeBlockEntity;
import com.yu1745.chemicaladdon.reactor.PressureGaugePanelBlockEntity;
import com.yu1745.chemicaladdon.reactor.ReactorControllerBlockEntity;
import com.yu1745.chemicaladdon.reactor.SettlingBasinBlockEntity;
import com.yu1745.chemicaladdon.reactor.StirringHeadBlockEntity;
import com.yu1745.chemicaladdon.reactor.StatusPortBlockEntity;
import com.yu1745.chemicaladdon.reactor.ThermometerBlockEntity;
import com.yu1745.chemicaladdon.reactor.ThermometerPanelBlockEntity;
import com.yu1745.chemicaladdon.reactor.LiquidLevelGaugeBlockEntity;
import com.yu1745.chemicaladdon.reactor.MeteringInletBlockEntity;
import com.yu1745.chemicaladdon.reactor.LiquidLevelGaugePanelBlockEntity;
import com.yu1745.chemicaladdon.reactor.TurbidityGaugeBlockEntity;
import com.yu1745.chemicaladdon.reactor.TurbidityGaugePanelBlockEntity;
import com.yu1745.chemicaladdon.control.PlcControllerBlockEntity;
import com.yu1745.chemicaladdon.control.PlcIoBlockEntity;
import com.yu1745.chemicaladdon.control.TestPaperDetectorBlockEntity;
import com.yu1745.chemicaladdon.reactor.OrpGaugeBlockEntity;
import com.yu1745.chemicaladdon.control.ProcessSensorBlockEntity;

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

	public static final RegistryObject<BlockEntityType<HeatExchangerBlockEntity>> HEAT_EXCHANGER =
		REGISTER.register("heat_exchanger",
			() -> BlockEntityType.Builder.of(HeatExchangerBlockEntity::new, AllBlocks.HEAT_EXCHANGER.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<CompressorBlockEntity>> COMPRESSOR =
		REGISTER.register("compressor",
			() -> BlockEntityType.Builder.of(CompressorBlockEntity::new, AllBlocks.COMPRESSOR.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<ThermometerBlockEntity>> THERMOMETER =
		REGISTER.register("thermometer",
			() -> BlockEntityType.Builder.of(ThermometerBlockEntity::new, AllBlocks.THERMOMETER.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<ThermometerPanelBlockEntity>> THERMOMETER_PANEL =
		REGISTER.register("thermometer_panel",
			() -> BlockEntityType.Builder.of(ThermometerPanelBlockEntity::new, AllBlocks.THERMOMETER_PANEL.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<PressureGaugeBlockEntity>> PRESSURE_GAUGE =
		REGISTER.register("pressure_gauge",
			() -> BlockEntityType.Builder.of(PressureGaugeBlockEntity::new, AllBlocks.PRESSURE_GAUGE.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<PressureGaugePanelBlockEntity>> PRESSURE_GAUGE_PANEL =
		REGISTER.register("pressure_gauge_panel",
			() -> BlockEntityType.Builder.of(PressureGaugePanelBlockEntity::new, AllBlocks.PRESSURE_GAUGE_PANEL.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<ConductivityGaugeBlockEntity>> CONDUCTIVITY_GAUGE =
		REGISTER.register("conductivity_gauge",
			() -> BlockEntityType.Builder.of(ConductivityGaugeBlockEntity::new, AllBlocks.CONDUCTIVITY_GAUGE.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<ConductivityGaugePanelBlockEntity>> CONDUCTIVITY_GAUGE_PANEL =
		REGISTER.register("conductivity_gauge_panel",
			() -> BlockEntityType.Builder.of(ConductivityGaugePanelBlockEntity::new,
				AllBlocks.CONDUCTIVITY_GAUGE_PANEL.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<PhGaugeBlockEntity>> PH_GAUGE =
		REGISTER.register("ph_gauge",
			() -> BlockEntityType.Builder.of(PhGaugeBlockEntity::new, AllBlocks.PH_GAUGE.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<PhGaugePanelBlockEntity>> PH_GAUGE_PANEL =
		REGISTER.register("ph_gauge_panel",
			() -> BlockEntityType.Builder.of(PhGaugePanelBlockEntity::new, AllBlocks.PH_GAUGE_PANEL.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<BaumeGaugeBlockEntity>> BAUME_GAUGE =
		REGISTER.register("baume_gauge",
			() -> BlockEntityType.Builder.of(BaumeGaugeBlockEntity::new, AllBlocks.BAUME_GAUGE.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<BaumeGaugePanelBlockEntity>> BAUME_GAUGE_PANEL =
		REGISTER.register("baume_gauge_panel",
			() -> BlockEntityType.Builder.of(BaumeGaugePanelBlockEntity::new, AllBlocks.BAUME_GAUGE_PANEL.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<TurbidityGaugeBlockEntity>> TURBIDITY_GAUGE =
		REGISTER.register("turbidity_gauge",
			() -> BlockEntityType.Builder.of(TurbidityGaugeBlockEntity::new, AllBlocks.TURBIDITY_GAUGE.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<TurbidityGaugePanelBlockEntity>> TURBIDITY_GAUGE_PANEL =
		REGISTER.register("turbidity_gauge_panel",
			() -> BlockEntityType.Builder.of(TurbidityGaugePanelBlockEntity::new, AllBlocks.TURBIDITY_GAUGE_PANEL.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<LiquidLevelGaugeBlockEntity>> LIQUID_LEVEL_GAUGE =
		REGISTER.register("liquid_level_gauge",
			() -> BlockEntityType.Builder.of(LiquidLevelGaugeBlockEntity::new, AllBlocks.LIQUID_LEVEL_GAUGE.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<LiquidLevelGaugePanelBlockEntity>> LIQUID_LEVEL_GAUGE_PANEL =
		REGISTER.register("liquid_level_gauge_panel",
			() -> BlockEntityType.Builder.of(LiquidLevelGaugePanelBlockEntity::new, AllBlocks.LIQUID_LEVEL_GAUGE_PANEL.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<CrystallizerControllerBlockEntity>> CRYSTALLIZER_CONTROLLER =
		REGISTER.register("crystallizer_controller",
			() -> BlockEntityType.Builder.of(CrystallizerControllerBlockEntity::new,
				AllBlocks.CRYSTALLIZER_CONTROLLER.get())
				.build(null));

	public static final RegistryObject<BlockEntityType<com.yu1745.chemicaladdon.reactor.TowerControllerBlockEntity>> TOWER_CONTROLLER =
			REGISTER.register("tower_controller",
				() -> BlockEntityType.Builder.of(com.yu1745.chemicaladdon.reactor.TowerControllerBlockEntity::new,
					AllBlocks.TOWER_CONTROLLER.get()).build(null));

	public static final RegistryObject<BlockEntityType<com.yu1745.chemicaladdon.item.WhitewashedBlockEntity>> WHITEWASHED =
			REGISTER.register("whitewashed",
				() -> BlockEntityType.Builder.of(com.yu1745.chemicaladdon.item.WhitewashedBlockEntity::new,
					AllBlocks.WHITEWASHED.get()).build(null));

	public static final RegistryObject<BlockEntityType<com.yu1745.chemicaladdon.source.SeawaterIntakeBlockEntity>> SEAWATER_INTAKE =
			REGISTER.register("seawater_intake",
				() -> BlockEntityType.Builder.of(com.yu1745.chemicaladdon.source.SeawaterIntakeBlockEntity::new,
					AllBlocks.SEAWATER_INTAKE.get()).build(null));

	public static final RegistryObject<BlockEntityType<com.yu1745.chemicaladdon.source.EffluentOutfallBlockEntity>> EFFLUENT_OUTFALL =
			REGISTER.register("effluent_outfall",
				() -> BlockEntityType.Builder.of(com.yu1745.chemicaladdon.source.EffluentOutfallBlockEntity::new,
					AllBlocks.EFFLUENT_OUTFALL.get()).build(null));

	public static final RegistryObject<BlockEntityType<com.yu1745.chemicaladdon.source.HydrogenBurnerBlockEntity>> HYDROGEN_BURNER =
			REGISTER.register("hydrogen_burner",
				() -> BlockEntityType.Builder.of(com.yu1745.chemicaladdon.source.HydrogenBurnerBlockEntity::new,
					AllBlocks.HYDROGEN_BURNER.get()).build(null));

	public static final RegistryObject<BlockEntityType<GasDistributorBlockEntity>> GAS_DISTRIBUTOR =
			REGISTER.register("gas_distributor",
				() -> BlockEntityType.Builder.of(GasDistributorBlockEntity::new, AllBlocks.GAS_DISTRIBUTOR.get())
					.build(null));

	public static final RegistryObject<BlockEntityType<StirringHeadBlockEntity>> STIRRING_HEAD =
			REGISTER.register("stirring_head",
				() -> BlockEntityType.Builder.of(StirringHeadBlockEntity::new, AllBlocks.STIRRING_HEAD.get())
					.build(null));

	public static final RegistryObject<BlockEntityType<CatalystTrayBlockEntity>> CATALYST_TRAY =
			REGISTER.register("catalyst_tray",
				() -> BlockEntityType.Builder.of(CatalystTrayBlockEntity::new, AllBlocks.CATALYST_TRAY.get())
					.build(null));

	public static final RegistryObject<BlockEntityType<StatusPortBlockEntity>> STATUS_PORT =
			REGISTER.register("process_state_transmitter",
				() -> BlockEntityType.Builder.of(StatusPortBlockEntity::new, AllBlocks.STATUS_PORT.get())
					.build(null));

	public static final RegistryObject<BlockEntityType<MeteringInletBlockEntity>> METERING_INLET =
			REGISTER.register("metering_inlet",
				() -> BlockEntityType.Builder.of(MeteringInletBlockEntity::new, AllBlocks.METERING_INLET.get())
					.build(null));

	public static final RegistryObject<BlockEntityType<PlcControllerBlockEntity>> PLC_CONTROLLER =
		REGISTER.register("plc_controller", () -> BlockEntityType.Builder.of(
			PlcControllerBlockEntity::new, AllBlocks.PLC_CONTROLLER.get()).build(null));

	public static final RegistryObject<BlockEntityType<PlcIoBlockEntity>> PLC_IO =
		REGISTER.register("plc_io", () -> BlockEntityType.Builder.of(
			PlcIoBlockEntity::new, AllBlocks.PLC_IO.get()).build(null));

	public static final RegistryObject<BlockEntityType<TestPaperDetectorBlockEntity>> TEST_PAPER_DETECTOR =
		REGISTER.register("test_paper_detector", () -> BlockEntityType.Builder.of(
			TestPaperDetectorBlockEntity::new, AllBlocks.TEST_PAPER_DETECTOR.get()).build(null));

	public static final RegistryObject<BlockEntityType<OrpGaugeBlockEntity>> ORP_GAUGE =
		REGISTER.register("orp_gauge",()->BlockEntityType.Builder.of(OrpGaugeBlockEntity::new,AllBlocks.ORP_GAUGE.get()).build(null));

	public static final RegistryObject<BlockEntityType<ProcessSensorBlockEntity>> PROCESS_SENSOR =
		REGISTER.register("process_sensor",()->BlockEntityType.Builder.of(ProcessSensorBlockEntity::new,AllBlocks.FLOW_METER.get(),AllBlocks.SOLID_BED_GAUGE.get()).build(null));

	public static void register(IEventBus modEventBus) {
		REGISTER.register(modEventBus);
	}
}
