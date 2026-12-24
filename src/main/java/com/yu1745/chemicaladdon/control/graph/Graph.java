package com.yu1745.chemicaladdon.control.graph;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Cards and wires. Every change goes through {@link #apply}, which checks it. */
public final class Graph {

	public static final int MAX_CARDS = 96;
	public static final int MAX_WIRES = 192;

	private final Map<Integer, Card> cards = new LinkedHashMap<>();
	private final Map<Wire.Input, Wire> wires = new LinkedHashMap<>();

	public Graph() {}

	public Graph copy() {
		Graph g = new Graph();
		g.cards.putAll(cards);
		g.wires.putAll(wires);
		return g;
	}

	public Collection<Card> cards() {
		return Collections.unmodifiableCollection(cards.values());
	}

	public Collection<Wire> wires() {
		return Collections.unmodifiableCollection(wires.values());
	}

	public Card card(int id) {
		return cards.get(id);
	}

	/** The wire ending at this input, or null. */
	public Wire wireInto(int card, int pin) {
		return wires.get(new Wire.Input(card, pin));
	}

	public boolean hasWires() {
		return !wires.isEmpty();
	}

	public boolean isWired(int card) {
		return wires.values().stream().anyMatch(w -> w.from() == card || w.to() == card);
	}

	public Card device(CardType type, Card.Cell cell) {
		for (Card c : cards.values()) {
			if (c.type() == type && java.util.Objects.equals(c.cell(), cell)) return c;
		}
		return null;
	}

	/** Smallest unused id at or above {@code from}. */
	public int freeId(int from) {
		int id = Math.max(1, from);
		while (cards.containsKey(id)) id++;
		return id;
	}

	// ------------------------------------------------------------------ edits

	/** Apply all operations or none. Returns null on success. */
	public Reject applyAll(List<GraphOp> ops) {
		Graph trial = copy();
		for (GraphOp op : ops) {
			Reject r = trial.apply(op);
			if (r != null) return r;
		}
		cards.clear();
		cards.putAll(trial.cards);
		wires.clear();
		wires.putAll(trial.wires);
		return null;
	}

	/** Apply one operation; returns why it is refused, or null when done. */
	public Reject apply(GraphOp op) {
		if (op instanceof GraphOp.PutCard put) {
			Reject r = checkCard(put.card());
			if (r == null) cards.put(put.card().id(), put.card());
			return r;
		}
		if (op instanceof GraphOp.RemoveCard remove) {
			if (cards.remove(remove.id()) == null) return Reject.NO_SUCH_CARD;
			wires.values().removeIf(w -> w.from() == remove.id() || w.to() == remove.id());
			return null;
		}
		if (op instanceof GraphOp.Connect connect) {
			Reject r = checkWire(connect.wire());
			if (r == null) {
				wires.put(connect.wire().target(), connect.wire());
			}
			return r;
		}
		GraphOp.Disconnect cut = (GraphOp.Disconnect) op;
		return wires.remove(new Wire.Input(cut.card(), cut.pin())) == null ? Reject.NO_SUCH_PIN : null;
	}

	private Reject checkCard(Card card) {
		if (card == null || !card.isSane()) return Reject.BAD_CARD;
		Card old = cards.get(card.id());
		if (old == null) {
			if (cards.size() >= MAX_CARDS) return Reject.TOO_MANY;
		} else if (old.type() != card.type() || !java.util.Objects.equals(old.cell(), card.cell())) {
			return Reject.BAD_CARD; // an id never changes what it stands for
		}
		if (card.type().isDevice()) {
			Card same = device(card.type(), card.cell());
			if (same != null && same.id() != card.id()) return Reject.DUPLICATE;
		}
		return null;
	}

	/** Why this wire cannot be made, or null. Also used while the player is still dragging it. */
	public Reject checkWire(Wire w) {
		Card from = cards.get(w.from());
		Card to = cards.get(w.to());
		if (from == null || to == null) return Reject.NO_SUCH_CARD;
		if (w.out() < 0 || w.out() >= from.type().outputs.size() || w.in() < 0 || w.in() >= to.type().inputs.size()) {
			return Reject.NO_SUCH_PIN;
		}
		if (w.from() == w.to() && !to.type().hasMemory()) return Reject.SELF;
		if (from.type().outputs.get(w.out()).type() != to.type().inputs.get(w.in()).type()) return Reject.TYPE;
		if (!wires.containsKey(w.target()) && wires.size() >= MAX_WIRES) return Reject.TOO_MANY;
		return closesLoop(w) ? Reject.LOOP : null;
	}

	/** Whether {@code w} would close a loop that no memory card breaks. */
	private boolean closesLoop(Wire w) {
		if (cards.get(w.to()).type().hasMemory()) return false;
		Deque<Integer> open = new ArrayDeque<>(List.of(w.to()));
		Set<Integer> seen = new HashSet<>();
		while (!open.isEmpty()) {
			int at = open.pop();
			if (at == w.from()) return true;
			if (!seen.add(at)) continue;
			for (Wire next : wires.values()) {
				if (next.from() == at && !next.target().equals(w.target()) && !cards.get(next.to()).type().hasMemory()) {
					open.push(next.to());
				}
			}
		}
		return false;
	}

	/**
	 * Cards in evaluation order: sources first, ties by id. Memory cards do not
	 * wait for their inputs, which is what makes loops through them legal.
	 */
	List<Card> order() {
		List<Card> left = new ArrayList<>(cards.values());
		left.sort(java.util.Comparator.comparingInt(Card::id));
		List<Card> out = new ArrayList<>(left.size());
		Set<Integer> done = new HashSet<>();
		while (!left.isEmpty()) {
			int before = left.size();
			for (var it = left.iterator(); it.hasNext();) {
				Card c = it.next();
				boolean ready = c.type().hasMemory();
				if (!ready) {
					ready = true;
					for (int i = 0; i < c.type().inputs.size() && ready; i++) {
						Wire w = wireInto(c.id(), i);
						ready = w == null || done.contains(w.from());
					}
				}
				if (ready) {
					out.add(c);
					done.add(c.id());
					it.remove();
				}
			}
			if (left.size() == before) throw new IllegalStateException("graph has an unbroken loop");
		}
		return out;
	}
}
