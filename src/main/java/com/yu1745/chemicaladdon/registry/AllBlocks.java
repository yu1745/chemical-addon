package com.yu1745.chemicaladdon.registry;

import com.simibubi.create.foundation.data.CreateRegistrate;
import com.tterrag.registrate.util.entry.BlockEntry;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.client.connected.ConnectedModelBuilder;
import com.yu1745.chemicaladdon.item.GaugeBlockItem;
import com.yu1745.chemicaladdon.reactor.LiquidLevelGaugeBlock;
import com.yu1745.chemicaladdon.reactor.MeteringInletBlock;
import com.yu1745.chemicaladdon.reactor.FurnaceControllerBlockEntity;
import com.yu1745.chemicaladdon.reactor.ElectrolyzerBlockEntity;
import com.yu1745.chemicaladdon.reactor.HeatExchangerBlockEntity;
import com.yu1745.chemicaladdon.reactor.CompressorBlock;
import com.yu1745.chemicaladdon.reactor.BaumeGaugeBlock;
import com.yu1745.chemicaladdon.reactor.BaumeGaugePanelBlock;
import com.yu1745.chemicaladdon.reactor.LiquidLevelGaugePanelBlock;
import com.yu1745.chemicaladdon.reactor.VesselCasingBlock;
import com.yu1745.chemicaladdon.reactor.CopperVesselCasingBlock;
import com.yu1745.chemicaladdon.reactor.ShellConversion;
import com.yu1745.chemicaladdon.vessel.ShellMaterial;
import com.yu1745.chemicaladdon.reactor.ChemicalGlassBlock;
import com.yu1745.chemicaladdon.reactor.CatalystTrayBlock;
import com.yu1745.chemicaladdon.reactor.ConductivityGaugeBlock;
import com.yu1745.chemicaladdon.reactor.ConductivityGaugePanelBlock;
import com.yu1745.chemicaladdon.reactor.CrystallizerControllerBlock;
import com.yu1745.chemicaladdon.reactor.DecantHoseBlock;
import com.yu1745.chemicaladdon.reactor.DecantPortBlock;
import com.yu1745.chemicaladdon.reactor.FilterPressBlock;
import com.yu1745.chemicaladdon.reactor.FilterPressPartBlock;
import com.yu1745.chemicaladdon.reactor.FilterPressFrameBlock;
import com.yu1745.chemicaladdon.reactor.GasDistributorBlock;
import com.yu1745.chemicaladdon.reactor.PhGaugeBlock;
import com.yu1745.chemicaladdon.reactor.PhGaugePanelBlock;
import com.yu1745.chemicaladdon.reactor.PressureGaugeBlock;
import com.yu1745.chemicaladdon.reactor.PressureGaugePanelBlock;
import com.yu1745.chemicaladdon.reactor.ReactorControllerBlock;
import com.yu1745.chemicaladdon.reactor.SettlingBasinBlockEntity.SettlingBasinBlock;
import com.yu1745.chemicaladdon.reactor.StirringHeadBlock;
import com.yu1745.chemicaladdon.reactor.StatusPortBlock;
import com.yu1745.chemicaladdon.reactor.ThermometerBlock;
import com.yu1745.chemicaladdon.reactor.ThermometerPanelBlock;
import com.yu1745.chemicaladdon.reactor.TurbidityGaugeBlock;
import com.yu1745.chemicaladdon.reactor.TurbidityGaugePanelBlock;
import com.yu1745.chemicaladdon.reactor.OrpGaugeBlock;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.model.generators.ModelFile;
import net.minecraft.world.level.block.state.BlockBehaviour;
import com.yu1745.chemicaladdon.vessel.VesselBlockEntity;
import com.yu1745.chemicaladdon.control.PlcControllerBlock;
import com.yu1745.chemicaladdon.control.PlcIoBlock;
import com.yu1745.chemicaladdon.control.TestPaperDetectorBlock;
import com.yu1745.chemicaladdon.control.ProcessSensorBlock;

import net.minecraft.world.level.material.MapColor;

public class AllBlocks {

	public static final CreateRegistrate REGISTRATE = ChemicalAddon.registrate();

	/**
	 * Opaque casing blocks of the vessel shell, one per {@link ShellMaterial}
	 * (plans/near-term.md, 壳体材质). Copper and brick casings are what vanilla copper
	 * blocks and bricks turn into when a shell validates ({@link ShellConversion});
	 * steel has no vanilla source. Each casing shows its plain base texture (no frame,
	 * so the shell reads as one continuous surface).
	 */
	public static final BlockEntry<CopperVesselCasingBlock> VESSEL_COPPER =
		REGISTRATE.block("vessel_copper", CopperVesselCasingBlock::new)
			.properties(p -> p.mapColor(MapColor.COLOR_ORANGE).sound(SoundType.COPPER).strength(3.0f, 6.0f)
				.requiresCorrectToolForDrops())
			.lang("Copper Vessel Casing")
			.blockstate((ctx, prov) -> prov.getVariantBuilder(ctx.get()).forAllStatesExcept(state -> {
				int stage = state.getValue(CopperVesselCasingBlock.OXIDATION);
				String base = new String[] { "copper_block", "exposed_copper", "weathered_copper", "oxidized_copper" }[stage];
				int chamfer = state.getValue(VesselCasingBlock.CHAMFER);
				if (chamfer > 0) {
					return chamfered(prov, ctx.getName() + "_" + stage, prov.mcLoc("block/" + base), chamfer, null);
				}
				return net.minecraftforge.client.model.generators.ConfiguredModel.builder()
					.modelFile(casingModel(prov, ctx.getName() + "_" + stage, "block/vessel_casing", prov.mcLoc("block/" + base)))
					.build();
			}, CopperVesselCasingBlock.WAXED))
			.tag(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE)
			.register(); // no item: players build with vanilla copper, assembly converts it
	public static final BlockEntry<VesselCasingBlock> VESSEL_ACID_BRICK =
		REGISTRATE.block("vessel_acid_brick", p -> new VesselCasingBlock(p, ShellMaterial.ACID_BRICK))
			.properties(p -> p.mapColor(MapColor.TERRACOTTA_RED).sound(SoundType.STONE).strength(3.0f, 6.0f)
				.requiresCorrectToolForDrops())
			.lang("Acid-Proof Brick Vessel Casing")
			.blockstate((ctx, prov) -> corrodingCasing(prov, ctx.get(), ctx.getName(), "block/vessel_casing",
				prov.mcLoc("block/bricks"), "vessel_etch"))
			.tag(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE)
			.register(); // no item: players build with vanilla bricks
	public static final BlockEntry<VesselCasingBlock> VESSEL_STEEL =
		REGISTRATE.block("vessel_steel", p -> new VesselCasingBlock(p, ShellMaterial.STEEL))
			.properties(p -> p.mapColor(MapColor.METAL).sound(SoundType.METAL).strength(3.0f, 6.0f)
				.requiresCorrectToolForDrops())
			.lang("Steel Vessel Casing")
			// steel = vanilla iron block texture darkened by the block colour handler
			// (ChemicalAddonClient.registerBlockColors), so it matches the vanilla copper / bricks
			.blockstate((ctx, prov) -> corrodingCasing(prov, ctx.get(), ctx.getName(), "block/vessel_casing_tinted",
				prov.mcLoc("block/iron_block"), "vessel_rust"))
			.item()
			.model((ctx, prov) -> prov.withExistingParent(ctx.getName(), prov.modLoc("block/" + ctx.getName() + "_0")))
			.build()
			.tag(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE)
			.register();

