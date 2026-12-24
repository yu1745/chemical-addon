package com.yu1745.chemicaladdon.control.graph;

import java.util.ArrayList;
import java.util.List;

/**
 * One card. {@code cell} is the part's offset from the controller for device
 * cards (null for logic cards and for the pooled burner card).
 */
public record Card(int id, CardType type, int x, int y, String name, Cell cell, List<Integer> params) {

	public static final int MAX_NAME = 24;
	public static final int MAX_COORDINATE = 4000;
	/** A hose may hang 32 blocks above the vessel; everything else is far closer. */
	public static final int MAX_CELL = 48;

	/** Offset from the controller, in world axes. */
	public record Cell(int x, int y, int z) {}

	public Card {
		params = List.copyOf(params);
	}

	public static Card create(int id, CardType type, int x, int y) {
		return create(id, type, x, y, null);
	}

	public static Card create(int id, CardType type, int x, int y, Cell cell) {
		return new Card(id, type, x, y, "", cell, type.params.stream().map(CardType.Param::fallback).toList());
	}

	public int param(int index) {
		return params.get(index);
	}

	public Card at(int nx, int ny) {
		return new Card(id, type, clamp(nx), clamp(ny), name, cell, params);
	}

	public Card named(String newName) {
		return new Card(id, type, x, y, newName, cell, params);
	}

	public Card withId(int newId) {
		return new Card(newId, type, x, y, name, cell, params);
	}

	public Card withCell(Cell newCell) {
		return new Card(id, type, x, y, name, newCell, params);
	}

	/** Set one parameter, clamped; a comparison keeps its release value on the right side of its trigger. */
	public Card with(int index, int value) {
		CardType.Param spec = type.params.get(index);
		List<Integer> next = new ArrayList<>(params);
		int clamped = Math.max(spec.min(), Math.min(spec.max(), value));
		next.set(index, clamped);
		if (type == CardType.COMPARE) {
			boolean below = next.get(0) == 1;
			int on = next.get(1);
			int off = next.get(2);
			if (index == 0 && value != params.get(0)) {
				next.set(2, 2 * on - off); // mirror the dead band when the direction flips
				off = next.get(2);
			}
			if (below ? off < on : off > on) {
				next.set(index == 2 ? 1 : 2, index == 2 ? off : on);
			}
			next.set(2, Math.max(spec(2).min(), Math.min(spec(2).max(), next.get(2))));
		}
		return new Card(id, type, x, y, name, cell, next);
	}

	private CardType.Param spec(int i) {
		return type.params.get(i);
	}

	private static int clamp(int v) {
		return Math.max(-MAX_COORDINATE, Math.min(MAX_COORDINATE, v));
	}

	/** Not {@code Math.abs}: that leaves Integer.MIN_VALUE negative. */
	private static boolean beyond(int v, int limit) {
		return v > limit || v < -limit;
	}

	/** Whether every field is within its limits (cards arrive from clients, saves and clipboards). */
	boolean isSane() {
		if (type == null || name == null || name.length() > MAX_NAME || beyond(x, MAX_COORDINATE)
			|| beyond(y, MAX_COORDINATE) || params.size() != type.params.size() || id <= 0) {
			return false;
		}
		for (int i = 0; i < name.length(); i++) {
			char c = name.charAt(i);
			if (c < ' ' || c == '\u00a7' || c == 127) return false;
		}
		boolean wantsCell = type.isDevice() && type != CardType.BURNER;
		if (wantsCell != (cell != null)) return false;
		if (cell != null && (beyond(cell.x(), MAX_CELL) || beyond(cell.y(), MAX_CELL) || beyond(cell.z(), MAX_CELL))) {
			return false;
		}
		for (int i = 0; i < params.size(); i++) {
			CardType.Param p = type.params.get(i);
			if (params.get(i) < p.min() || params.get(i) > p.max()) return false;
		}
		return type != CardType.COMPARE || (param(0) == 1 ? param(2) >= param(1) : param(2) <= param(1));
	}
}
