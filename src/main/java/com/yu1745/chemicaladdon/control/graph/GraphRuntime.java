package com.yu1745.chemicaladdon.control.graph;

import static com.yu1745.chemicaladdon.control.graph.Signal.NONE;
import static com.yu1745.chemicaladdon.control.graph.Signal.isNone;
import static com.yu1745.chemicaladdon.control.graph.Signal.isOn;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Evaluates a {@link Graph}. One {@link #step} is: memory cards publish the
 * state they had, the rest is computed in dependency order, memory cards take
 * in their inputs. Same graph, same readings, same steps: same result.
 */
public final class GraphRuntime {

	/** Readings of the outside world: a sensor or redstone output, {@link Signal#NONE} when missing. */
	@FunctionalInterface
	public interface Source {
		double read(Card card, int output);
	}

	/** Per-card memory; meaning by type, see the step methods. Saved, so timers and batches survive a reload. */
	private static final class State {
		int main;      // compare/latch/timer: output on; sequence: running step, 0 = idle
		int elapsed;   // ticks
		int previous = -1; // last level of the edge input; -1 = none seen, so a level already on is no edge
		boolean paused; // an input the card depends on has no signal
	}

	private Graph graph = new Graph();
	private List<Card> order = List.of();
	private final Map<Integer, State> states = new HashMap<>();
	private final Map<Integer, double[]> outputs = new HashMap<>();
	private Map<Integer, double[]> readings = new HashMap<>();
	private boolean dirty = true;
	private boolean timing;

	/** Use this graph from now on. Memory of cards that still exist is kept. */
	public void load(Graph next) {
		graph = next.copy();
		order = graph.order();
		states.keySet().removeIf(id -> graph.card(id) == null);
		outputs.keySet().removeIf(id -> graph.card(id) == null);
		for (Card c : order) {
			outputs.computeIfAbsent(c.id(), id -> none(c.type().outputs.size()));
		}
		dirty = true;
	}

	/** Forget latches, timers and running sequences. */
	public void reset() {
		states.clear();
		outputs.replaceAll((id, v) -> none(v.length));
		dirty = true;
	}

	/** Advance by {@code ticks}. Returns false when nothing could have changed and nothing was computed. */
	public boolean step(int ticks, Source source) {
		Map<Integer, double[]> now = new HashMap<>();
		for (Card c : order) {
			if (c.type().group == CardType.Group.SENSOR || c.type() == CardType.REDSTONE_IN || c.type() == CardType.INLET) {
				double[] values = new double[c.type().outputs.size()];
				for (int i = 0; i < values.length; i++) values[i] = finite(source.read(c, i));
				now.put(c.id(), values);
			}
		}
		if (!dirty && !timing && same(now, readings)) return false;
		readings = now;
		dirty = false;
		timing = false;
		for (Card c : order) {
			if (c.type().hasMemory()) publish(c);
		}
		for (Card c : order) {
			if (!c.type().hasMemory()) compute(c);
		}
		for (Card c : order) {
			if (c.type().hasMemory()) absorb(c, ticks);
		}
		return true;
	}

	/** Start an idle sequence from the editor's button. */
	public void trigger(int card) {
		Card c = graph.card(card);
		if (c != null && c.type() == CardType.SEQUENCE && state(card).main == 0) {
			state(card).main = 1;
			state(card).elapsed = 0;
			dirty = true;
		}
	}

	// ---------------------------------------------------------------- results

	public double output(int card, int pin) {
		double[] v = outputs.get(card);
		return v == null || pin < 0 || pin >= v.length ? NONE : v[pin];
	}

	/** Value arriving at an input; {@link Signal#NONE} when unwired. */
	public double input(int card, int pin) {
		Wire w = graph.wireInto(card, pin);
		return w == null ? NONE : output(w.from(), w.out());
	}

	private boolean wired(Card c, int pin) {
		return graph.wireInto(c.id(), pin) != null;
	}

	/** Running step of a sequence, 0 when idle. */
	public int stepOf(int card) {
		State s = states.get(card);
		return s == null ? 0 : s.main;
	}

	/** Ticks the running timer or step has counted. */
	public int elapsedOf(int card) {
		State s = states.get(card);
		return s == null ? 0 : s.elapsed;
	}

	public boolean isPaused(int card) {
		State s = states.get(card);
		return s != null && s.paused;
	}

	// ------------------------------------------------------------- evaluation

	private void compute(Card c) {
		double[] out = outputs.get(c.id());
		switch (c.type()) {
			case COMPARE -> out[0] = compare(c, input(c.id(), 0));
			case AND, OR -> out[0] = gate(c, c.type() == CardType.OR);
			case NOT -> {
				double in = input(c.id(), 0);
				out[0] = isNone(in) ? NONE : Signal.of(!isOn(in));
			}
			case SWITCH -> out[0] = c.param(0);
			default -> {
				double[] read = readings.get(c.id());
				if (read != null) System.arraycopy(read, 0, out, 0, out.length);
			}
		}
	}

	private double compare(Card c, double in) {
		State s = state(c.id());
		if (isNone(in)) {
			s.main = 0;
			return NONE;
		}
		boolean below = c.param(0) == 1;
		int on = c.param(1);
		int off = c.param(2);
		if (below ? in <= on : in >= on) {
			s.main = 1;
		} else if (below ? in > off : in < off) {
			s.main = 0;
		}
		return s.main;
	}

	/** An input that decides alone (off for AND, on for OR) wins; otherwise one missing signal makes the result missing. */
	private double gate(Card c, boolean or) {
		boolean any = false;
		boolean missing = false;
		for (int i = 0; i < c.type().inputs.size(); i++) {
			if (!wired(c, i)) continue;
			any = true;
			double v = input(c.id(), i);
			if (isNone(v)) missing = true;
			else if (isOn(v) == or) return Signal.of(or);
		}
		return !any || missing ? NONE : Signal.of(!or);
	}

	private void publish(Card c) {
		State s = state(c.id());
		double[] out = outputs.get(c.id());
		if (c.type() == CardType.SEQUENCE) {
			for (int i = 0; i < out.length; i++) {
				out[i] = i + 1 != s.main ? 0 : s.paused ? NONE : 1;
			}
		} else {
			out[0] = s.paused || !wired(c, 0) ? NONE : s.main;
		}
	}

	private void absorb(Card c, int ticks) {
		State s = state(c.id());
		int main = s.main;
		boolean paused = s.paused;
		switch (c.type()) {
			case LATCH -> latch(c, s);
			case TIMER -> timer(c, s, ticks);
			case SEQUENCE -> sequence(c, s, ticks);
			default -> throw new IllegalStateException(c.type().name());
		}
		dirty |= main != s.main || paused != s.paused;
	}

	private void latch(Card c, State s) {
		double set = input(c.id(), 0);
		double reset = input(c.id(), 1);
		if (isOn(reset)) {
			s.main = 0;
			s.paused = false;
			return;
		}
		s.paused = wired(c, 0) && isNone(set) || wired(c, 1) && isNone(reset);
		if (!s.paused && isOn(set)) s.main = 1;
	}

	private void timer(Card c, State s, int ticks) {
		double in = input(c.id(), 0);
		s.paused = isNone(in);
		if (s.paused) {
			s.previous = -1;
			return;
		}
		boolean on = isOn(in);
		int limit = c.param(1) * 20;
		switch (c.param(0)) {
			case 0 -> { // on delay
				if (!on) {
					s.main = 0;
					s.elapsed = 0;
				} else if (s.main == 0) {
					s.elapsed += ticks;
					if (s.elapsed >= limit) s.main = 1;
					else timing = true;
				}
			}
			case 1 -> { // off delay
				if (on) {
					s.main = 1;
					s.elapsed = 0;
				} else if (s.main == 1) {
					s.elapsed += ticks;
					if (s.elapsed >= limit) s.main = 0;
					else timing = true;
				}
			}
			default -> { // single pulse per rising edge
				if (on && s.previous == 0) {
					s.main = 1;
					s.elapsed = 0;
				} else if (s.main == 1) {
					s.elapsed += ticks;
				}
				if (s.main == 1) {
					if (s.elapsed >= limit) s.main = 0;
					else timing = true;
				}
			}
		}
		s.previous = on ? 1 : 0;
	}

	private void sequence(Card c, State s, int ticks) {
		double start = input(c.id(), CardType.SEQ_START);
		double reset = input(c.id(), CardType.SEQ_RESET);
		boolean rising = isOn(start) && s.previous == 0;
		s.previous = isNone(start) ? -1 : isOn(start) ? 1 : 0;
		if (isOn(reset)) {
			s.main = 0;
			s.elapsed = 0;
			s.paused = false;
			return;
		}
		int steps = c.param(CardType.SEQ_STEPS);
		if (s.main > steps) s.main = 0; // steps were removed while running
		if (s.main == 0) {
			s.paused = false;
			s.elapsed = 0;
			if (rising) s.main = 1;
			return;
		}
		int next = CardType.SEQ_NEXT + s.main - 1;
		double condition = input(c.id(), next);
		s.paused = wired(c, next) && isNone(condition) || wired(c, CardType.SEQ_RESET) && isNone(reset);
		if (s.paused) return;
		boolean finished;
		if (wired(c, next)) {
			finished = isOn(condition);
		} else {
			s.elapsed += ticks;
			finished = s.elapsed >= c.param(CardType.SEQ_SECONDS + s.main - 1) * 20;
			timing |= !finished;
		}
		if (finished) {
			s.elapsed = 0;
			s.main = s.main < steps ? s.main + 1 : c.param(CardType.SEQ_LOOP) == 1 ? 1 : 0;
		}
	}

	// ------------------------------------------------------------ persistence

	/** Memory as {@code id, main, elapsed, previous, paused} quintuples. */
	public int[] saveStates() {
		int[] out = new int[states.size() * 5];
		int i = 0;
		for (var e : new java.util.TreeMap<>(states).entrySet()) {
			State s = e.getValue();
			out[i++] = e.getKey();
			out[i++] = s.main;
			out[i++] = s.elapsed;
			out[i++] = s.previous;
			out[i++] = s.paused ? 1 : 0;
		}
		return out;
	}

	public void loadStates(int[] data) {
		states.clear();
		for (int i = 0; i + 4 < data.length; i += 5) {
			Card c = graph.card(data[i]);
			if (c == null) continue;
			State s = state(data[i]);
			s.main = Math.max(0, Math.min(c.type() == CardType.SEQUENCE ? 6 : 1, data[i + 1]));
			s.elapsed = Math.max(0, data[i + 2]);
			s.previous = Math.max(-1, Math.min(1, data[i + 3]));
			s.paused = data[i + 4] != 0;
		}
		dirty = true;
	}

	private State state(int card) {
		return states.computeIfAbsent(card, id -> new State());
	}

	private static double[] none(int n) {
		double[] v = new double[n];
		Arrays.fill(v, NONE);
		return v;
	}

	private static double finite(double v) {
		return Double.isFinite(v) ? v : NONE;
	}

	private static boolean same(Map<Integer, double[]> a, Map<Integer, double[]> b) {
		if (!a.keySet().equals(b.keySet())) return false;
		for (var e : a.entrySet()) {
			if (!Arrays.equals(e.getValue(), b.get(e.getKey()))) return false;
		}
		return true;
	}
}