	/** A corner-column casing of an assembled shell: the OBJ chamfer prism (tools/gen_chamfer_obj.py),
	 *  turned to its corner (1 = south-east); {@code stain} adds the corrosion overlay when non-null. */
	private static net.minecraftforge.client.model.generators.ConfiguredModel[] chamfered(
		com.tterrag.registrate.providers.RegistrateBlockstateProvider prov, String name,
		net.minecraft.resources.ResourceLocation base, int chamfer,
		@javax.annotation.Nullable net.minecraft.resources.ResourceLocation stain) {
		var model = prov.models().getBuilder(name + "_chamfer")
			.customLoader(net.minecraftforge.client.model.generators.loaders.ObjModelBuilder::begin)
			.modelLocation(prov.modLoc("models/block/" + (stain == null ? "vessel_chamfer" : "vessel_chamfer_stained") + ".obj"))
			.flipV(false).emissiveAmbient(false).end()
			.texture("particle", base).texture("base", base)
			.renderType(prov.mcLoc("cutout"));
		if (stain != null) model.texture("stain", stain);
		return net.minecraftforge.client.model.generators.ConfiguredModel.builder()
			.modelFile(model).rotationY((chamfer - 1) * 90).build();
	}

	/** Casing with a corrosion overlay ({@code <stain>_1..3}) per {@link VesselCasingBlock#CORROSION} stage. */
	private static void corrodingCasing(com.tterrag.registrate.providers.RegistrateBlockstateProvider prov,
		net.minecraft.world.level.block.Block block, String name, String parent,
		net.minecraft.resources.ResourceLocation base, String stain) {
		prov.getVariantBuilder(block).forAllStates(state -> {
			int stage = state.getValue(VesselCasingBlock.CORROSION);
			int chamfer = state.getValue(VesselCasingBlock.CHAMFER);
			if (chamfer > 0) {
				return chamfered(prov, name + "_" + stage, base, chamfer,
					stage == 0 ? null : prov.modLoc("block/" + stain + "_" + stage));
			}
			var model = stage == 0 ? casingModel(prov, name + "_0", parent, base)
				: casingModel(prov, name + "_" + stage, parent + "_stained", base)
					.texture("stain", prov.modLoc("block/" + stain + "_" + stage));
			return net.minecraftforge.client.model.generators.ConfiguredModel.builder().modelFile(model).build();
		});
	}

	/** Vessel controller: the Blender-built model (tools/blender/controllers.py), front turned to FACING. */
	private static void controllerBlockstate(com.tterrag.registrate.providers.RegistrateBlockstateProvider prov,
		net.minecraft.world.level.block.Block block, String name) {
		prov.horizontalBlock(block, prov.models().getExistingFile(prov.modLoc("block/" + name)));
	}

	/** Instrument housing: tinted vanilla iron under a brass-framed device face (textures/block/<name>.png). */
	private static ModelFile instrumentModel(com.tterrag.registrate.providers.RegistrateBlockstateProvider prov, String name) {
		return instrumentModel(prov, name, name);
	}

	private static ModelFile instrumentModel(com.tterrag.registrate.providers.RegistrateBlockstateProvider prov, String name,
		String face) {
		return prov.models().withExistingParent(name, prov.modLoc("block/instrument"))
			.texture("base", prov.mcLoc("block/iron_block"))
			.texture("face", prov.modLoc("block/" + face));
	}

	/** Directional shell part (front = SOUTH, faces the interior): tinted iron housing under
	 *  {@code <name>_front/_back/_side} brass overlays from gen_casing_textures.py. */
	private static ModelFile shellPartModel(com.tterrag.registrate.providers.RegistrateBlockstateProvider prov, String name) {
		var b = prov.models().withExistingParent(name, prov.modLoc("block/shell_part"))
			.texture("base", prov.mcLoc("block/iron_block"))
			.texture("north", prov.modLoc("block/" + name + "_back"))
			.texture("south", prov.modLoc("block/" + name + "_front"));
		for (String side : new String[] { "up", "down", "east", "west" }) {
			b.texture(side, prov.modLoc("block/" + name + "_side"));
		}
		return b;
	}

	/** Casing model: the plain base texture (models/block/vessel_casing.json). */
	private static net.minecraftforge.client.model.generators.BlockModelBuilder casingModel(
		com.tterrag.registrate.providers.RegistrateBlockstateProvider prov, String name, String parent,
		net.minecraft.resources.ResourceLocation base) {
		return prov.models().withExistingParent(name, prov.modLoc(parent))
			.texture("base", base)
			.renderType(prov.mcLoc("cutout"));
	}

	/** Transparent shell block ("seared glass"): same structural series, lets you watch the fluid.
	 *  Connected textures via the vendored Mantle {@code chemicaladdon:connected} loader, on
	 *  Tinkers' clear_glass texture set (attribution in THIRD_PARTY.md). */
	public static final BlockEntry<ChemicalGlassBlock> CHEMICAL_GLASS =
		REGISTRATE.block("chemical_glass", ChemicalGlassBlock::new)
			.properties(p -> p.mapColor(MapColor.NONE).strength(0.3f)
				.noOcclusion()
				.isRedstoneConductor((a, b, c) -> false)
				.isSuffocating((a, b, c) -> false)
				.isViewBlocking((a, b, c) -> false))
			.lang("Chemical Glass")
			.blockstate((ctx, prov) -> {
				// cube_all on our clear_glass texture + connected-texture custom loader
				// ("cornerless_full": edges drop where neighbours of the same block connect).
				// Concrete BlockModelBuilder (not ModelBuilder<?>): javac cannot infer the
				// self-referential ConnectedModelBuilder<T extends ModelBuilder<T>> bound
				// through a wildcard capture.
				net.minecraftforge.client.model.generators.BlockModelBuilder model =
					prov.models().cubeAll(ctx.getName(), prov.modLoc("block/clear_glass"));
				model.customLoader(ConnectedModelBuilder::new).connected("all", "cornerless_full");
				prov.simpleBlock(ctx.get(), model.renderType(prov.mcLoc("cutout")));
			})
			.addLayer(() -> RenderType::cutoutMipped)
			.simpleItem()
			.register();

