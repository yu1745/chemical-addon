package com.yu1745.chemicaladdon.control;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.yu1745.chemicaladdon.control.graph.*;

class GraphTest {

	private static final double NONE = Signal.NONE;
	private static final int DT = 4;

	private final Graph graph = new Graph();
	private final GraphRuntime runtime = new GraphRuntime();
	private final Map<Integer, double[]> world = new HashMap<>();
	private int nextId = 1;

	@BeforeEach
	void clean() {
		world.clear();
	}

	private Card add(CardType type, int... params) {
		int id = nextId++;
		Card c = Card.create(id, type, 0, 0, type.isDevice() && type != CardType.BURNER ? new Card.Cell(id, 0, 0) : null);
		for (int i = 0; i < params.length; i++) {
			var p = new java.util.ArrayList<>(c.params());
			p.set(i, params[i]);
			c = new Card(id, type, 0, 0, "", c.cell(), p);
		}
		assertNull(graph.apply(new GraphOp.PutCard(c)));
		return c;
	}

	private void wire(Card a, int out, Card b, int in) {
		assertNull(graph.apply(new GraphOp.Connect(new Wire(a.id(), out, b.id(), in))));
	}

	private void set(Card c, double... v) {
		world.put(c.id(), v);
	}

	private boolean step() {
		return runtime.step(DT, this::read);
	}

	private double read(Card c, int o) {
		return world.containsKey(c.id()) ? world.get(c.id())[o] : NONE;
	}

	private void steps(int n) {
		for (int i = 0; i < n; i++) step();
	}

	private double at(Card c, int pin) {
		return runtime.input(c.id(), pin);
	}

	@Test
	void hysteresisHoldsBetweenTheTwoValues() {
		Card t = add(CardType.THERMOMETER), cmp = add(CardType.COMPARE, 0, 80, 75), port = add(CardType.PORT);
		wire(t, 0, cmp, 0);
		wire(cmp, 0, port, 0);
		runtime.load(graph);
		double[][] script = { { 20, 0 }, { 79, 0 }, { 80, 1 }, { 76, 1 }, { 75, 1 }, { 74, 0 }, { 79, 0 }, { 95, 1 } };
		for (double[] s : script) {
			set(t, s[0]);
			step();
			assertEquals(s[1], at(port, 0), "at " + s[0]);
		}
		assertFalse(step(), "unchanged readings are not evaluated again");
	}

	@Test
	void lowSideComparison() {
		Card l = add(CardType.LEVEL), cmp = add(CardType.COMPARE, 1, 80, 90), port = add(CardType.PORT);
		wire(l, 0, cmp, 0);
		wire(cmp, 0, port, 0);
		runtime.load(graph);
		for (double[] s : new double[][] { { 85, 0 }, { 80, 1 }, { 90, 1 }, { 91, 0 }, { 85, 0 } }) {
			set(l, s[0]);
			step();
			assertEquals(s[1], at(port, 0), "at " + s[0]);
		}
	}

	@Test
	void comparisonSettingsStayConsistent() {
		Card c = Card.create(1, CardType.COMPARE, 0, 0);
		assertEquals(List.of(0, 60, 60), c.with(1, 60).params());
		assertEquals(List.of(0, 90, 90), c.with(2, 90).params());
		assertEquals(List.of(1, 80, 85), c.with(0, 1).params());
		assertEquals(9999, c.with(1, Integer.MAX_VALUE).param(1));
	}

	@Test
	void missingSensorClosesAndNeverOpensThroughNot() {
		Card t = add(CardType.THERMOMETER), cmp = add(CardType.COMPARE), not = add(CardType.NOT), port = add(CardType.PORT);
		wire(t, 0, cmp, 0);
		wire(cmp, 0, not, 0);
		wire(not, 0, port, 0);
		runtime.load(graph);
		set(t, 20);
		step();
		assertEquals(1, at(port, 0));
		world.clear();
		step();
		assertTrue(Signal.isNone(at(port, 0)));
		assertFalse(Signal.isOn(at(port, 0)));
		set(t, 20);
		step();
		assertEquals(1, at(port, 0), "recovers when the gauge is back");
	}

