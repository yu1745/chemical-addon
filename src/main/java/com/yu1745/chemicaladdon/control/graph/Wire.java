package com.yu1745.chemicaladdon.control.graph;

/** From output {@code out} of card {@code from} to input {@code in} of card {@code to}. */
public record Wire(int from, int out, int to, int in) {
	Input target() {
		return new Input(to, in);
	}

	/** An input pin; at most one wire ends here. */
	public record Input(int card, int pin) {}
}