	/** Frameless glass pane from soda glass (L4 consumer). */
	public static final BlockEntry<net.minecraft.world.level.block.IronBarsBlock> CHEMICAL_GLASS_PANE =
		REGISTRATE.block("chemical_glass_pane", net.minecraft.world.level.block.IronBarsBlock::new)
			.initialProperties(() -> net.minecraft.world.level.block.Blocks.GLASS_PANE)
			.lang("Chemical Glass Pane")
			.blockstate((ctx, prov) -> prov.paneBlockWithRenderType(ctx.get(), prov.modLoc("block/clear_glass_pane"),
				prov.modLoc("block/clear_glass_pane_top"), prov.mcLoc("cutout")))
			.addLayer(() -> RenderType::cutoutMipped)
			.item().model((c, p) -> p.generated(c, p.modLoc("block/clear_glass_pane"))).build()
			.register();

	/** Decant hose (分液软管): a transient conversion of Create's Hose Pulley that drains the lightest phase. */
	public static final BlockEntry<DecantHoseBlock> DECANT_HOSE =
		REGISTRATE.block("decant_hose", DecantHoseBlock::new)
			.properties(p -> p.mapColor(MapColor.METAL).strength(2.0f, 6.0f).noOcclusion())
			.lang("Decant Hose")
			// reuse Create's hose pulley model (the visible block is the BE-rendered
			// coil anyway). UncheckedModelFile: datagen's existence check cannot see
			// into the slim Create jar (no assets), the model resolves at runtime.
			.blockstate((ctx, prov) -> prov.simpleBlock(ctx.get(),
				new ModelFile.UncheckedModelFile(new ResourceLocation("create", "block/hose_pulley/block"))))
			.register();

	/** One-way drain port (分液口): a shell block whose FLUID_HANDLER drains only the densest phase. */
	public static final BlockEntry<DecantPortBlock> DECANT_PORT =
		REGISTRATE.block("decant_port", DecantPortBlock::new)
			.properties(p -> p.mapColor(MapColor.METAL).strength(2.0f, 6.0f))
			.lang("Decant Port")
			.blockstate((ctx, prov) -> prov.simpleBlock(ctx.get(), instrumentModel(prov, ctx.getName())))
			.simpleItem()
			.register();

	public static final BlockEntry<ReactorControllerBlock> REACTOR_CONTROLLER =
		REGISTRATE.block("reactor_controller", ReactorControllerBlock::new)
			.properties(p -> p.mapColor(MapColor.METAL).strength(3.0f, 6.0f))
			.lang("Reactor Controller")
			.blockstate((ctx, prov) -> controllerBlockstate(prov, ctx.get(), ctx.getName()))
			.simpleItem()
			.register();

	public static final BlockEntry<FilterPressBlock> FILTER_PRESS =
		REGISTRATE.block("filter_press", FilterPressBlock::new)
			.properties(p -> p.mapColor(MapColor.COLOR_ORANGE).strength(3.0f, 6.0f).noOcclusion())
			.lang("Filter Press")
			.blockstate((ctx, prov) -> prov.horizontalBlock(ctx.get(),
				prov.models().getExistingFile(prov.modLoc("block/filter_press"))))
			.simpleItem()
			.register();

	public static final BlockEntry<FilterPressFrameBlock> FILTER_PRESS_FRAME =
		REGISTRATE.block("filter_press_frame", FilterPressFrameBlock::new)
			.properties(p -> p.mapColor(MapColor.METAL).strength(3, 6).noOcclusion())
			.lang("Filter Press Frame")
			.blockstate((ctx, prov) -> {
				var builder = prov.getMultipartBuilder(ctx.get());
				for (Direction face : Direction.values()) {
					var connection = net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(face);
					builder.part().modelFile(prov.models().getExistingFile(prov.modLoc("block/filter_press_frame/arm_" + face.getSerializedName())))
						.addModel().condition(connection, true).end();
					builder.part().modelFile(prov.models().getExistingFile(prov.modLoc("block/filter_press_frame/cap_" + face.getSerializedName())))
						.addModel().condition(connection, false).end();
				}
				for (var role : new FilterPressPartBlock.Role[] {FilterPressPartBlock.Role.FEED, FilterPressPartBlock.Role.WASH, FilterPressPartBlock.Role.CAKE})
					builder.part().modelFile(prov.models().getExistingFile(prov.modLoc("block/filter_press_frame/" + role.getSerializedName())))
						.addModel().condition(FilterPressPartBlock.ROLE, role).end();
			}).simpleItem().register();
	public static final BlockEntry<FilterPressPartBlock> FILTER_PRESS_SCREEN = filterPressPart("filter_press_screen", "Filter Press Screen");
	public static final BlockEntry<FilterPressPartBlock> FILTER_PRESS_MANIFOLD = filterPressPart("filter_press_manifold", "Filter Press Manifold");

	private static BlockEntry<FilterPressPartBlock> filterPressPart(String id, String lang) {
		return REGISTRATE.block(id, FilterPressPartBlock::new)
			.properties(p -> p.mapColor(MapColor.COLOR_ORANGE).strength(3.0f, 6.0f).noOcclusion())
			.lang(lang)
			.blockstate((ctx, prov) -> prov.getVariantBuilder(ctx.get()).forAllStates(state ->
				net.minecraftforge.client.model.generators.ConfiguredModel.builder()
					.modelFile(prov.models().getExistingFile(prov.modLoc("block/" + id)))
					.rotationY((int) state.getValue(FilterPressPartBlock.FACING).toYRot()).build()))
			.simpleItem().register();
	}

	public static final BlockEntry<SettlingBasinBlock> SETTLING_BASIN =
		REGISTRATE.block("settling_basin", SettlingBasinBlock::new)
			.properties(p -> p.mapColor(MapColor.METAL).strength(3.0f, 6.0f))
			.lang("Settling Basin")
			.blockstate((ctx, prov) -> prov.simpleBlock(ctx.get(), prov.models()
				.cubeAll(ctx.getName(), prov.modLoc("block/" + ctx.getName()))))
			.simpleItem()
			.register();

	/** 施工包 D：煅烧炉控制器（炉式拓扑）。 */
	public static final BlockEntry<FurnaceControllerBlockEntity.FurnaceControllerBlock> FURNACE_CONTROLLER =
		REGISTRATE.block("furnace_controller", FurnaceControllerBlockEntity.FurnaceControllerBlock::new)
			.properties(p -> p.mapColor(MapColor.COLOR_ORANGE).strength(4.0f, 8.0f))
			.lang("Furnace Controller")
			.blockstate((ctx, prov) -> controllerBlockstate(prov, ctx.get(), ctx.getName()))
			.simpleItem()
			.register();

	/** 施工包 F：压缩机（壁挂壳件，FE 保压发布 pressurized 能力）。 */
	public static final BlockEntry<CompressorBlock> COMPRESSOR =
		REGISTRATE.block("compressor", CompressorBlock::new)
			.properties(p -> p.mapColor(MapColor.COLOR_LIGHT_GRAY).strength(3.0f, 6.0f))
			.lang("Compressor")
			.blockstate((ctx, prov) -> prov.simpleBlock(ctx.get(), prov.models()
				.cubeAll(ctx.getName(), prov.modLoc("block/" + ctx.getName()))))
			.simpleItem()
			.register();