	@Test
	void gatesWithMissingSignals() {
		Card a = add(CardType.CATALYST), b = add(CardType.CATALYST);
		Card and = add(CardType.AND), or = add(CardType.OR);
		Card p = add(CardType.PORT), q = add(CardType.PORT);
		wire(a, 0, and, 0);
		wire(b, 0, and, 3);
		wire(a, 0, or, 0);
		wire(b, 0, or, 1);
		wire(and, 0, p, 0);
		wire(or, 0, q, 0);
		runtime.load(graph);
		double[][] table = { { 0, 0, 0, 0 }, { 1, 0, 0, 1 }, { 1, 1, 1, 1 }, { NONE, 0, 0, NONE }, { NONE, 1, NONE, 1 } };
		for (double[] row : table) {
			set(a, row[0]);
			set(b, row[1]);
			step();
			assertEquals(row[2], at(p, 0));
			assertEquals(row[3], at(q, 0));
		}
	}

	@Test
	void latchRemembersAndResetWins() {
		Card s = add(CardType.CATALYST), r = add(CardType.CATALYST), latch = add(CardType.LATCH), p = add(CardType.PORT);
		wire(s, 0, latch, 0);
		wire(r, 0, latch, 1);
		wire(latch, 0, p, 0);
		runtime.load(graph);
		for (double[] row : new double[][] { { 0, 0, 0 }, { 1, 0, 1 }, { 0, 0, 1 }, { 0, 1, 0 }, { 1, 1, 0 }, { 0, 0, 0 } }) {
			set(s, row[0]);
			set(r, row[1]);
			steps(2);
			assertEquals(row[2], at(p, 0));
		}
		set(s, 1);
		steps(2);
		set(r, NONE);
		steps(2);
		assertTrue(Signal.isNone(at(p, 0)), "a latch whose reset gauge is gone is not trusted");
		set(r, 0);
		steps(2);
		assertEquals(1, at(p, 0));
	}

	@Test
	void timers() {
		int[] expectOn = new int[3];
		int[] expectLength = new int[3];
		for (int mode = 0; mode < 3; mode++) {
			Graph g = new Graph();
			Card in = Card.create(1, CardType.CATALYST, 0, 0, new Card.Cell(1, 0, 0));
			Card timer = new Card(2, CardType.TIMER, 0, 0, "", null, List.of(mode, 2));
			g.apply(new GraphOp.PutCard(in));
			g.apply(new GraphOp.PutCard(timer));
			g.apply(new GraphOp.Connect(new Wire(1, 0, 2, 0)));
			GraphRuntime r = new GraphRuntime();
			r.load(g);
			int firstOn = -1, length = 0;
			for (int i = 0; i < 60; i++) {
				int now = i;
				r.step(DT, (c, o) -> now >= 5 && now < 25 ? 1 : 0); // on for 80 ticks
				if (Signal.isOn(r.output(2, 0))) {
					if (firstOn < 0) firstOn = i;
					length++;
				}
			}
			expectOn[mode] = firstOn;
			expectLength[mode] = length;
		}
		assertArrayEquals(new int[] { 15, 6, 6 }, expectOn, "delayed on, immediate, immediate (plus one step)");
		assertArrayEquals(new int[] { 11, 29, 10 }, expectLength);
	}

	private Card[] batch() {
		Card ph = add(CardType.PH), level = add(CardType.LEVEL), go = add(CardType.CATALYST);
		Card neutral = add(CardType.COMPARE, 0, 7, 7), empty = add(CardType.COMPARE, 1, 2, 2);
		Card seq = add(CardType.SEQUENCE, 3, 0, 10, 30, 10);
		Card inlet = add(CardType.INLET), stir = add(CardType.STIRRER), out = add(CardType.DECANT_PORT);
		wire(ph, 0, neutral, 0);
		wire(level, 0, empty, 0);
		wire(go, 0, seq, CardType.SEQ_START);
		wire(neutral, 0, seq, CardType.SEQ_NEXT);
		wire(empty, 0, seq, CardType.SEQ_NEXT + 2);
		wire(seq, 0, inlet, 0);
		wire(seq, 1, stir, 0);
		wire(seq, 2, out, 0);
		runtime.load(graph);
		set(ph, 3);
		set(level, 50);
		set(go, 0);
		step();
		return new Card[] { ph, level, go, seq, inlet, stir, out };
	}

	private String active(Card[] b) {
		StringBuilder s = new StringBuilder();
		for (int i = 4; i < 7; i++) s.append(Signal.isOn(at(b[i], 0)) ? '1' : '0');
		return s.toString();
	}

