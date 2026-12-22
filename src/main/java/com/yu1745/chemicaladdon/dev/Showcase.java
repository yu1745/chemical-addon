package com.yu1745.chemicaladdon.dev;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlockEntity;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.fluid.Mixture;
import com.yu1745.chemicaladdon.reactor.CatalystTrayBlockEntity;
import com.yu1745.chemicaladdon.reactor.FilterPressStructure;
import com.yu1745.chemicaladdon.registry.AllBlocks;
import com.yu1745.chemicaladdon.registry.AllFluids;
import com.yu1745.chemicaladdon.registry.AllItems;
import com.yu1745.chemicaladdon.source.NiterBedBlock;
import com.yu1745.chemicaladdon.vessel.VesselBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

/**
 * Dev showcase: lays out every structure of the mod in a row for an in-game walkthrough.
 * Runs once when a world is opened that holds a {@code chemicaladdon_showcase.todo} file in
 * its save folder (the file's single line, if any, is the "x y z" origin); the file is then
 * renamed to {@code .done} so the build never repeats.
 */
public final class Showcase {

	private static final String TODO = "chemicaladdon_showcase.todo";

	private final ServerLevel level;
	private final BlockPos origin;
	private final List<VesselBlockEntity> vessels = new ArrayList<>();

	private Showcase(ServerLevel level, BlockPos origin) {
		this.level = level;
		this.origin = origin;
	}

	public static void onServerStarted(ServerStartedEvent event) {
		Path todo = event.getServer().getWorldPath(LevelResource.ROOT).resolve(TODO);
		if (!Files.exists(todo)) {
			return;
		}
		ServerLevel level = event.getServer().overworld();
		BlockPos origin = level.getSharedSpawnPos().offset(8, 0, 0);
		try {
			String line = Files.readString(todo).trim();
			if (!line.isEmpty()) {
				String[] p = line.split("\\s+");
				origin = new BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
			}
			List<String> report = build(level, origin);
			Files.write(todo.resolveSibling("chemicaladdon_showcase.done"), report);
			Files.delete(todo);
			event.getServer().saveEverything(true, true, true);
			ChemicalAddon.LOGGER.info("[showcase] built at {}: {}", origin, report);
		} catch (Exception ex) {
			ChemicalAddon.LOGGER.error("[showcase] failed", ex);
		}
	}

	/** Build everything along +X from {@code origin} (ground level); returns one line per station. */
	public static List<String> build(ServerLevel level, BlockPos origin) {
		Showcase s = new Showcase(level, origin);
		List<String> report = new ArrayList<>();
		// clear the strip first: vessel interiors must be air
		for (BlockPos p : BlockPos.betweenClosed(origin.offset(-1, 0, -3), origin.offset(96, 12, 8))) {
			if (!level.getBlockState(p).isAir()) {
				level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
			}
		}
		int x = 0;
		report.add(s.station(x, "Copper reactor", "vanilla copper → casing", () -> s.reactor(0, Blocks.COPPER_BLOCK.defaultBlockState(), true,
			water(8000, Map.of()))));
		x += 9;
		report.add(s.station(x, "Brick reactor", "open, acid, gauges", () -> s.reactor(9, Blocks.BRICKS.defaultBlockState(), false,
			water(6000, Map.of("H2SO4", 3.0)))));
		x += 9;
		report.add(s.station(x, "Steel reactor", "sealed + compressor", () -> s.reactor(18, AllBlocks.VESSEL_STEEL.get().defaultBlockState(), true,
			water(8000, Map.of("NaCl", 4.0)))));
		x += 9;
		report.add(s.station(x, "Kiln", "burner, V2O5 tray", () -> s.kiln(27)));
		x += 7;
		report.add(s.station(x, "Crystallizer", "brine", () -> s.crystallizer(34)));
		x += 7;
		report.add(s.station(x, "Settling basin", "7x7 seawater", () -> s.basin(41)));
		x += 10;
		report.add(s.station(x, "Segmented tower", "3 stages, jacket", () -> s.tower(51)));
		x += 9;
		report.add(s.station(x, "Filter press", "3x3 screw press", () -> s.filterPress(60)));
		x += 7;
		report.add(s.station(x, "Machines", "cell, exchanger, compressor", () -> s.machines(67)));
		x += 9;
		report.add(s.station(x, "Sources & products", "niter, salt, lime", () -> s.sources(76)));
		x += 9;
		report.add(s.station(x, "L5/L6", "burner, outfall, panes, gypsum board", () -> s.chlorAlkaliAndWaste(85)));
		for (VesselBlockEntity v : s.vessels) {
			var r = v.tryAssemble();
			report.add(v.getBlockState().getBlock().getName().getString() + " @" + v.getBlockPos().toShortString()
				+ (r.ok() ? " assembled" : " NOT assembled: " + r.issue() + " at " + r.issuePos()));
		}
		s.fillPending.forEach(Runnable::run);
		return report;
	}

