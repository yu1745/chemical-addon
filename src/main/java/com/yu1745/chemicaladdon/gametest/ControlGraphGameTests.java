package com.yu1745.chemicaladdon.gametest;

import static com.yu1745.chemicaladdon.gametest.GameTestFixtures.declared;
import static com.yu1745.chemicaladdon.gametest.GameTestFixtures.declaredSolid;
import static com.yu1745.chemicaladdon.gametest.GameTestFixtures.waitFor;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.composition.parity.KernelSolutionState.SolidLocation;
import com.yu1745.chemicaladdon.control.GraphController;
import com.yu1745.chemicaladdon.control.graph.Card;
import com.yu1745.chemicaladdon.control.graph.CardType;
import com.yu1745.chemicaladdon.control.graph.Graph;
import com.yu1745.chemicaladdon.control.graph.GraphOp;
import com.yu1745.chemicaladdon.control.graph.Template;
import com.yu1745.chemicaladdon.control.graph.Wire;
import com.yu1745.chemicaladdon.reactor.MeteringInletBlockEntity;
import com.yu1745.chemicaladdon.reactor.ReactorControllerBlockEntity;
import com.yu1745.chemicaladdon.reactor.StirringHeadBlockEntity;
import com.yu1745.chemicaladdon.registry.AllBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** The wiring graph on real vessels, gauges, ports, pumps and redstone (docs/controller-graph.md, cases a to e). */
@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class ControlGraphGameTests {

	/** Vessel corner; its walls are x 2..6, z 2..6, y 1..5, the controller at (4, 2, 2) faces north. */
	private static final int X = 2, Z = 2;
	private static final BlockPos EAST_PORT = new BlockPos(X + 4, 2, Z + 2);

	private static ReactorControllerBlockEntity vessel(GameTestHelper helper) {
		return GameTestFixtures.buildReactor5x5x5(helper, X, Z, false);
	}

	private static void part(GameTestHelper helper, ReactorControllerBlockEntity vessel, BlockPos at, BlockState state) {
		helper.assertTrue(vessel.replaceShellBlock(helper.absolutePos(at), state), "part must fit the shell");
	}

	/** Gauges hang on the south wall, in columns from the west. */
	private static void gauge(GameTestHelper helper, int column, BlockState state) {
		helper.setBlock(new BlockPos(X + column, 3, Z + 5), state.setValue(BlockStateProperties.FACING, Direction.SOUTH));
	}

	private static Graph template(GameTestHelper helper, ReactorControllerBlockEntity vessel, Template template) {
		GraphController control = vessel.control();
		Template.Result r = template.build(control.snapshot());
		helper.assertTrue(r.missing().isEmpty(), "missing " + r.missing());
		helper.assertTrue(control.applyDirectly(r.ops()) == null, "template must be accepted");
		return control.snapshot();
	}

	private static Card only(GameTestHelper helper, Graph graph, CardType type) {
		List<Card> found = graph.cards().stream().filter(c -> c.type() == type).toList();
		helper.assertTrue(found.size() == 1, "expected one " + type + ", found " + found.size());
		return found.get(0);
	}

	private static boolean blocked(GameTestHelper helper, ReactorControllerBlockEntity v, CardType type, BlockPos at) {
		return v.isBlocked(type, helper.absolutePos(at));
	}

	private static IFluidHandler fluid(GameTestHelper helper, BlockPos at, Direction side) {
		return helper.getBlockEntity(at).getCapability(ForgeCapabilities.FLUID_HANDLER, side)
			.orElseThrow(() -> new IllegalStateException("no fluid endpoint at " + at));
	}

	/** Pump beside the east wall at {@code at}. */
	private static void pump(GameTestHelper helper, BlockPos at, Direction flow) {
		helper.setBlock(at, com.simibubi.create.AllBlocks.MECHANICAL_PUMP.getDefaultState().setValue(BlockStateProperties.FACING, flow));
		helper.setBlock(at.above(), com.simibubi.create.AllBlocks.COGWHEEL.getDefaultState()
			.setValue(BlockStateProperties.AXIS, Direction.Axis.X));
		helper.setBlock(at.above().east(), com.simibubi.create.AllBlocks.CREATIVE_MOTOR.getDefaultState()
			.setValue(BlockStateProperties.FACING, Direction.WEST));
	}

	private static int inTank(GameTestHelper helper, BlockPos at) {
		return fluid(helper, at, Direction.UP).getFluidInTank(0).getAmount();
	}

	/** Case a, with a pump pulling at the port all the time. */
	@GameTest(template = "empty_15", timeoutTicks = 20 * 30)
	public static void controlOpensOutletWhenHotAndShutsBelowTheLowerValue(GameTestHelper helper) {
		ReactorControllerBlockEntity v = vessel(helper);
		part(helper, v, EAST_PORT, AllBlocks.DECANT_PORT.getDefaultState());
		gauge(helper, 2, AllBlocks.THERMOMETER_PANEL.getDefaultState());
		v.getTank().fill(new FluidStack(Fluids.WATER, 20000), FluidAction.EXECUTE);
		v.setPinnedTemperature(20);
		pump(helper, EAST_PORT.east(), Direction.EAST);
		// into a pool: a Create tank would refuse the second batch of a solution
		var pool = GameTestFixtures.buildBasin(helper, new BlockPos(X + 5, 0, Z - 1), 5, 1);
		int[] seen = new int[1];
		waitFor(helper.startSequence().thenIdle(5).thenExecute(() -> template(helper, v, Template.THERMOSTAT)).thenIdle(40)
			.thenExecute(() -> {
				helper.assertTrue(blocked(helper, v, CardType.DECANT_PORT, EAST_PORT), "cold: shut");
				seen[0] = v.getTank().getTotalAmount();
				v.setPinnedTemperature(85);
			}), () -> v.getTank().getTotalAmount() < seen[0] - 100 && pool.getTank().getTotalAmount() > 60) // reactors give a pump only some 25 mB/s
			.thenExecute(() -> v.setPinnedTemperature(77)).thenIdle(20)
			.thenExecute(() -> helper.assertFalse(blocked(helper, v, CardType.DECANT_PORT, EAST_PORT), "between the values it stays open"))
			.thenExecute(() -> v.setPinnedTemperature(70)).thenIdle(10)
			.thenExecute(() -> {
				helper.assertTrue(blocked(helper, v, CardType.DECANT_PORT, EAST_PORT), "below 75: shut");
				seen[0] = v.getTank().getTotalAmount();
			}).thenIdle(40)
			.thenExecute(() -> helper.assertTrue(v.getTank().getTotalAmount() == seen[0], "nothing leaves a shut port"))
			.thenExecute(() -> v.setPinnedTemperature(77)).thenIdle(20)
			.thenExecute(() -> helper.assertTrue(blocked(helper, v, CardType.DECANT_PORT, EAST_PORT), "between the values it stays shut"))
			.thenSucceed();
	}

	/** Case b: strong and clear opens, low level shuts. */
	@GameTest(template = "empty_15", timeoutTicks = 20 * 30)
	public static void controlDecantsStrongClearLiquorOnly(GameTestHelper helper) {
		ReactorControllerBlockEntity v = vessel(helper);
		part(helper, v, EAST_PORT, AllBlocks.DECANT_PORT.getDefaultState());
		gauge(helper, 1, AllBlocks.BAUME_GAUGE_PANEL.getDefaultState());
		gauge(helper, 2, AllBlocks.TURBIDITY_GAUGE_PANEL.getDefaultState());
		gauge(helper, 3, AllBlocks.LIQUID_LEVEL_GAUGE_PANEL.getDefaultState());
		Map<String, Double> strong = Map.of("NaCl", 6.0);
		helper.startSequence().thenIdle(5).thenExecute(() -> {
			template(helper, v, Template.DECANT);
			v.getTank().fill(declared(1.0, Map.of("NaCl", 2.0), 6000), FluidAction.EXECUTE);
		}).thenIdle(30).thenExecute(() -> {
			helper.assertTrue(blocked(helper, v, CardType.DECANT_PORT, EAST_PORT), "weak brine stays");
			v.getTank().clear();
			v.getTank().fill(declaredSolid(1.0, strong, 6000, "chemicaladdon:limestone", 3.0, SolidLocation.SUSPENDED), FluidAction.EXECUTE);
		}).thenIdle(12).thenExecute(() -> {
			helper.assertTrue(v.getTurbidity() > 0, "the test liquor must be cloudy");
			helper.assertTrue(blocked(helper, v, CardType.DECANT_PORT, EAST_PORT), "cloudy liquor stays");
			v.getTank().clear();
			v.getTank().fill(declared(1.0, strong, 6000), FluidAction.EXECUTE);
		}).thenIdle(30).thenExecute(() -> {
			helper.assertFalse(blocked(helper, v, CardType.DECANT_PORT, EAST_PORT), "strong and clear: open");
			helper.assertTrue(!fluid(helper, EAST_PORT, Direction.EAST).drain(3600, FluidAction.EXECUTE).isEmpty(), "liquor flows");
		}).thenIdle(12).thenExecute(() -> {
			helper.assertTrue(blocked(helper, v, CardType.DECANT_PORT, EAST_PORT), "at 10 % it shuts although still strong and clear");
			helper.assertTrue(fluid(helper, EAST_PORT, Direction.EAST).drain(100, FluidAction.EXECUTE).isEmpty(), "a shut port gives nothing");
		}).thenSucceed();
	}

	/** Case c: neutralise, stir, drain; one step at a time. The stirring step is cut to 3 s. */
	@GameTest(template = "empty_15", timeoutTicks = 20 * 40)
	public static void controlRunsABatch(GameTestHelper helper) {
		ReactorControllerBlockEntity v = vessel(helper);
		BlockPos inletAt = new BlockPos(X + 1, 3, Z);
		BlockPos headAt = new BlockPos(X + 2, 5, Z + 2);
		part(helper, v, EAST_PORT, AllBlocks.DECANT_PORT.getDefaultState());
		part(helper, v, inletAt, AllBlocks.METERING_INLET.getDefaultState().setValue(BlockStateProperties.FACING, Direction.SOUTH));
		part(helper, v, headAt, AllBlocks.STIRRING_HEAD.getDefaultState());
		gauge(helper, 1, AllBlocks.PH_GAUGE_PANEL.getDefaultState());
		gauge(helper, 2, AllBlocks.LIQUID_LEVEL_GAUGE_PANEL.getDefaultState());
		StirringHeadBlockEntity head = (StirringHeadBlockEntity) helper.getBlockEntity(headAt);
		MeteringInletBlockEntity inlet = (MeteringInletBlockEntity) helper.getBlockEntity(inletAt);
		head.setPinnedSpeed(128);
		v.getTank().fill(declared(1.0, Map.of("HCl", 0.05), 4000), FluidAction.EXECUTE);
		int[] sequence = new int[1];
		Runnable dose = () -> fluid(helper, inletAt, Direction.NORTH).fill(declared(1.0, Map.of("NaOH", 1.0), 25), FluidAction.EXECUTE);
		helper.onEachTick(() -> {
			if (sequence[0] == 0) return;
			int step = v.control().runtime().stepOf(sequence[0]);
			if (step == 1 && helper.getTick() % 4 == 0) dose.run();
			if (step == 3) fluid(helper, EAST_PORT, Direction.EAST).drain(500, FluidAction.EXECUTE);
		});
		int[] admitted = new int[1];
		var s = helper.startSequence().thenIdle(12).thenExecute(() -> {
			Graph g = template(helper, v, Template.BATCH);
			Card seq = only(helper, g, CardType.SEQUENCE);
			helper.assertTrue(v.control().applyDirectly(List.of(new GraphOp.PutCard(seq.with(CardType.SEQ_SECONDS + 1, 3)))) == null, "set time");
			sequence[0] = seq.id();
		}).thenIdle(12).thenExecute(() -> {
			dose.run();
			helper.assertTrue(inlet.getAdmittedMb() == 0 && head.effectiveAgitation() == 0
				&& blocked(helper, v, CardType.DECANT_PORT, EAST_PORT), "idle: everything shut");
			v.control().runtime().trigger(sequence[0]);
		});
		waitFor(s, () -> v.control().runtime().stepOf(sequence[0]) == 2 && head.effectiveAgitation() > 0).thenExecute(() -> {
			helper.assertTrue(v.getPh() >= 7, "dosed to pH " + v.getPh());
			admitted[0] = inlet.getAdmittedMb();
			helper.assertTrue(admitted[0] > 0, "reagent went in");
			dose.run();
			helper.assertTrue(inlet.getAdmittedMb() == admitted[0], "the inlet is shut while stirring");
			helper.assertTrue(blocked(helper, v, CardType.DECANT_PORT, EAST_PORT), "not draining yet");
		}).thenWaitUntil(() -> helper.assertTrue(v.control().runtime().stepOf(sequence[0]) == 0, "waiting for the batch to end")).thenIdle(8)
			.thenExecute(() -> {
				helper.assertTrue(v.getTank().getTotalAmount() < 600, "drained: " + v.getTank().getTotalAmount());
				helper.assertTrue(blocked(helper, v, CardType.DECANT_PORT, EAST_PORT) && head.effectiveAgitation() == 0, "idle again");
			}).thenSucceed();
	}

	/** Case d on an ordinary casing with a pump feeding it: no water is lost when it shuts, and it opens again. */
	@GameTest(template = "empty_15", timeoutTicks = 20 * 40)
	public static void controlStopsTheFeedWhenFull(GameTestHelper helper) {
		ReactorControllerBlockEntity v = vessel(helper);
		gauge(helper, 2, AllBlocks.LIQUID_LEVEL_GAUGE_PANEL.getDefaultState());
		pump(helper, EAST_PORT.east(), Direction.WEST);
		helper.setBlock(EAST_PORT.east(2), com.simibubi.create.AllBlocks.FLUID_TANK.getDefaultState());
		BlockPos source = EAST_PORT.east(2);
		int[] level = new int[1];
		var s = helper.startSequence().thenIdle(5).thenExecute(() -> {
			Graph g = template(helper, v, Template.OVERFLOW);
			only(helper, g, CardType.PORT);
			Card limit = only(helper, g, CardType.COMPARE);
			helper.assertTrue(v.control().applyDirectly(List.of(new GraphOp.PutCard(limit.with(1, 5).with(2, 9)))) == null, "limits");
			fluid(helper, source, Direction.UP).fill(new FluidStack(Fluids.WATER, 8000), FluidAction.EXECUTE);
		});
		waitFor(s, () -> blocked(helper, v, CardType.PORT, EAST_PORT) && v.getTank().getTotalAmount() > 2000).thenIdle(5)
			.thenExecute(() -> level[0] = v.getTank().getTotalAmount()).thenIdle(45)
			.thenExecute(() -> {
				helper.assertTrue(v.getTank().getTotalAmount() == level[0], "the pump cannot push into a shut port");
				helper.assertTrue(level[0] + inTank(helper, source) == 8000, "no water lost: " + level[0] + " + " + inTank(helper, source));
				v.getTank().drain(level[0] - 500, FluidAction.EXECUTE);
			})
			.thenWaitUntil(() -> helper.assertTrue(v.getTank().getTotalAmount() > 1000, "waiting for the feed to resume"))
			.thenSucceed();
	}

	/** Case e: a lever on the controller's wall drives a lamp at its front, inverted. */
	@GameTest(template = "empty_15", timeoutTicks = 20 * 10)
	public static void controlReadsAndGivesRedstone(GameTestHelper helper) {
		ReactorControllerBlockEntity v = vessel(helper);
		BlockPos front = new BlockPos(X + 2, 2, Z - 1);
		BlockPos lever = front.west().above(); // not touching the lamp
		gauge(helper, 2, AllBlocks.THERMOMETER_PANEL.getDefaultState());
		helper.setBlock(front, Blocks.REDSTONE_LAMP);
		helper.setBlock(lever, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE,
			net.minecraft.world.level.block.state.properties.AttachFace.WALL).setValue(LeverBlock.FACING, Direction.NORTH));
		Card in = Card.create(1, CardType.REDSTONE_IN, 0, 0);
		Card not = Card.create(2, CardType.NOT, 0, 0);
		Card out = Card.create(3, CardType.REDSTONE_OUT, 0, 0);
		helper.assertTrue(v.control().applyDirectly(List.of(new GraphOp.PutCard(in), new GraphOp.PutCard(not), new GraphOp.PutCard(out),
			new GraphOp.Connect(new Wire(1, 0, 2, 0)), new GraphOp.Connect(new Wire(2, 0, 3, 0)))) == null, "graph accepted");
		helper.startSequence().thenIdle(12)
			.thenExecute(() -> helper.assertTrue(lit(helper, front), "lever off: lamp on"))
			.thenExecute(() -> helper.pullLever(lever)).thenIdle(16)
			.thenExecute(() -> {
				helper.assertTrue(v.control().runtime().output(1, 1) == 15, "strength " + v.control().runtime().output(1, 1));
				helper.assertFalse(lit(helper, front), "lever on: lamp off");
			})
			.thenExecute(() -> helper.pullLever(lever)).thenIdle(16)
			.thenExecute(() -> helper.assertTrue(lit(helper, front), "and back"))
			.thenSucceed();
	}

	private static boolean lit(GameTestHelper helper, BlockPos at) {
		return helper.getBlockState(at).getValue(RedstoneLampBlock.LIT);
	}

	/** A gauge taken off keeps its wires and shuts the port; put back, control resumes. Nothing wired: nothing changes. */
	@GameTest(template = "empty_15", timeoutTicks = 20 * 15)
	public static void controlSurvivesMissingPartsReloadAndABrokenVessel(GameTestHelper helper) {
		ReactorControllerBlockEntity v = vessel(helper);
		part(helper, v, EAST_PORT, AllBlocks.DECANT_PORT.getDefaultState());
		gauge(helper, 2, AllBlocks.THERMOMETER_PANEL.getDefaultState());
		BlockPos gaugeAt = new BlockPos(X + 2, 3, Z + 5);
		v.getTank().fill(new FluidStack(Fluids.WATER, 5000), FluidAction.EXECUTE);
		v.setPinnedTemperature(90);
		helper.startSequence().thenIdle(8).thenExecute(() -> {
			v.control().snapshot();
			helper.assertTrue(fluid(helper, EAST_PORT, Direction.EAST).drain(100, FluidAction.EXECUTE).getAmount() == 100,
				"cards alone change nothing");
			template(helper, v, Template.THERMOSTAT);
		}).thenIdle(30).thenExecute(() -> {
			helper.assertFalse(blocked(helper, v, CardType.DECANT_PORT, EAST_PORT), "hot: open");
			helper.setBlock(gaugeAt, Blocks.AIR);
		}).thenIdle(8).thenExecute(() -> {
			helper.assertTrue(blocked(helper, v, CardType.DECANT_PORT, EAST_PORT), "no gauge: shut");
			helper.assertTrue(v.control().snapshot().wires().size() == 2, "the wires are kept");
			gauge(helper, 2, AllBlocks.THERMOMETER_PANEL.getDefaultState());
		}).thenIdle(30).thenExecute(() -> {
			helper.assertFalse(blocked(helper, v, CardType.DECANT_PORT, EAST_PORT), "gauge back: open again");
			CompoundTag saved = v.saveWithoutMetadata();
			v.load(saved);
			helper.assertTrue(v.control().snapshot().wires().size() == 2, "the graph is saved");
			helper.assertFalse(blocked(helper, v, CardType.DECANT_PORT, EAST_PORT), "and so is the state of the ports");
			v.control().setRunning(false);
		}).thenIdle(8).thenExecute(() -> {
			helper.assertTrue(blocked(helper, v, CardType.DECANT_PORT, EAST_PORT), "stopped: shut");
			v.control().setRunning(true);
		}).thenIdle(30).thenExecute(() -> {
			helper.assertFalse(blocked(helper, v, CardType.DECANT_PORT, EAST_PORT), "running again");
			helper.setBlock(new BlockPos(X, 1, Z + 1), Blocks.AIR); // a floor block: nothing legal remains
			helper.assertFalse(v.isAssembled(), "the vessel must be broken");
			helper.assertTrue(blocked(helper, v, CardType.DECANT_PORT, EAST_PORT), "broken: shut at once");
		}).thenSucceed();
	}

	/** The server checks who edits, from where, and what; edits of two players add up. */
	@GameTest(template = "empty_15", timeoutTicks = 20 * 10)
	public static void controlEditsAreCheckedOnTheServer(GameTestHelper helper) {
		ReactorControllerBlockEntity v = vessel(helper);
		GraphController control = v.control();
		FakePlayer near = player(helper, "near", 3);
		FakePlayer second = player(helper, "second", 3);
		FakePlayer far = player(helper, "far", 30);
		List<GraphOp> addAnd = List.of(new GraphOp.PutCard(Card.create(10, CardType.AND, 0, 0)));
		control.edit(near, 1, addAnd);
		helper.assertTrue(control.snapshot().card(10) == null, "edits need an open editor");
		control.open(far);
		control.edit(far, 1, addAnd);
		helper.assertTrue(control.snapshot().card(10) == null, "too far away");
		control.open(near);
		control.open(second);
		control.edit(near, 1, addAnd);
		control.edit(second, 1, List.of(new GraphOp.PutCard(Card.create(11, CardType.OR, 0, 0)), new GraphOp.Connect(new Wire(10, 0, 11, 0))));
		helper.assertTrue(control.snapshot().wires().size() == 1, "both edits hold");
		control.edit(second, 2, List.of(new GraphOp.RemoveCard(10), new GraphOp.Connect(new Wire(11, 0, 11, 0))));
		helper.assertTrue(control.snapshot().card(10) != null, "a group with one bad edit changes nothing");
		near.setPos(near.position().add(40, 0, 0));
		control.edit(near, 2, List.of(new GraphOp.RemoveCard(10)));
		helper.assertTrue(control.snapshot().card(10) != null, "walked away");
		control.close(second);
		control.edit(second, 3, List.of(new GraphOp.RemoveCard(10)));
		helper.assertTrue(control.snapshot().card(10) != null, "editor closed");
		helper.succeed();
	}

	private static FakePlayer player(GameTestHelper helper, String name, double distance) {
		FakePlayer p = new FakePlayer(helper.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name));
		var at = helper.absolutePos(new BlockPos(X + 2, 2, Z)).getCenter();
		p.setPos(at.x, at.y, at.z - distance);
		return p;
	}

	/** A graph copied to a vessel facing another way finds the parts in the matching places. */
	@GameTest(template = "empty_15", timeoutTicks = 20 * 10)
	public static void controlGraphPastesOntoATurnedVessel(GameTestHelper helper) {
		ReactorControllerBlockEntity a = GameTestFixtures.buildReactor5x5x5(helper, 0, 0, false);
		part(helper, a, new BlockPos(4, 2, 2), AllBlocks.DECANT_PORT.getDefaultState()); // left wall seen from the front
		part(helper, a, new BlockPos(0, 2, 2), AllBlocks.DECANT_PORT.getDefaultState());
		helper.setBlock(new BlockPos(2, 3, 5), AllBlocks.THERMOMETER_PANEL.getDefaultState().setValue(BlockStateProperties.FACING, Direction.SOUTH));
		// second vessel: controller in the east wall, looking west
		for (int x = 8; x <= 12; x++) for (int y = 1; y <= 5; y++) for (int z = 8; z <= 12; z++) {
			if (y == 1 || y == 5 || x == 8 || x == 12 || z == 8 || z == 12) {
				helper.setBlock(new BlockPos(x, y, z), x == 12 && y == 2 && z == 10 ? AllBlocks.REACTOR_CONTROLLER.getDefaultState()
					: AllBlocks.VESSEL_COPPER.getDefaultState());
			}
		}
		ReactorControllerBlockEntity b = (ReactorControllerBlockEntity) helper.getBlockEntity(new BlockPos(12, 2, 10));
		helper.assertTrue(b.tryAssemble().ok(), "turned vessel assembles");
		part(helper, b, new BlockPos(10, 2, 12), AllBlocks.DECANT_PORT.getDefaultState());
		part(helper, b, new BlockPos(10, 2, 8), AllBlocks.DECANT_PORT.getDefaultState());
		helper.startSequence().thenIdle(4).thenExecute(() -> {
			Graph g = a.control().snapshot();
			Card t = only(helper, g, CardType.THERMOMETER);
			Card port = g.device(CardType.DECANT_PORT, new Card.Cell(2, 0, 2));
			helper.assertTrue(port != null, "east port has a card");
			helper.assertTrue(a.control().applyDirectly(List.of(new GraphOp.PutCard(Card.create(7, CardType.COMPARE, 0, 0)),
				new GraphOp.Connect(new Wire(t.id(), 0, 7, 0)), new GraphOp.Connect(new Wire(7, 0, port.id(), 0)))) == null, "graph");
			CompoundTag tag = new CompoundTag();
			helper.assertTrue(a.writeToClipboard(tag, Direction.NORTH) && b.readFromClipboard(tag, null, Direction.EAST, false), "copied");
			Graph pasted = b.control().snapshot();
			// a: inward south, port to the east; b: inward west, so the port is to the south
			Card there = pasted.device(CardType.DECANT_PORT, new Card.Cell(-2, 0, 2));
			helper.assertTrue(there != null && pasted.wireInto(there.id(), 0) != null, "the port in the matching place is wired");
			helper.assertTrue(pasted.wires().size() == 2, "the missing thermometer keeps its wire");
		}).thenSucceed();
	}
}