	@Test
	void batchRunsThroughItsStepsOnce() {
		Card[] b = batch();
		assertEquals("000", active(b));
		set(b[2], 1);
		steps(2);
		assertEquals("100", active(b));
		steps(50);
		assertEquals("100", active(b), "waits for the pH");
		set(b[0], 7);
		steps(2);
		assertEquals("010", active(b));
		steps(148);
		assertEquals("010", active(b), "stirs for 30 s");
		steps(2);
		assertEquals("001", active(b));
		set(b[1], 1);
		steps(2);
		assertEquals("000", active(b));
		steps(20);
		assertEquals("000", active(b), "the start signal still being on does not start another batch");
	}

	@Test
	void losingTheGaugePausesTheBatch() {
		Card[] b = batch();
		set(b[2], 1);
		steps(2);
		world.remove(b[0].id());
		steps(2);
		assertEquals("000", active(b), "feed closes while the pH is unknown");
		set(b[0], 3);
		steps(2);
		assertEquals("100", active(b));
		runtime.reset();
		steps(3);
		assertEquals("000", active(b), "a reset does not restart on a start level that is still on");
	}

	@Test
	void memorySurvivesSaving() {
		Card[] b = batch();
		set(b[2], 1);
		set(b[0], 7);
		steps(30);
		assertEquals("010", active(b));
		int[] saved = runtime.saveStates();
		GraphRuntime loaded = new GraphRuntime();
		loaded.load(graph);
		loaded.loadStates(saved);
		assertEquals(runtime.elapsedOf(b[3].id()), loaded.elapsedOf(b[3].id()));
		loaded.step(DT, this::read);
		assertEquals(1, loaded.input(b[5].id(), 0));
		loaded.loadStates(new int[] { 999, 1, 1, 1, 1, b[3].id(), 77, -5, 9, 3, 1 });
		assertEquals(6, loaded.stepOf(b[3].id()), "nonsense in a save is clamped");
	}

	@Test
	void triggerStartsOnlyAnIdleSequence() {
		Card[] b = batch();
		runtime.trigger(b[3].id());
		steps(1);
		assertEquals("100", active(b));
		set(b[0], 7);
		steps(2);
		runtime.trigger(b[3].id());
		steps(1);
		assertEquals("010", active(b));
	}

	@Test
	void loopsNeedAMemoryCard() {
		Card and = add(CardType.AND), or = add(CardType.OR), not = add(CardType.NOT), latch = add(CardType.LATCH);
		wire(and, 0, or, 0);
		wire(or, 0, not, 0);
		assertEquals(Reject.LOOP, graph.checkWire(new Wire(not.id(), 0, and.id(), 0)));
		assertEquals(Reject.SELF, graph.checkWire(new Wire(and.id(), 0, and.id(), 1)));
		wire(not, 0, latch, 0);
		wire(latch, 0, and, 0); // broken by the latch
		wire(not, 0, latch, 1);
		runtime.load(graph);
		steps(5);
	}

	@Test
	void aLoopThroughATimerOscillatesAtItsOwnPace() {
		Card not = add(CardType.NOT), timer = add(CardType.TIMER, 0, 1), sw = add(CardType.SWITCH, 1), and = add(CardType.AND);
		wire(sw, 0, and, 0);
		wire(and, 0, timer, 0);
		wire(timer, 0, not, 0);
		assertNull(graph.checkWire(new Wire(not.id(), 0, and.id(), 1)));
		wire(sw, 0, timer, 0);
		wire(not, 0, and, 1);
		runtime.load(graph);
		steps(10);
		assertEquals(0, runtime.output(not.id(), 0));
	}

	@Test
	void wiresAreChecked() {
		Card t = add(CardType.THERMOMETER), port = add(CardType.PORT), cmp = add(CardType.COMPARE), cmp2 = add(CardType.COMPARE);
		assertEquals(Reject.TYPE, graph.checkWire(new Wire(t.id(), 0, port.id(), 0)));
		assertEquals(Reject.NO_SUCH_CARD, graph.checkWire(new Wire(t.id(), 0, 4711, 0)));
		for (int pin : new int[] { -1, 1, Integer.MAX_VALUE }) {
			assertEquals(Reject.NO_SUCH_PIN, graph.checkWire(new Wire(t.id(), pin, cmp.id(), 0)));
			assertEquals(Reject.NO_SUCH_PIN, graph.checkWire(new Wire(t.id(), 0, cmp.id(), pin)));
		}
		wire(cmp, 0, port, 0);
		wire(cmp2, 0, port, 0);
		assertEquals(1, graph.wires().size(), "a second wire replaces the first");
		assertEquals(cmp2.id(), graph.wireInto(port.id(), 0).from());
		assertNull(graph.apply(new GraphOp.RemoveCard(cmp2.id())));
		assertFalse(graph.hasWires());
	}