	/** 施工包 F：换热器（两股只交换能量不交换组成）。 */
	public static final BlockEntry<HeatExchangerBlockEntity.HeatExchangerBlock> HEAT_EXCHANGER =
		REGISTRATE.block("heat_exchanger", HeatExchangerBlockEntity.HeatExchangerBlock::new)
			.properties(p -> p.mapColor(MapColor.COLOR_GRAY).strength(3.0f, 6.0f))
			.lang("Heat Exchanger")
			.blockstate((ctx, prov) -> prov.simpleBlock(ctx.get(), prov.models()
				.cubeAll(ctx.getName(), prov.modLoc("block/" + ctx.getName()))))
			.simpleItem()
			.register();

	/** 施工包 F：电解槽（专用单方块，FE 驱动的氯碱/水电解）。 */
	public static final BlockEntry<ElectrolyzerBlockEntity.ElectrolyzerBlock> ELECTROLYZER =
		REGISTRATE.block("electrolyzer", ElectrolyzerBlockEntity.ElectrolyzerBlock::new)
			.properties(p -> p.mapColor(MapColor.COLOR_CYAN).strength(3.0f, 6.0f))
			.lang("Electrolyzer")
			.blockstate((ctx, prov) -> prov.simpleBlock(ctx.get(), prov.models()
				.cubeAll(ctx.getName(), prov.modLoc("block/" + ctx.getName()))))
			.simpleItem()
			.register();

	/** S02 thermometer (温度计, 方块形式): a full-cube shell block that doubles as a temperature gauge.
	 *  In the {@code vessel_walls} tag, so it can fill a wall position of the reactor and reads its own vessel. */
	public static final BlockEntry<ThermometerBlock> THERMOMETER =
		REGISTRATE.block("thermometer", ThermometerBlock::new)
			.properties(p -> p.mapColor(MapColor.METAL).strength(2.0f, 6.0f))
			.lang("Thermometer")
			.blockstate((ctx, prov) -> prov.simpleBlock(ctx.get(), instrumentModel(prov, ctx.getName())))
			// gaugeBlockItem: the icon is a custom-rendered itemstack (builtin/entity
			// model + BEWLR drawing the block model with the needle at its zero position)
			.item(GaugeBlockItem::new)
			.model((ctx, prov) -> prov.getBuilder(ctx.getName())
	.parent(new ModelFile.UncheckedModelFile("builtin/entity")))
			.build()
			.register();

	/** S02 thermometer (温度计, 薄板形式): a thin face-mounted plate reading the reactor behind it. */
	public static final BlockEntry<ThermometerPanelBlock> THERMOMETER_PANEL =
		REGISTRATE.block("thermometer_panel", ThermometerPanelBlock::new)
			.properties(p -> p.mapColor(MapColor.METAL).strength(1.5f, 4.0f)
				.noOcclusion()
				.isRedstoneConductor((a, b, c) -> false)
				.isSuffocating((a, b, c) -> false)
				.isViewBlocking((a, b, c) -> false))
			.lang("Thermometer Panel")
			// FACING-aware variants; the 2px plate model itself is hand-written in
			// main resources (custom elements — datagen only links to it)
			.blockstate((ctx, prov) -> plateVariants(prov, ctx.get(), ctx.getName()))
			.item(GaugeBlockItem::new)
			.model((ctx, prov) -> prov.getBuilder(ctx.getName())
	.parent(new ModelFile.UncheckedModelFile("builtin/entity")))
			.build()
			.register();

	/** S03 pressure gauge (压力表, 方块形式): a full-cube shell block that doubles as a pressure gauge.
	 *  In the {@code vessel_walls} tag, so it can fill a wall position of the reactor and reads its own vessel. */
	public static final BlockEntry<PressureGaugeBlock> PRESSURE_GAUGE =
		REGISTRATE.block("pressure_gauge", PressureGaugeBlock::new)
			.properties(p -> p.mapColor(MapColor.METAL).strength(2.0f, 6.0f))
			.lang("Pressure Gauge")
			.blockstate((ctx, prov) -> prov.simpleBlock(ctx.get(),
				instrumentModel(prov, ctx.getName())))
			.item(GaugeBlockItem::new)
			.model((ctx, prov) -> prov.getBuilder(ctx.getName())
	.parent(new ModelFile.UncheckedModelFile("builtin/entity")))
			.build()
			.register();

	/** S03 pressure gauge (压力表, 薄板形式): a thin face-mounted plate reading the reactor behind it. */
	public static final BlockEntry<PressureGaugePanelBlock> PRESSURE_GAUGE_PANEL =
		REGISTRATE.block("pressure_gauge_panel", PressureGaugePanelBlock::new)
			.properties(p -> p.mapColor(MapColor.METAL).strength(1.5f, 4.0f)
				.noOcclusion()
				.isRedstoneConductor((a, b, c) -> false)
				.isSuffocating((a, b, c) -> false)
				.isViewBlocking((a, b, c) -> false))
			.lang("Pressure Gauge Panel")
			// same dual-form pattern as the thermometer panel (S02)
			.blockstate((ctx, prov) -> plateVariants(prov, ctx.get(), ctx.getName()))
			.item(GaugeBlockItem::new)
			.model((ctx, prov) -> prov.getBuilder(ctx.getName())
	.parent(new ModelFile.UncheckedModelFile("builtin/entity")))
			.build()
			.register();

	/** S18 conductivity gauge (电导率计, 方块形式, U16.5): vessel shell block reading ionic strength. */
	public static final BlockEntry<ConductivityGaugeBlock> CONDUCTIVITY_GAUGE =
		REGISTRATE.block("conductivity_gauge", ConductivityGaugeBlock::new)
			.properties(p -> p.mapColor(MapColor.METAL).strength(2.0f, 6.0f))
			.lang("Conductivity Gauge")
			.blockstate((ctx, prov) -> prov.simpleBlock(ctx.get(),
				instrumentModel(prov, ctx.getName())))
			.item(GaugeBlockItem::new)
			.model((ctx, prov) -> prov.getBuilder(ctx.getName())
	.parent(new ModelFile.UncheckedModelFile("builtin/entity")))
			.build()
			.register();

	/** S18 conductivity gauge (电导率计, 薄板形式, U16.5): thin face-mounted plate reading ionic strength. */
	public static final BlockEntry<ConductivityGaugePanelBlock> CONDUCTIVITY_GAUGE_PANEL =
			REGISTRATE.block("conductivity_gauge_panel", ConductivityGaugePanelBlock::new)
				.properties(p -> p.mapColor(MapColor.METAL).strength(1.5f, 4.0f)
					.noOcclusion()
					.isRedstoneConductor((a, b, c) -> false)
					.isSuffocating((a, b, c) -> false)
					.isViewBlocking((a, b, c) -> false))
				.lang("Conductivity Gauge Panel")
				.blockstate((ctx, prov) -> plateVariants(prov, ctx.get(), ctx.getName()))
				.item(GaugeBlockItem::new)
				.model((ctx, prov) -> prov.getBuilder(ctx.getName())
					.parent(new ModelFile.UncheckedModelFile("builtin/entity")))
				.build()
				.register();

