package com.yu1745.chemicaladdon.control.graph;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Sensors left, logic in the middle by depth, actuators right. */
public final class AutoLayout {

	public static final int COLUMN_GAP = 32;
	public static final int ROW_GAP = 4;
	/** Column for parts found before any logic exists: leaves room for one logic card in between. */
	public static final int ACTUATOR_X = 100 + 96 + 2 * COLUMN_GAP;

	private AutoLayout() {}

	/** Where to put a newly found part: under the cards already in its column. */
	public static Card placeNew(Graph graph, Card card) {
		int x = card.type().group == CardType.Group.SENSOR ? 0 : ACTUATOR_X;
		for (Card c : graph.cards()) {
			if (c.type().group == CardType.Group.ACTUATOR && card.type().group == CardType.Group.ACTUATOR) x = Math.max(x, c.x());
		}
		return card.at(x, freeY(graph, x, CardLayout.width(card.type())));
	}

	/** First y below everything that overlaps the column [x, x + width). */
	public static int freeY(Graph graph, int x, int width) {
		int y = 0;
		for (Card c : graph.cards()) {
			if (c.x() < x + width && c.x() + CardLayout.width(c.type()) > x) {
				y = Math.max(y, snap(c.y() + CardLayout.height(graph, c) + ROW_GAP));
			}
		}
		return y;
	}

	/** Edits that arrange the whole graph. */
	public static List<GraphOp> arrange(Graph graph) {
		Map<Integer, Integer> depth = new HashMap<>();
		int deepest = 0;
		for (Card c : graph.cards()) {
			if (c.type().group == CardType.Group.LOGIC) deepest = Math.max(deepest, depth(graph, c, depth, new HashSet<>()));
		}
		List<List<Card>> columns = new ArrayList<>();
		for (int i = 0; i <= deepest + 1; i++) columns.add(new ArrayList<>());
		for (Card c : graph.cards()) {
			columns.get(switch (c.type().group) {
				case SENSOR -> 0;
				case LOGIC -> depth.get(c.id());
				case ACTUATOR -> deepest + 1;
			}).add(c);
		}
		List<GraphOp> ops = new ArrayList<>();
		Map<Integer, Integer> centre = new HashMap<>();
		int x = 0;
		for (int i = 0; i < columns.size(); i++) {
			List<Card> column = columns.get(i);
			if (i == 0) {
				// wired sensors first, in the order they are used
				column.sort(Comparator.comparing((Card c) -> !graph.isWired(c.id())).thenComparingInt(Card::y).thenComparingInt(Card::id));
			} else {
				column.sort(Comparator.comparingDouble((Card c) -> wantedY(graph, c, centre)).thenComparingInt(Card::id));
			}
			int y = 0;
			int width = 0;
			for (Card c : column) {
				int h = CardLayout.height(graph, c);
				double wanted = i == 0 ? 0 : wantedY(graph, c, centre);
				if (wanted < Double.MAX_VALUE) y = Math.max(y, snap((int) wanted - h / 2));
				if (c.x() != x || c.y() != y) ops.add(new GraphOp.PutCard(c.at(x, y)));
				centre.put(c.id(), y + h / 2);
				y = snap(y + h + ROW_GAP);
				width = Math.max(width, CardLayout.width(c.type()));
			}
			if (width > 0) x = snap(x + width + COLUMN_GAP);
			if (deepest == 0) x = ACTUATOR_X;
		}
		return ops;
	}

	private static double wantedY(Graph graph, Card c, Map<Integer, Integer> centre) {
		int sum = 0;
		int n = 0;
		for (Wire w : graph.wires()) {
			if (w.to() == c.id() && centre.containsKey(w.from())) {
				sum += centre.get(w.from());
				n++;
			}
		}
		return n == 0 ? Double.MAX_VALUE : (double) sum / n;
	}

	/** Longest chain of logic cards leading here (1 = fed by sensors only); loops count once. */
	private static int depth(Graph graph, Card c, Map<Integer, Integer> known, Set<Integer> path) {
		Integer have = known.get(c.id());
		if (have != null) return have;
		if (!path.add(c.id())) return 0;
		int d = 1;
		for (Wire w : graph.wires()) {
			if (w.to() != c.id()) continue;
			Card from = graph.card(w.from());
			if (from.type().group == CardType.Group.LOGIC) d = Math.max(d, 1 + depth(graph, from, known, path));
		}
		path.remove(c.id());
		known.put(c.id(), d);
		return d;
	}

	public static int snap(int v) {
		return Math.floorDiv(v + CardLayout.GRID / 2, CardLayout.GRID) * CardLayout.GRID;
	}
}
