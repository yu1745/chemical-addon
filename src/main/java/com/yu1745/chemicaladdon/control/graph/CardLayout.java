package com.yu1745.chemicaladdon.control.graph;

import java.util.ArrayList;
import java.util.List;

/** Size of a card and where its pins and settings sit, in canvas units relative to its top left corner. */
public final class CardLayout {

	public static final int HEADER = 14;
	public static final int SUBTITLE = 10;
	public static final int ROW = 12;
	public static final int GRID = 4;

	public enum Kind { CYCLE, NUMBER, TRIGGER }

	/** A setting drawn on the card. {@code param} is -1 for the start button. */
	public record Field(Kind kind, int param, int x, int y, int w) {
		public boolean contains(double px, double py) {
			return px >= x && px < x + w && py >= y && py < y + ROW - 1;
		}
	}

	private CardLayout() {}

	public static int width(CardType type) {
		return switch (type) {
			case COMPARE, TIMER -> 96;
			case SEQUENCE -> 136;
			case AND, OR, NOT, SWITCH -> 64;
			case LATCH, REDSTONE_IN, REDSTONE_OUT -> 76;
			default -> 100;
		};
	}

	/** First row's top. A gauge names its place in the row of its reading, so a stack of them stays short. */
	public static int top(CardType type) {
		return HEADER + 2 + (type.group == CardType.Group.ACTUATOR ? SUBTITLE : 0);
	}

	public static int height(Graph graph, Card card) {
		return top(card.type()) + rows(graph, card) * ROW + 2;
	}

	private static int rows(Graph graph, Card card) {
		return switch (card.type()) {
			case COMPARE, TIMER -> 3;
			case AND, OR -> visibleInputs(graph, card);
			case SEQUENCE -> 3 + card.param(CardType.SEQ_STEPS);
			default -> Math.max(1, Math.max(card.type().inputs.size(), card.type().outputs.size()));
		};
	}

	/** Gates show one spare input beyond those in use; a sequence shows the steps it has. */
	public static int visibleInputs(Graph graph, Card card) {
		int all = card.type().inputs.size();
		if (card.type() == CardType.SEQUENCE) return CardType.SEQ_NEXT + card.param(CardType.SEQ_STEPS);
		if (card.type() != CardType.AND && card.type() != CardType.OR) return all;
		int used = 0;
		for (int i = 0; i < all; i++) {
			if (graph.wireInto(card.id(), i) != null) used = i + 1;
		}
		return Math.min(all, Math.max(2, used + 1));
	}

	public static int visibleOutputs(Card card) {
		return card.type() == CardType.SEQUENCE ? card.param(CardType.SEQ_STEPS) : card.type().outputs.size();
	}

	/** Centre line of an input or output pin. Inputs sit on the left edge, outputs on the right. */
	public static int pinY(CardType type, boolean input, int pin) {
		int row = type == CardType.SEQUENCE && !input ? pin + CardType.SEQ_NEXT
			: type == CardType.INLET && !input ? pin + 1 // the first row shows whether it is open
			: pin;
		return top(type) + row * ROW + ROW / 2 - 1;
	}

	public static List<Field> fields(Card card) {
		int top = top(card.type());
		int w = width(card.type());
		List<Field> out = new ArrayList<>();
		switch (card.type()) {
			case COMPARE -> {
				out.add(new Field(Kind.CYCLE, 0, 8, top + ROW, 14));
				out.add(new Field(Kind.NUMBER, 1, 24, top + ROW, 44));
				out.add(new Field(Kind.NUMBER, 2, 24, top + 2 * ROW, 44));
			}
			case TIMER -> {
				out.add(new Field(Kind.CYCLE, 0, 8, top + ROW, w - 16));
				out.add(new Field(Kind.NUMBER, 1, 8, top + 2 * ROW, 44));
			}
			case SEQUENCE -> {
				out.add(new Field(Kind.TRIGGER, -1, w - 52, top, 44));
				out.add(new Field(Kind.CYCLE, CardType.SEQ_LOOP, w - 52, top + ROW, 44));
				int steps = card.param(CardType.SEQ_STEPS);
				for (int i = 0; i < steps; i++) {
					out.add(new Field(Kind.NUMBER, CardType.SEQ_SECONDS + i, 38, top + (2 + i) * ROW, 44));
				}
				out.add(new Field(Kind.NUMBER, CardType.SEQ_STEPS, 38, top + (2 + steps) * ROW, 44));
			}
			case SWITCH -> out.add(new Field(Kind.CYCLE, 0, 8, top, 34));
			default -> {}
		}
		return out;
	}
}