	private final List<Runnable> fillPending = new ArrayList<>();

	private String station(int x, String title, String note, Runnable build) {
		build.run();
		BlockPos sign = origin.offset(x + 2, 0, -2);
		level.setBlock(sign, Blocks.OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, 8), 3);
		if (level.getBlockEntity(sign) instanceof SignBlockEntity be) {
			be.setText(new SignText().setMessage(0, Component.literal(title)).setMessage(1, Component.literal(note)), true);
		}
		return title + " @x+" + x;
	}

	private void set(int x, int y, int z, BlockState state) {
		level.setBlock(origin.offset(x, y, z), state, 3);
	}

	/** A gauge panel on the outside of the north wall (z = 0), dial facing north. */
	private void panel(int x, int y, net.minecraft.world.level.block.Block gauge) {
		set(x, y, -1, gauge.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.NORTH));
	}

	private <T> T be(int x, int y, int z, Class<T> type) {
		return type.cast(level.getBlockEntity(origin.offset(x, y, z)));
	}

	private static FluidStack water(int mb, Map<String, Double> mol) {
		return Mixture.fromDeclaredComposition(mb / 1000d, mol, mb, 25, List.of());
	}

	private void fillLater(VesselBlockEntity v, FluidStack... stacks) {
		fillPending.add(() -> {
			for (FluidStack f : stacks) {
				v.getTank().fill(f, FluidAction.EXECUTE);
			}
		});
	}

	/** 5x5x5 (sealed) or open 5x5x4 shell, controller in the north wall's bottom ring. */
	private void reactor(int x0, BlockState wall, boolean sealed, FluidStack contents) {
		int top = sealed ? 4 : 3;
		for (int x = 0; x <= 4; x++) for (int y = 0; y <= top; y++) for (int z = 0; z <= 4; z++) {
			boolean shell = y == 0 || (sealed && y == 4) || x == 0 || x == 4 || z == 0 || z == 4;
			if (shell && !(x == 2 && y == 1 && z == 0)) {
				set(x0 + x, y, z, wall);
			}
		}
		if (!sealed) {
			// panels on the open brick pot: thermometer, pH, Baumé beside the controller, a gas distributor in the floor
			panel(x0 + 1, 1, AllBlocks.THERMOMETER_PANEL.get());
			panel(x0 + 3, 1, AllBlocks.PH_GAUGE_PANEL.get());
			panel(x0 + 1, 2, AllBlocks.BAUME_GAUGE_PANEL.get());
			set(x0 + 2, 0, 2, AllBlocks.GAS_DISTRIBUTOR.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
		} else if (wall.is(AllBlocks.VESSEL_STEEL.get())) {
			set(x0, 2, 2, AllBlocks.COMPRESSOR.get().defaultBlockState());
			set(x0 + 2, 4, 2, AllBlocks.STIRRING_HEAD.get().defaultBlockState());
			panel(x0 + 3, 1, AllBlocks.PRESSURE_GAUGE_PANEL.get());
		}
		set(x0 + 2, 1, 0, AllBlocks.REACTOR_CONTROLLER.get().defaultBlockState());
		VesselBlockEntity v = be(x0 + 2, 1, 0, VesselBlockEntity.class);
		vessels.add(v);
		fillLater(v, contents);
	}

	/** 3x3x5 copper kiln on a seething creative burner, loaded vanadium tray, a sulfur charge. */
	private void kiln(int x0) {
		BlockState brick = AllBlocks.VESSEL_COPPER.get().defaultBlockState();
		set(x0 + 1, 0, 2, Blocks.STONE_BRICKS.defaultBlockState());
		for (int x = 0; x <= 2; x++) for (int z = 1; z <= 3; z++) {
			if (x != 1 || z != 2) {
				set(x0 + x, 0, z, Blocks.STONE_BRICKS.defaultBlockState());
			}
		}
		set(x0 + 1, 0, 2, com.simibubi.create.AllBlocks.BLAZE_BURNER.get().defaultBlockState()
			.setValue(BlazeBurnerBlock.HEAT_LEVEL, BlazeBurnerBlock.HeatLevel.SEETHING));
		if (level.getBlockEntity(origin.offset(x0 + 1, 0, 2)) instanceof BlazeBurnerBlockEntity b) {
			b.isCreative = true;
		}
		for (int x = 0; x <= 2; x++) for (int z = 1; z <= 3; z++) {
			set(x0 + x, 1, z, brick);
			set(x0 + x, 5, z, brick);
			for (int y = 2; y <= 4; y++) {
				if (x != 1 || z != 2) {
					set(x0 + x, y, z, brick);
				}
			}
		}
		set(x0 + 1, 2, 1, AllBlocks.FURNACE_CONTROLLER.get().defaultBlockState());
		set(x0 + 1, 3, 1, AllBlocks.CATALYST_TRAY.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.SOUTH));
		VesselBlockEntity kiln = be(x0 + 1, 2, 1, VesselBlockEntity.class);
		vessels.add(kiln);
		fillPending.add(() -> {
			be(x0 + 1, 3, 1, CatalystTrayBlockEntity.class).getCatalysts()
				.insertItem(0, new ItemStack(AllItems.VANADIUM_PENTOXIDE.get()), false);
			kiln.getItems().setStackInSlot(0, new ItemStack(AllItems.SULFUR.get(), 8));
		});
	}

	/** Open 3x3x4 crystallizer (controller on ring 1), filled with brine. */
	private void crystallizer(int x0) {
		BlockState brick = AllBlocks.VESSEL_COPPER.get().defaultBlockState();
		for (int x = 0; x <= 2; x++) for (int z = 1; z <= 3; z++) {
			set(x0 + x, 0, z, brick);
			for (int y = 1; y <= 3; y++) {
				if (x != 1 || z != 2) {
					set(x0 + x, y, z, x == 1 && z == 1 && y == 2 ? AllBlocks.CRYSTALLIZER_CONTROLLER.get().defaultBlockState() : brick);
				}
			}
		}
		VesselBlockEntity v = be(x0 + 1, 2, 1, VesselBlockEntity.class);
		vessels.add(v);
		fillLater(v, water(3000, Map.of("NaCl", 15.0)));
	}

	/** 7x7 one-ring copper settling basin with seawater, Baumé and turbidity panels on the north wall. */
	private void basin(int x0) {
		BlockState brick = AllBlocks.VESSEL_COPPER.get().defaultBlockState();
		for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) {
			set(x0 + x, 0, z, brick);
			if (x == 0 || x == 6 || z == 0 || z == 6) {
				set(x0 + x, 1, z, brick);
			}
		}
		set(x0 + 3, 1, 0, AllBlocks.SETTLING_BASIN.get().defaultBlockState());
		panel(x0 + 4, 1, AllBlocks.BAUME_GAUGE_PANEL.get());
		panel(x0 + 2, 1, AllBlocks.TURBIDITY_GAUGE_PANEL.get());
		VesselBlockEntity v = be(x0 + 3, 1, 0, VesselBlockEntity.class);
		vessels.add(v);
		fillLater(v, com.yu1745.chemicaladdon.source.SeawaterIntakeBlockEntity.seawater(20000));
	}

	/** 5x5 steel tower, 9 rings: trays on rings 3 and 6, jacket on the bottom stage, ammoniated brine on top. */
	private void tower(int x0) {
		BlockState steel = AllBlocks.VESSEL_STEEL.get().defaultBlockState();
		int top = 10;
		for (int x = 0; x <= 4; x++) for (int y = 0; y <= top; y++) for (int z = 0; z <= 4; z++) {
			boolean wall = x == 0 || x == 4 || z == 0 || z == 4;
			int ring = y - 1;
			if (y == 0 || y == top) {
				set(x0 + x, y, z, steel);
			} else if (wall) {
				boolean glass = x == 2 && z == 4;
				set(x0 + x, y, z, glass ? AllBlocks.CHEMICAL_GLASS.get().defaultBlockState()
					: ring <= 2 ? AllBlocks.TOWER_JACKET.get().defaultBlockState() : steel);
			} else if (ring == 3 || ring == 6) {
				set(x0 + x, y, z, AllBlocks.TOWER_TRAY.get().defaultBlockState());
			}
		}
		set(x0 + 2, 0, 2, AllBlocks.GAS_DISTRIBUTOR.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
		set(x0 + 2, 1, 0, AllBlocks.TOWER_CONTROLLER.get().defaultBlockState());
		VesselBlockEntity v = be(x0 + 2, 1, 0, VesselBlockEntity.class);
		vessels.add(v);
		fillPending.add(() -> {
			if (v instanceof com.yu1745.chemicaladdon.reactor.TowerControllerBlockEntity tower && v.isAssembled()) {
				tower.topTank().fill(water(4000, Map.of("NaCl", 20.0, "NH3", 20.0)), FluidAction.EXECUTE);
				tower.getTank().fill(new FluidStack(AllFluids.CARBON_DIOXIDE.get().getSource(), 4000), FluidAction.EXECUTE);
			}
		});
	}

	private void filterPress(int x0) {
		BlockPos drive = origin.offset(x0 + 2, 4, 3);
		Direction facing = Direction.SOUTH;
		int r = 2;
		int hgt = FilterPressStructure.height(3);
		for (int d = 0; d < hgt; d++) for (int v = -r; v <= r; v++) for (int u = -r; u <= r; u++) {
			Block block = Math.abs(u) == r || Math.abs(v) == r ? AllBlocks.FILTER_PRESS_FRAME.get()
				: d > 0 && d < hgt - 1 ? AllBlocks.FILTER_PRESS_SCREEN.get()
				: u == 0 && v == 0 ? (d == 0 ? AllBlocks.FILTER_PRESS.get() : AllBlocks.FILTER_PRESS_MANIFOLD.get()) : Blocks.AIR;
			BlockState state = block.defaultBlockState();
			if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
				state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, block == AllBlocks.FILTER_PRESS.get() ? facing
					: Direction.from2DDataValue(Math.floorMod(u + v + d, 4)));
			}
			level.setBlock(FilterPressStructure.at(drive, facing, u, v, d), state, 3);
		}
	}

	private void machines(int x0) {
		set(x0, 0, 2, AllBlocks.ELECTROLYZER.get().defaultBlockState());
		set(x0 + 2, 0, 2, AllBlocks.HEAT_EXCHANGER.get().defaultBlockState());
		set(x0 + 4, 0, 2, AllBlocks.COMPRESSOR.get().defaultBlockState());
		set(x0 + 6, 0, 2, AllBlocks.SEAWATER_INTAKE.get().defaultBlockState());
	}

	/** Lit hydrogen burner under a basin, 8-plate electrolyzer, outfall, glass panes, a gypsum-boarded wall. */
	private void chlorAlkaliAndWaste(int x0) {
		set(x0, 0, 1, AllBlocks.HYDROGEN_BURNER.get().defaultBlockState());
		set(x0, 1, 1, com.simibubi.create.AllBlocks.BASIN.getDefaultState());
		set(x0 + 2, 0, 1, AllBlocks.ELECTROLYZER.get().defaultBlockState());
		set(x0 + 4, 0, 1, AllBlocks.EFFLUENT_OUTFALL.get().defaultBlockState());
		fillPending.add(() -> {
			if (level.getBlockEntity(origin.offset(x0, 0, 1)) instanceof com.yu1745.chemicaladdon.source.HydrogenBurnerBlockEntity b) {
				b.getTank().fill(new net.minecraftforge.fluids.FluidStack(AllFluids.HYDROGEN.get().getSource(), 1000),
					net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
			}
			if (level.getBlockEntity(origin.offset(x0 + 2, 0, 1)) instanceof com.yu1745.chemicaladdon.reactor.ElectrolyzerBlockEntity cell) {
				while (cell.addPlate()) { }
			}
		});
		for (int y = 0; y <= 2; y++) {
			for (int c = 0; c < 4; c++) {
				set(x0 + c, y, 3, AllBlocks.CHEMICAL_GLASS_PANE.get().defaultBlockState()
					.setValue(net.minecraft.world.level.block.IronBarsBlock.EAST, c < 3)
					.setValue(net.minecraft.world.level.block.IronBarsBlock.WEST, c > 0));
				set(x0 + c, y, 6, Blocks.STONE_BRICKS.defaultBlockState());
				set(x0 + c, y, 5, AllBlocks.GYPSUM_BOARD.get().defaultBlockState()
					.setValue(com.yu1745.chemicaladdon.item.GypsumBoardBlock.FACING, net.minecraft.core.Direction.NORTH));
			}
		}
	}

	/** Niter bed at every crust stage, salt ore, whitewash and lime plaster samples. */
	private void sources(int x0) {
		for (int c = 0; c <= 4; c++) {
			set(x0 + c, 0, 1, AllBlocks.NITER_BED.get().defaultBlockState().setValue(NiterBedBlock.CRUST, c));
		}
		set(x0, 0, 3, AllBlocks.SALT_ORE.get().defaultBlockState());
		set(x0 + 1, 0, 3, AllBlocks.TOWER_TRAY.get().defaultBlockState());
		Consumer<BlockPos> wash = p -> com.yu1745.chemicaladdon.item.WhitewashedBlock.coat(level, p);
		for (int y = 0; y <= 2; y++) {
			for (int c = 0; c < 3; c++) {
				set(x0 + c, y, 5, (c == 0 ? Blocks.STONE_BRICKS : c == 1 ? Blocks.OAK_PLANKS : Blocks.COBBLESTONE).defaultBlockState());
				wash.accept(origin.offset(x0 + c, y, 5));
				set(x0 + 3 + c, y, 5, AllBlocks.LIME_PLASTER.get().defaultBlockState());
			}
		}
	}
}
