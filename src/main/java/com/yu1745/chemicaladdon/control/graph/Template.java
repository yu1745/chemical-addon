package com.yu1745.chemicaladdon.control.graph;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Ready-made wirings for the usual jobs, attached to the parts the vessel has. */
public enum Template {
	THERMOSTAT, DECANT, BATCH, OVERFLOW;

	/** The edits, and the kinds of part the vessel lacks (their wires are left out). */
	public record Result(List<GraphOp> ops, Set<CardType> missing) {}

	private static final CardType[] OUTLETS = { CardType.DECANT_PORT, CardType.HOSE, CardType.PORT };
	private static final CardType[] FEEDS = { CardType.INLET, CardType.PORT };

	public String key() {
		return name().toLowerCase(Locale.ROOT);
	}

	public Result build(Graph graph) {
		Builder b = new Builder(graph);
		switch (this) {
			case THERMOSTAT -> {
				Card hot = b.add(CardType.COMPARE);
				b.wire(b.part(CardType.THERMOMETER), 0, hot, 0);
				b.wire(hot, 0, b.part(OUTLETS), 0);
			}
			case DECANT -> {
				Card strong = b.add(b.compare(false, 24, 24));
				Card empty = b.add(b.compare(true, 10, 10));
				Card and = b.add(CardType.AND);
				Card latch = b.add(CardType.LATCH);
				Card cloud = b.part(CardType.TURBIDITY);
				b.wire(b.part(CardType.BAUME), 0, strong, 0);
				b.wire(strong, 0, and, 0);
				b.wire(cloud, 1, and, 1);
				b.wire(b.part(CardType.LEVEL), 0, empty, 0);
				b.wire(and, 0, latch, 0);
				b.wire(empty, 0, latch, 1);
				b.wire(latch, 0, b.part(OUTLETS), 0);
			}
			case BATCH -> {
				Card neutral = b.add(b.compare(false, 7, 7));
				Card empty = b.add(b.compare(true, 2, 2));
				Card sequence = b.add(CardType.SEQUENCE);
				Card feed = b.part(FEEDS);
				b.wire(b.part(CardType.PH), 0, neutral, 0);
				b.wire(b.part(CardType.LEVEL), 0, empty, 0);
				b.wire(neutral, 0, sequence, CardType.SEQ_NEXT);
				b.wire(empty, 0, sequence, CardType.SEQ_NEXT + 2);
				b.wire(sequence, 0, feed, 0);
				b.wire(sequence, 1, b.part(CardType.STIRRER), 0);
				b.wire(sequence, 2, b.part(OUTLETS), 0);
			}
			case OVERFLOW -> {
				Card room = b.add(b.compare(true, 80, 90));
				b.wire(b.part(CardType.LEVEL), 0, room, 0);
				b.wire(room, 0, b.part(FEEDS), 0);
			}
		}
		return b.finish();
	}

	private static final class Builder {
		private final Graph graph;
		private final List<GraphOp> ops = new ArrayList<>();
		private final Set<CardType> missing = EnumSet.noneOf(CardType.class);
		private final Set<Integer> taken = new java.util.HashSet<>();

		Builder(Graph graph) {
			this.graph = graph.copy();
		}

		/** A free part of one of these kinds, preferring earlier kinds. */
		Card part(CardType... kinds) {
			for (CardType kind : kinds) {
				for (Card c : graph.cards()) {
					if (c.type() != kind || taken.contains(c.id())) continue;
					if (kind.inputs.isEmpty()) return c;
					if (graph.wireInto(c.id(), 0) != null) continue; // never take over a part that is already controlled
					taken.add(c.id());
					return c;
				}
			}
			missing.add(kinds[0]);
			return null;
		}

		Card compare(boolean below, int on, int off) {
			return new Card(1, CardType.COMPARE, 0, 0, "", null, List.of(below ? 1 : 0, on, off));
		}

		Card add(CardType type) {
			return add(Card.create(1, type, 0, 0));
		}

		Card add(Card card) {
			Card c = card.withId(graph.freeId(1 + (int) (Math.random() * 1_000_000_000)))
				.at(100 + AutoLayout.COLUMN_GAP, AutoLayout.freeY(graph, 100 + AutoLayout.COLUMN_GAP, 96));
			push(new GraphOp.PutCard(c));
			return c;
		}

		void wire(Card from, int out, Card to, int in) {
			if (from != null && to != null) push(new GraphOp.Connect(new Wire(from.id(), out, to.id(), in)));
		}

		private void push(GraphOp op) {
			if (graph.apply(op) == null) ops.add(op);
		}

		Result finish() {
			for (GraphOp op : AutoLayout.arrange(graph)) push(op);
			return new Result(ops, missing);
		}
	}
}
