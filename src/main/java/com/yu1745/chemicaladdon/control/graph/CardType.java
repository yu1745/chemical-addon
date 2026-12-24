package com.yu1745.chemicaladdon.control.graph;

import static com.yu1745.chemicaladdon.control.graph.Pin.bool;
import static com.yu1745.chemicaladdon.control.graph.Pin.number;

import java.util.List;
import java.util.Locale;

/**
 * Every kind of card. Append only: the ordinal goes over the network, the name
 * into saves.
 */
public enum CardType {
	THERMOMETER(Group.SENSOR, in(), out(number("temperature"))),
	PRESSURE(Group.SENSOR, in(), out(number("pressure"))),
	PH(Group.SENSOR, in(), out(number("ph"))),
	BAUME(Group.SENSOR, in(), out(number("baume"))),
	LEVEL(Group.SENSOR, in(), out(number("level"))),
	TURBIDITY(Group.SENSOR, in(), out(number("turbidity"), bool("clear"))),
	CATALYST(Group.SENSOR, in(), out(bool("loaded"))),

	PORT(Group.ACTUATOR, in(bool("open")), out()),
	DECANT_PORT(Group.ACTUATOR, in(bool("open")), out()),
	HOSE(Group.ACTUATOR, in(bool("open")), out()),
	GAS(Group.ACTUATOR, in(bool("open")), out()),
	INLET(Group.ACTUATOR, in(bool("open"), bool("clear_dose")), out(bool("dosed"))),
	STIRRER(Group.ACTUATOR, in(bool("run")), out()),
	BURNER(Group.ACTUATOR, in(bool("heat")), out()),

	COMPARE(Group.LOGIC, in(number("value")), out(bool("result")),
		new Param("mode", 0, 1, 0), new Param("on", -100, 9999, 80), new Param("off", -100, 9999, 75)),
	AND(Group.LOGIC, gates(), out(bool("result"))),
	OR(Group.LOGIC, gates(), out(bool("result"))),
	NOT(Group.LOGIC, in(bool("in")), out(bool("result"))),
	LATCH(Group.LOGIC, in(bool("set"), bool("reset")), out(bool("result"))),
	TIMER(Group.LOGIC, in(bool("in")), out(bool("result")),
		new Param("timer_mode", 0, 2, 0), new Param("seconds", 1, 3600, 10)),
	SEQUENCE(Group.LOGIC,
		in(bool("start"), bool("reset"), bool("next"), bool("next"), bool("next"), bool("next"), bool("next"), bool("next")),
		out(bool("step"), bool("step"), bool("step"), bool("step"), bool("step"), bool("step")),
		new Param("steps", 2, 6, 3), new Param("loop", 0, 1, 0),
		new Param("seconds", 1, 3600, 10), new Param("seconds", 1, 3600, 30), new Param("seconds", 1, 3600, 10),
		new Param("seconds", 1, 3600, 10), new Param("seconds", 1, 3600, 10), new Param("seconds", 1, 3600, 10)),
	SWITCH(Group.LOGIC, in(), out(bool("result")), new Param("switch", 0, 1, 0)),
	REDSTONE_IN(Group.LOGIC, in(), out(bool("powered"), number("strength"))),
	REDSTONE_OUT(Group.LOGIC, in(bool("emit")), out());

	public enum Group { SENSOR, LOGIC, ACTUATOR }

	/** An integer setting on the card. */
	public record Param(String id, int min, int max, int fallback) {}

	public static final int SEQ_START = 0;
	public static final int SEQ_RESET = 1;
	public static final int SEQ_NEXT = 2;
	public static final int SEQ_STEPS = 0;
	public static final int SEQ_LOOP = 1;
	public static final int SEQ_SECONDS = 2;

	private static final CardType[] VALUES = values();

	public final Group group;
	public final List<Pin> inputs;
	public final List<Pin> outputs;
	public final List<Param> params;

	CardType(Group group, List<Pin> inputs, List<Pin> outputs, Param... params) {
		this.group = group;
		this.inputs = inputs;
		this.outputs = outputs;
		this.params = List.of(params);
	}

	private static List<Pin> in(Pin... pins) {
		return List.of(pins);
	}

	private static List<Pin> out(Pin... pins) {
		return List.of(pins);
	}

	private static List<Pin> gates() {
		return List.of(bool("in"), bool("in"), bool("in"), bool("in"), bool("in"), bool("in"));
	}

	/** Cards that stand for a part of the vessel; only the server creates them. */
	public boolean isDevice() {
		return group != Group.LOGIC;
	}

	/**
	 * Outputs come from the state left by the previous evaluation, so a loop
	 * through such a card is well defined.
	 */
	public boolean hasMemory() {
		return this == LATCH || this == TIMER || this == SEQUENCE;
	}

	public String key() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static CardType byOrdinal(int i) {
		return i >= 0 && i < VALUES.length ? VALUES[i] : null;
	}

	public static CardType byKey(String key) {
		for (CardType t : VALUES) {
			if (t.key().equals(key)) return t;
		}
		return null;
	}
}