	/** S16 pH gauge (pH 计, 方块形式, U17): vessel shell block reading H⁺ activity (Kw on the alkaline side). */
	public static final BlockEntry<PhGaugeBlock> PH_GAUGE =
			REGISTRATE.block("ph_gauge", PhGaugeBlock::new)
				.properties(p -> p.mapColor(MapColor.METAL).strength(2.0f, 6.0f))
				.lang("pH Gauge")
				.blockstate((ctx, prov) -> prov.simpleBlock(ctx.get(),
					instrumentModel(prov, ctx.getName())))
				.item(GaugeBlockItem::new)
				.model((ctx, prov) -> prov.getBuilder(ctx.getName())
					.parent(new ModelFile.UncheckedModelFile("builtin/entity")))
				.build()
				.register();

	/** S16 pH gauge (pH 计, 薄板形式, U17): thin face-mounted plate reading H⁺ activity. */
	public static final BlockEntry<PhGaugePanelBlock> PH_GAUGE_PANEL =
			REGISTRATE.block("ph_gauge_panel", PhGaugePanelBlock::new)
				.properties(p -> p.mapColor(MapColor.METAL).strength(1.5f, 4.0f)
					.noOcclusion()
					.isRedstoneConductor((a, b, c) -> false)
					.isSuffocating((a, b, c) -> false)
					.isViewBlocking((a, b, c) -> false))
				.lang("pH Gauge Panel")
				.blockstate((ctx, prov) -> plateVariants(prov, ctx.get(), ctx.getName()))
				.item(GaugeBlockItem::new)
				.model((ctx, prov) -> prov.getBuilder(ctx.getName())
					.parent(new ModelFile.UncheckedModelFile("builtin/entity")))
				.build()
				.register();

	/** S04 Baumé gauge (波美计, 方块形式, U17): vessel shell block reading dissolved-solids density. */
	public static final BlockEntry<BaumeGaugeBlock> BAUME_GAUGE =
			REGISTRATE.block("baume_gauge", BaumeGaugeBlock::new)
				.properties(p -> p.mapColor(MapColor.METAL).strength(2.0f, 6.0f))
				.lang("Baumé Gauge")
				.blockstate((ctx, prov) -> prov.simpleBlock(ctx.get(),
					instrumentModel(prov, ctx.getName())))
				.item(GaugeBlockItem::new)
				.model((ctx, prov) -> prov.getBuilder(ctx.getName())
					.parent(new ModelFile.UncheckedModelFile("builtin/entity")))
				.build()
				.register();

	/** S04 Baumé gauge (波美计, 薄板形式, U17): thin face-mounted plate reading dissolved-solids density. */
	public static final BlockEntry<BaumeGaugePanelBlock> BAUME_GAUGE_PANEL =
			REGISTRATE.block("baume_gauge_panel", BaumeGaugePanelBlock::new)
				.properties(p -> p.mapColor(MapColor.METAL).strength(1.5f, 4.0f)
					.noOcclusion()
					.isRedstoneConductor((a, b, c) -> false)
					.isSuffocating((a, b, c) -> false)
					.isViewBlocking((a, b, c) -> false))
				.lang("Baumé Gauge Panel")
				.blockstate((ctx, prov) -> plateVariants(prov, ctx.get(), ctx.getName()))
				.item(GaugeBlockItem::new)
				.model((ctx, prov) -> prov.getBuilder(ctx.getName())
					.parent(new ModelFile.UncheckedModelFile("builtin/entity")))
				.build()
				.register();

	/** S17 turbidity gauge (浊度计, 方块形式, U17): vessel shell block reading suspended solids in 4 bins. */
	public static final BlockEntry<TurbidityGaugeBlock> TURBIDITY_GAUGE =
			REGISTRATE.block("turbidity_gauge", TurbidityGaugeBlock::new)
				.properties(p -> p.mapColor(MapColor.METAL).strength(2.0f, 6.0f))
				.lang("Turbidity Gauge")
				.blockstate((ctx, prov) -> prov.simpleBlock(ctx.get(),
					instrumentModel(prov, ctx.getName())))
				.item(GaugeBlockItem::new)
				.model((ctx, prov) -> prov.getBuilder(ctx.getName())
					.parent(new ModelFile.UncheckedModelFile("builtin/entity")))
				.build()
				.register();

	/** S17 turbidity gauge (浊度计, 薄板形式, U17): thin face-mounted plate reading suspended solids in 4 bins. */
	public static final BlockEntry<TurbidityGaugePanelBlock> TURBIDITY_GAUGE_PANEL =
			REGISTRATE.block("turbidity_gauge_panel", TurbidityGaugePanelBlock::new)
				.properties(p -> p.mapColor(MapColor.METAL).strength(1.5f, 4.0f)
					.noOcclusion()
					.isRedstoneConductor((a, b, c) -> false)
					.isSuffocating((a, b, c) -> false)
					.isViewBlocking((a, b, c) -> false))
				.lang("Turbidity Gauge Panel")
				.blockstate((ctx, prov) -> plateVariants(prov, ctx.get(), ctx.getName()))
				.item(GaugeBlockItem::new)
				.model((ctx, prov) -> prov.getBuilder(ctx.getName())
					.parent(new ModelFile.UncheckedModelFile("builtin/entity")))
				.build()
				.register();

	/** S11 liquid-level gauge (液位计, 方块形式): vessel shell block reading the liquid fill percent. */
	public static final BlockEntry<LiquidLevelGaugeBlock> LIQUID_LEVEL_GAUGE =
			REGISTRATE.block("liquid_level_gauge", LiquidLevelGaugeBlock::new)
				.properties(p -> p.mapColor(MapColor.METAL).strength(2.0f, 6.0f))
				.lang("Liquid Level Gauge")
				.blockstate((ctx, prov) -> prov.simpleBlock(ctx.get(),
					instrumentModel(prov, ctx.getName())))
				.item(GaugeBlockItem::new)
				.model((ctx, prov) -> prov.getBuilder(ctx.getName())
					.parent(new ModelFile.UncheckedModelFile("builtin/entity")))
				.build()
				.register();

	/** S11 liquid-level gauge (液位计, 薄板形式): thin face-mounted plate reading the liquid fill percent. */
	public static final BlockEntry<LiquidLevelGaugePanelBlock> LIQUID_LEVEL_GAUGE_PANEL =
			REGISTRATE.block("liquid_level_gauge_panel", LiquidLevelGaugePanelBlock::new)
				.properties(p -> p.mapColor(MapColor.METAL).strength(1.5f, 4.0f)
					.noOcclusion()
					.isRedstoneConductor((a, b, c) -> false)
					.isSuffocating((a, b, c) -> false)
					.isViewBlocking((a, b, c) -> false))
				.lang("Liquid Level Gauge Panel")
				.blockstate((ctx, prov) -> plateVariants(prov, ctx.get(), ctx.getName()))
				.item(GaugeBlockItem::new)
				.model((ctx, prov) -> prov.getBuilder(ctx.getName())
					.parent(new ModelFile.UncheckedModelFile("builtin/entity")))
				.build()
				.register();