	@Test
	void hostileCardsAreRefused() {
		Card ok = add(CardType.COMPARE);
		Card dev = add(CardType.THERMOMETER);
		List<Card> bad = List.of(
			new Card(0, CardType.AND, 0, 0, "", null, List.of()),
			new Card(50, null, 0, 0, "", null, List.of()),
			new Card(50, CardType.AND, 5000, 0, "", null, List.of()),
			new Card(50, CardType.AND, 0, Integer.MIN_VALUE, "", null, List.of()),
			new Card(50, CardType.AND, 0, 0, "x".repeat(25), null, List.of()),
			new Card(50, CardType.AND, 0, 0, "a\u00a7kb", null, List.of()),
			new Card(50, CardType.AND, 0, 0, "", null, List.of(1)),
			new Card(50, CardType.COMPARE, 0, 0, "", null, List.of(0, 10, 20)),
			new Card(50, CardType.COMPARE, 0, 0, "", null, List.of(2, 10, 10)),
			new Card(50, CardType.TIMER, 0, 0, "", null, List.of(0, Integer.MAX_VALUE)),
			new Card(50, CardType.PORT, 0, 0, "", null, List.of()),
			new Card(50, CardType.PORT, 0, 0, "", new Card.Cell(49, 0, 0), List.of()),
			new Card(50, CardType.PORT, 0, 0, "", new Card.Cell(0, Integer.MIN_VALUE, 0), List.of()),
			new Card(50, CardType.AND, 0, 0, "", new Card.Cell(1, 0, 0), List.of()),
			new Card(ok.id(), CardType.AND, 0, 0, "", null, List.of()),
			new Card(dev.id(), CardType.THERMOMETER, 0, 0, "", new Card.Cell(9, 9, 9), List.of()));
		for (Card c : bad) assertEquals(Reject.BAD_CARD, graph.apply(new GraphOp.PutCard(c)), c.toString());
		assertEquals(Reject.DUPLICATE, graph.apply(new GraphOp.PutCard(Card.create(50, CardType.THERMOMETER, 0, 0, dev.cell()))));
		assertEquals(2, graph.cards().size());
	}

	@Test
	void limitsAndAtomicEdits() {
		while (graph.cards().size() < Graph.MAX_CARDS) add(CardType.AND);
		assertEquals(Reject.TOO_MANY, graph.apply(new GraphOp.PutCard(Card.create(9999, CardType.AND, 0, 0))));
		int before = graph.cards().size();
		assertEquals(Reject.NO_SUCH_CARD, graph.applyAll(List.of(new GraphOp.RemoveCard(1), new GraphOp.RemoveCard(1))));
		assertEquals(before, graph.cards().size(), "a refused group changes nothing");
	}

	@Test
	void templatesFitTheirVesselAndNeverStealAPart() {
		add(CardType.THERMOMETER);
		add(CardType.BAUME);
		add(CardType.TURBIDITY);
		add(CardType.LEVEL);
		add(CardType.PH);
		add(CardType.DECANT_PORT);
		add(CardType.INLET);
		add(CardType.STIRRER);
		int[] wires = { 2, 7, 7, 2 };
		for (Template t : Template.values()) {
			Graph g = graph.copy();
			Template.Result r = t.build(g);
			assertTrue(r.missing().isEmpty(), t + " " + r.missing());
			assertNull(g.applyAll(r.ops()));
			assertEquals(wires[t.ordinal()], g.wires().size(), t.name());
			assertNoOverlap(g);
			Template.Result again = t.build(g);
			assertFalse(again.missing().isEmpty(), "the outlet or feed is already controlled");
			assertNull(g.applyAll(again.ops()));
		}
		assertEquals(java.util.Set.of(CardType.LEVEL, CardType.INLET), Template.OVERFLOW.build(new Graph()).missing());
	}

	private static void assertNoOverlap(Graph g) {
		for (Card a : g.cards()) for (Card b : g.cards()) {
			if (a.id() >= b.id()) continue;
			boolean apart = a.x() + CardLayout.width(a.type()) <= b.x() || b.x() + CardLayout.width(b.type()) <= a.x()
				|| a.y() + CardLayout.height(g, a) <= b.y() || b.y() + CardLayout.height(g, b) <= a.y();
			assertTrue(apart, a + " overlaps " + b);
		}
	}
}
