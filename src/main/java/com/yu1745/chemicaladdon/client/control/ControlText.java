package com.yu1745.chemicaladdon.client.control;

import com.simibubi.create.AllBlocks;
import com.yu1745.chemicaladdon.control.graph.Card;
import com.yu1745.chemicaladdon.control.graph.CardType;
import com.yu1745.chemicaladdon.control.graph.Graph;
import com.yu1745.chemicaladdon.control.graph.Signal;
import com.yu1745.chemicaladdon.control.graph.Wire;
import com.yu1745.chemicaladdon.vessel.VesselBlockEntity;

import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;

/** Names, units and positions as the editor words them. */
final class ControlText {

	private ControlText() {}

	static MutableComponent tr(String key, Object... args) {
		return Component.translatable("control.chemicaladdon." + key, args);
	}

	static String text(String key, Object... args) {
		return tr(key, args).getString();
	}

	static String name(Card card) {
		return card.name().isEmpty() ? text("card." + card.type().key()) : card.name();
	}

	/** The output feeding this input, as {card type, pin}; follows nothing further. */
	static CardType sourceType(Graph graph, Card card) {
		Wire w = graph.wireInto(card.id(), 0);
		Card from = w == null ? null : graph.card(w.from());
		return from == null ? null : from.type();
	}

	static String number(CardType source, int v) {
		if (source == null) return Integer.toString(v);
		return switch (source) {
			case THERMOMETER -> v + " °C";
			case PRESSURE -> v + " kPa";
			case PH -> "pH " + v;
			case BAUME -> v + " °Bé";
			case LEVEL -> v + " %";
			default -> Integer.toString(v);
		};
	}

	static String value(CardType source, Signal type, double v) {
		if (Signal.isNone(v)) return text("none");
		if (type == Signal.BOOL) return text(Signal.isOn(v) ? "on" : "off");
		if (source == CardType.TURBIDITY) {
			return Component.translatable("goggles.chemicaladdon.turbidity_bin_" + Math.max(0, Math.min(3, (int) v))).getString();
		}
		return number(source, (int) Math.round(v));
	}

	/** Trigger and release values that suit the gauge a fresh comparison is wired to. */
	static Card suited(Card compare, CardType source) {
		if (!compare.params().equals(Card.create(1, CardType.COMPARE, 0, 0).params())) return compare; // the player set it already
		int[] v = switch (source) {
			case PRESSURE -> new int[] { 100, 80 };
			case PH -> new int[] { 7, 7 };
			case BAUME -> new int[] { 24, 23 };
			case LEVEL -> new int[] { 80, 70 };
			case TURBIDITY, REDSTONE_IN -> new int[] { 1, 1 };
			default -> new int[] { 80, 75 };
		};
		return compare.with(1, v[0]).with(2, v[1]);
	}

	/**
	 * Where a part sits, seen by someone facing the controller: side, layer from
	 * the bottom, column from the left.
	 */
	static String place(VesselBlockEntity vessel, Card card) {
		if (card.type() == CardType.BURNER) return text("place.below");
		if (card.cell() == null || vessel == null || vessel.getInward() == null) return "";
		if (card.type() == CardType.HOSE) return text("place.above");
		Direction in = vessel.getInward();
		Direction right = in.getClockWise();
		Card.Cell c = card.cell();
		int depth = c.x() * in.getStepX() + c.z() * in.getStepZ();
		int across = c.x() * right.getStepX() + c.z() * right.getStepZ();
		int w = vessel.getSize();
		// the shell counts "s" along east or north, whichever fits; its even-size offset follows that axis
		Direction side = in.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
		int half = (w - 1) / 2;
		int first = side == right ? -half : -(w - 1 - half);
		int column = across - first; // 0..w-1 across the vessel, -1 or w for things mounted outside
		int layer = c.y() + vessel.getRingLayer() + 1;
		if (layer <= 0) return text("place.floor", depth + 1, column + 1);
		if (layer > vessel.getHeight()) return text("place.roof", depth + 1, column + 1);
		if (depth <= 0) return text("place.front", layer, column + 1);
		if (depth >= w - 1) return text("place.back", layer, w - column);
		return column <= 0 ? text("place.left", layer, w - depth) : text("place.right", layer, depth + 1);
	}

	static ItemStack icon(CardType type) {
		return switch (type) {
			case THERMOMETER -> com.yu1745.chemicaladdon.registry.AllBlocks.THERMOMETER_PANEL.asStack();
			case PRESSURE -> com.yu1745.chemicaladdon.registry.AllBlocks.PRESSURE_GAUGE_PANEL.asStack();
			case PH -> com.yu1745.chemicaladdon.registry.AllBlocks.PH_GAUGE_PANEL.asStack();
			case BAUME -> com.yu1745.chemicaladdon.registry.AllBlocks.BAUME_GAUGE_PANEL.asStack();
			case LEVEL -> com.yu1745.chemicaladdon.registry.AllBlocks.LIQUID_LEVEL_GAUGE_PANEL.asStack();
			case TURBIDITY -> com.yu1745.chemicaladdon.registry.AllBlocks.TURBIDITY_GAUGE_PANEL.asStack();
			case CATALYST -> com.yu1745.chemicaladdon.registry.AllBlocks.CATALYST_TRAY.asStack();
			case DECANT_PORT -> com.yu1745.chemicaladdon.registry.AllBlocks.DECANT_PORT.asStack();
			case GAS -> com.yu1745.chemicaladdon.registry.AllBlocks.GAS_DISTRIBUTOR.asStack();
			case INLET -> com.yu1745.chemicaladdon.registry.AllBlocks.METERING_INLET.asStack();
			case STIRRER -> com.yu1745.chemicaladdon.registry.AllBlocks.STIRRING_HEAD.asStack();
			case PORT -> AllBlocks.FLUID_PIPE.asStack();
			case HOSE -> AllBlocks.HOSE_PULLEY.asStack();
			case BURNER -> AllBlocks.BLAZE_BURNER.asStack();
			default -> ItemStack.EMPTY;
		};
	}
}