	/** M08 endpoint crystalliser (终点结晶器, U17): reactor multiblock + Baumé setpoint + condensate recovery. */
	public static final BlockEntry<CrystallizerControllerBlock> CRYSTALLIZER_CONTROLLER =
			REGISTRATE.block("crystallizer_controller", CrystallizerControllerBlock::new)
				.properties(p -> p.mapColor(MapColor.METAL).strength(3.0f, 6.0f))
				.lang("Crystallizer Controller")
				.blockstate((ctx, prov) -> controllerBlockstate(prov, ctx.get(), ctx.getName()))
				.simpleItem()
				.register();

	/** L4 segmented tower: controller, tray layers that divide it into stages, cooling jacket casing. */
	public static final BlockEntry<com.yu1745.chemicaladdon.reactor.TowerControllerBlock> TOWER_CONTROLLER =
			REGISTRATE.block("tower_controller", com.yu1745.chemicaladdon.reactor.TowerControllerBlock::new)
				.properties(p -> p.mapColor(MapColor.METAL).strength(3.0f, 6.0f))
				.lang("Tower Controller")
				.blockstate((ctx, prov) -> controllerBlockstate(prov, ctx.get(), ctx.getName()))
				.simpleItem()
				.register();

	public static final BlockEntry<net.minecraft.world.level.block.Block> TOWER_TRAY =
			REGISTRATE.block("tower_tray", net.minecraft.world.level.block.Block::new)
				.properties(p -> p.mapColor(MapColor.METAL).sound(SoundType.METAL).strength(2.0f, 6.0f).noOcclusion())
				.lang("Tower Tray")
				.addLayer(() -> net.minecraft.client.renderer.RenderType::cutoutMipped)
				.blockstate((ctx, prov) -> prov.simpleBlock(ctx.get(), prov.models().cubeAll(ctx.getName(), prov.modLoc("block/tower_tray"))))
				.tag(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE)
				.simpleItem()
				.register();

	public static final BlockEntry<VesselCasingBlock> TOWER_JACKET =
		REGISTRATE.block("tower_jacket", p -> new VesselCasingBlock(p, ShellMaterial.STEEL))
			.properties(p -> p.mapColor(MapColor.METAL).sound(SoundType.METAL).strength(3.0f, 6.0f)
				.requiresCorrectToolForDrops())
			.lang("Cooling Jacket Casing")
			.blockstate((ctx, prov) -> prov.getVariantBuilder(ctx.get()).forAllStates(state -> {
				int stage = state.getValue(VesselCasingBlock.CORROSION);
				int chamfer = state.getValue(VesselCasingBlock.CHAMFER);
				if (chamfer > 0) {
					return chamfered(prov, ctx.getName() + "_" + stage, prov.mcLoc("block/iron_block"), chamfer,
						prov.modLoc(stage == 0 ? "block/tower_jacket" : "block/vessel_rust_" + stage));
				}
				var model = casingModel(prov, ctx.getName() + "_" + stage, "block/vessel_casing_tinted_stained",
					prov.mcLoc("block/iron_block"))
					.texture("stain", prov.modLoc(stage == 0 ? "block/tower_jacket" : "block/vessel_rust_" + stage));
				return net.minecraftforge.client.model.generators.ConfiguredModel.builder().modelFile(model).build();
			}))
			.item()
			.model((ctx, prov) -> prov.withExistingParent(ctx.getName(), prov.modLoc("block/" + ctx.getName() + "_0")))
			.build()
			.tag(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE)
			.register();

	/** Saltpeter source: feed organic waste, scrape crude niter off the crust with a shovel. */
	public static final BlockEntry<com.yu1745.chemicaladdon.source.NiterBedBlock> NITER_BED =
			REGISTRATE.block("niter_bed", com.yu1745.chemicaladdon.source.NiterBedBlock::new)
				.initialProperties(() -> net.minecraft.world.level.block.Blocks.COARSE_DIRT)
				.properties(p -> p.randomTicks())
				.lang("Niter Bed")
				.addLayer(() -> net.minecraft.client.renderer.RenderType::cutoutMipped)
				.blockstate((ctx, prov) -> prov.getVariantBuilder(ctx.get()).forAllStates(state -> {
					int crust = state.getValue(com.yu1745.chemicaladdon.source.NiterBedBlock.CRUST);
					return net.minecraftforge.client.model.generators.ConfiguredModel.builder()
						.modelFile(prov.models().withExistingParent(ctx.getName() + "_" + crust, prov.modLoc("block/ore_overlay"))
							.texture("base", prov.mcLoc("block/coarse_dirt"))
							.texture("ore", prov.modLoc("block/niter_crust_" + crust)))
						.build();
				}))
				.tag(net.minecraft.tags.BlockTags.MINEABLE_WITH_SHOVEL)
				.item()
				.model((ctx, prov) -> prov.withExistingParent(ctx.getName(), prov.modLoc("block/niter_bed_0")))
				.build()
				.register();

	/** L1 salt ore: rock salt veins in stone (worldgen: data/chemicaladdon/worldgen, more under arid land and beaches). */
	public static final BlockEntry<com.yu1745.chemicaladdon.item.WhitewashedBlock> WHITEWASHED =
			REGISTRATE.block("whitewashed", com.yu1745.chemicaladdon.item.WhitewashedBlock::new)
				.initialProperties(() -> net.minecraft.world.level.block.Blocks.CALCITE)
				.lang("Whitewash")
				.blockstate((ctx, prov) -> prov.simpleBlock(ctx.get(), prov.models().cubeAll(ctx.getName(), prov.modLoc("block/whitewash"))))
				.loot((lt, b) -> lt.add(b, net.minecraft.world.level.storage.loot.LootTable.lootTable()))
				.tag(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE, net.minecraft.tags.BlockTags.MINEABLE_WITH_AXE)
				.register();

	/** L3: seamless smooth lime plaster for large flat walls. */
	public static final BlockEntry<net.minecraft.world.level.block.Block> LIME_PLASTER =
			REGISTRATE.block("lime_plaster", net.minecraft.world.level.block.Block::new)
				.initialProperties(() -> net.minecraft.world.level.block.Blocks.CALCITE)
				.lang("Lime Plaster")
				.blockstate((ctx, prov) -> prov.simpleBlock(ctx.get(), prov.models().cubeAll(ctx.getName(), prov.modLoc("block/lime_plaster"))))
				.tag(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE)
				.simpleItem()
				.register();

