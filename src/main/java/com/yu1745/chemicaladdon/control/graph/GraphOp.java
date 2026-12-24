package com.yu1745.chemicaladdon.control.graph;

/** An elementary edit. Everything the editor does is a group of these, applied as a whole or not at all. */
public sealed interface GraphOp {

	/** Add the card, or replace the one with the same id (move, rename, set a value). */
	record PutCard(Card card) implements GraphOp {}

	/** Remove the card and every wire at it. */
	record RemoveCard(int id) implements GraphOp {}

	/** Connect; a wire already at that input is replaced. */
	record Connect(Wire wire) implements GraphOp {}

	record Disconnect(int card, int pin) implements GraphOp {}
}
