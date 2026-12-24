package com.yu1745.chemicaladdon.control.graph;

/** One connection point of a card; {@code id} names it in the lang files. */
public record Pin(String id, Signal type) {
	static Pin number(String id) {
		return new Pin(id, Signal.NUMBER);
	}

	static Pin bool(String id) {
		return new Pin(id, Signal.BOOL);
	}
}