	/** L6 gypsum board: thin panel on whatever face it is placed against. */
	public static final BlockEntry<com.yu1745.chemicaladdon.item.GypsumBoardBlock> GYPSUM_BOARD =
			REGISTRATE.block("gypsum_board", com.yu1745.chemicaladdon.item.GypsumBoardBlock::new)
				.initialProperties(() -> net.minecraft.world.level.block.Blocks.CALCITE)
				.properties(p -> p.strength(0.6f).noOcclusion())
				.lang("Gypsum Board")
				.blockstate((ctx, prov) -> prov.directionalBlock(ctx.get(),
					prov.models().getExistingFile(prov.modLoc("block/gypsum_board"))))
				.tag(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE)
				.item().model((c, p) -> p.withExistingParent(c.getName(), p.modLoc("block/gypsum_board"))).build()
				.register();

	public static final BlockEntry<net.minecraft.world.level.block.Block> SALT_ORE =
			REGISTRATE.block("salt_ore", net.minecraft.world.level.block.Block::new)
				.initialProperties(() -> net.minecraft.world.level.block.Blocks.STONE)
				.properties(p -> p.strength(2.0f, 3.0f).requiresCorrectToolForDrops())
				.lang("Salt Ore")
				.addLayer(() -> net.minecraft.client.renderer.RenderType::cutoutMipped)
				.blockstate((ctx, prov) -> prov.simpleBlock(ctx.get(),
					prov.models().withExistingParent(ctx.getName(), prov.modLoc("block/ore_overlay"))
						.texture("base", prov.mcLoc("block/stone"))
						.texture("ore", prov.modLoc("block/salt_ore"))))
				.loot((lt, b) -> lt.add(b, lt.createSilkTouchDispatchTable(b, lt.applyExplosionDecay(b,
					net.minecraft.world.level.storage.loot.entries.LootItem.lootTableItem(AllItems.ROCK_SALT.get())
						.apply(net.minecraft.world.level.storage.loot.functions.SetItemCountFunction.setCount(
							net.minecraft.world.level.storage.loot.providers.number.UniformGenerator.between(1, 3)))
						.apply(net.minecraft.world.level.storage.loot.functions.ApplyBonusCount.addOreBonusCount(
							net.minecraft.world.item.enchantment.Enchantments.BLOCK_FORTUNE))))))
				.tag(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE, net.minecraft.tags.BlockTags.NEEDS_STONE_TOOL)
				.simpleItem()
				.register();

	/** L1 seawater intake: endless, rate-limited seawater source in ocean/beach water. */
	public static final BlockEntry<com.yu1745.chemicaladdon.source.SeawaterIntakeBlock> SEAWATER_INTAKE =
			REGISTRATE.block("seawater_intake", com.yu1745.chemicaladdon.source.SeawaterIntakeBlock::new)
				.properties(p -> p.mapColor(MapColor.METAL).strength(3.0f, 6.0f))
				.lang("Seawater Intake")
				.blockstate((ctx, prov) -> prov.simpleBlock(ctx.get(), instrumentModel(prov, ctx.getName())))
				.simpleItem()
				.register();

	/** L6 effluent outfall: voids clear, near-neutral liquor; refuses the rest with a reason. */
	public static final BlockEntry<com.yu1745.chemicaladdon.source.EffluentOutfallBlock> EFFLUENT_OUTFALL =
			REGISTRATE.block("effluent_outfall", com.yu1745.chemicaladdon.source.EffluentOutfallBlock::new)
				.properties(p -> p.mapColor(MapColor.METAL).strength(3.0f, 6.0f))
				.lang("Effluent Outfall")
				.blockstate((ctx, prov) -> prov.simpleBlock(ctx.get(), instrumentModel(prov, ctx.getName())))
				.simpleItem()
				.register();

	/** L5 hydrogen burner: reads as a SEETHING blaze burner while fed hydrogen. */
	public static final BlockEntry<com.yu1745.chemicaladdon.source.HydrogenBurnerBlock> HYDROGEN_BURNER =
			REGISTRATE.block("hydrogen_burner", com.yu1745.chemicaladdon.source.HydrogenBurnerBlock::new)
				.properties(p -> p.mapColor(MapColor.METAL).strength(3.0f, 6.0f)
					.lightLevel(s -> s.getValue(com.simibubi.create.content.processing.burner.BlazeBurnerBlock.HEAT_LEVEL)
						== com.simibubi.create.content.processing.burner.BlazeBurnerBlock.HeatLevel.NONE ? 0 : 13))
				.lang("Hydrogen Burner")
				.blockstate((ctx, prov) -> prov.getVariantBuilder(ctx.get()).forAllStates(st ->
					net.minecraftforge.client.model.generators.ConfiguredModel.builder().modelFile(
						st.getValue(com.simibubi.create.content.processing.burner.BlazeBurnerBlock.HEAT_LEVEL)
							== com.simibubi.create.content.processing.burner.BlazeBurnerBlock.HeatLevel.NONE
							? instrumentModel(prov, "hydrogen_burner")
							: instrumentModel(prov, "hydrogen_burner_lit")).build()))
				.simpleItem()
				.register();

	/** B2 gas distributor: directional shell inlet; FACING points into the vessel,
	 * and only the opposite external face exposes the one-way gas capability. */
	public static final BlockEntry<GasDistributorBlock> GAS_DISTRIBUTOR =
			REGISTRATE.block("gas_distributor", GasDistributorBlock::new)
				.properties(p -> p.mapColor(MapColor.METAL).strength(3.0f, 6.0f))
				.lang("Gas Distributor")
				.blockstate((ctx, prov) -> {
					ModelFile model = shellPartModel(prov, ctx.getName());
					prov.getVariantBuilder(ctx.get()).forAllStates(state -> {
						Direction facing = state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING);
						// The base model's front is SOUTH.  These rotations carry that
						// face to FACING, including the vertical bottom/top placements.
						int x = facing == Direction.UP ? 270 : facing == Direction.DOWN ? 90 : 0;
						int y = facing.getAxis().isVertical() ? 0 : (int) facing.toYRot();
						return net.minecraftforge.client.model.generators.ConfiguredModel.builder()
							.modelFile(model)
							.rotationX(x)
							.rotationY(y)
							.build();
					});
				})
				.simpleItem()
				.register();

	/** B1 stirring head (搅拌头): a roof shell block taking rotation from a vertical
	 *  shaft above (Create KineticBlock, Y axis, shaft towards UP) and mapping its
	 *  effective |RPM| onto the vessel's stirring coefficient. In the vessel_walls
	 *  tag, so it seals a roof like a brick; the hand-authored static model is the
	 *  fixed Create-scale roof base (shaft coupling on top, stub bore below) — the
	 *  dynamic shaft + vessel-sized impeller are BE-rendered partials
	 *  (StirringHeadRenderer). Datagen only links to the static model. */
	public static final BlockEntry<StirringHeadBlock> STIRRING_HEAD =
			REGISTRATE.block("stirring_head", StirringHeadBlock::new)
				.properties(p -> p.mapColor(MapColor.METAL).strength(3.0f, 6.0f))
				.lang("Stirring Head")
				.blockstate((ctx, prov) -> prov.simpleBlock(ctx.get(),
					prov.models().getExistingFile(prov.modLoc("block/" + ctx.getName()))))
				.simpleItem()
				.register();

	/** B3 catalyst tray (催化托盘): directional side-wall shell block; FACING points
	 * into the vessel, the opposite face is the sole item endpoint (world
	 * insert/extract, no GUI). */
	public static final BlockEntry<CatalystTrayBlock> CATALYST_TRAY =
			REGISTRATE.block("catalyst_tray", CatalystTrayBlock::new)
				.properties(p -> p.mapColor(MapColor.METAL).strength(3.0f, 6.0f))
				.lang("Catalyst Tray")
				.blockstate((ctx, prov) -> {
					ModelFile model = shellPartModel(prov, ctx.getName());
					prov.getVariantBuilder(ctx.get()).forAllStates(state -> {
						Direction facing = state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING);
						// base model front is SOUTH (B2 convention)
						int x = facing == Direction.UP ? 270 : facing == Direction.DOWN ? 90 : 0;
						int y = facing.getAxis().isVertical() ? 0 : (int) facing.toYRot();
							return net.minecraftforge.client.model.generators.ConfiguredModel.builder()
								.modelFile(model)
								.rotationX(x)
								.rotationY(y)
								.build();
						});
				})
				.simpleItem()
				.register();

	/** B · status port (状态口, wall form only): a fixed-function vessel_walls shell
	 *  brick publishing the master's process status — right-click reads it out, goggles
	 *  show status + progress, redstone encodes it for batch interlocks (see
	 *  StatusPortBlockEntity). No dial, no panel form, no renderer. */
	public static final BlockEntry<StatusPortBlock> STATUS_PORT =
			REGISTRATE.block("process_state_transmitter", StatusPortBlock::new)
				.properties(p -> p.mapColor(MapColor.METAL).strength(2.5f, 6.0f))
				.lang("Process State Transmitter")
				.blockstate((ctx, prov) -> prov.simpleBlock(ctx.get(),
					instrumentModel(prov, ctx.getName())))
				.simpleItem()
				.register();

	/** B4 directional batch-metered liquid inlet. FACING points into the vessel. */
	public static final BlockEntry<MeteringInletBlock> METERING_INLET =
			REGISTRATE.block("metering_inlet", MeteringInletBlock::new)
				.properties(p -> p.mapColor(MapColor.METAL).strength(3.0f, 6.0f))
				.lang("Metering Inlet")
				.blockstate((ctx, prov) -> {
					ModelFile model = shellPartModel(prov, ctx.getName());
					prov.getVariantBuilder(ctx.get()).forAllStates(state -> {
						Direction facing = state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING);
						int x = facing == Direction.UP ? 270 : facing == Direction.DOWN ? 90 : 0;
						int y = facing.getAxis().isVertical() ? 0 : (int) facing.toYRot();
						return net.minecraftforge.client.model.generators.ConfiguredModel.builder()
							.modelFile(model).rotationX(x).rotationY(y).build();
					});
				})
				.simpleItem()
				.register();

	public static final BlockEntry<PlcControllerBlock> PLC_CONTROLLER =
		REGISTRATE.block("plc_controller", PlcControllerBlock::new)
			.properties(p -> p.mapColor(MapColor.METAL).strength(3.0f, 6.0f))
			.lang("Chemical PLC")
			.blockstate((ctx, prov) -> controllerBlockstate(prov, ctx.get(), ctx.getName()))
			.simpleItem().register();

	public static final BlockEntry<PlcIoBlock> PLC_IO =
		REGISTRATE.block("plc_io", PlcIoBlock::new)
			.properties(p -> p.mapColor(MapColor.METAL).strength(2.5f, 6.0f))
			.lang("PLC I/O Module")
			.blockstate((ctx, prov) -> prov.simpleBlock(ctx.get(), instrumentModel(prov, ctx.getName())))
			.simpleItem().register();

	public static final BlockEntry<TestPaperDetectorBlock> TEST_PAPER_DETECTOR =
		REGISTRATE.block("test_paper_detector", TestPaperDetectorBlock::new)
			.properties(p -> p.mapColor(MapColor.METAL).strength(2.0f, 5.0f))
			.lang("Test Paper Detector")
			.blockstate((ctx, prov) -> prov.simpleBlock(ctx.get(), instrumentModel(prov, ctx.getName())))
			.simpleItem().register();

	public static final BlockEntry<OrpGaugeBlock> ORP_GAUGE =
		REGISTRATE.block("orp_gauge", OrpGaugeBlock::new)
			.properties(p -> p.mapColor(MapColor.METAL).strength(2.0f,6.0f))
			.lang("ORP / pe Gauge")
			.blockstate((ctx,prov)->prov.simpleBlock(ctx.get(),instrumentModel(prov,ctx.getName(),"pressure_gauge")))
			.item(GaugeBlockItem::new).model((ctx,prov)->prov.getBuilder(ctx.getName()).parent(new ModelFile.UncheckedModelFile("builtin/entity"))).build().register();

	public static final BlockEntry<ProcessSensorBlock> FLOW_METER = processSensor("flow_meter","Flow Meter");
	public static final BlockEntry<ProcessSensorBlock> SOLID_BED_GAUGE = processSensor("solid_bed_gauge","Solid Bed Gauge");
	private static BlockEntry<ProcessSensorBlock> processSensor(String id,String lang){return REGISTRATE.block(id,ProcessSensorBlock::new).properties(p->p.mapColor(MapColor.METAL).strength(2,5)).lang(lang).blockstate((ctx,prov)->prov.simpleBlock(ctx.get(),instrumentModel(prov,ctx.getName()))).simpleItem().register();}

	public static void register() {
	}

	/**
	 * FACING-aware blockstate variants for a thin wall plate (the S02/S03 gauge
	 * panels): north is the un-rotated model, horizontals y-rotate, up/down
	 * x-rotate — the geometry the hand-authored 2px plate model is drawn for.
	 * (Forge's {@code directionalBlock} would x-rotate horizontals too: it
	 * assumes a floor-standing model, a plate is not one.)
	 */
	private static void plateVariants(com.tterrag.registrate.providers.RegistrateBlockstateProvider prov,
		net.minecraft.world.level.block.Block block, String name) {
		ModelFile model = prov.models().getExistingFile(prov.modLoc("block/" + name));
		prov.getVariantBuilder(block).forAllStates(state -> {
			Direction facing = state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING);
			int x = facing == Direction.UP ? 270 : facing == Direction.DOWN ? 90 : 0;
			// north-anchored yaw (N=0/E=90/S=180/W=270): toYRot() is south-anchored,
			// so shift by 180 or the plate renders flipped into the wall
			int y = facing.getAxis().isVertical() ? 0 : Math.floorMod((int) facing.toYRot() + 180, 360);
			return net.minecraftforge.client.model.generators.ConfiguredModel.builder()
				.modelFile(model)
				.rotationX(x)
				.rotationY(y)
				.build();
		});
	}
}
