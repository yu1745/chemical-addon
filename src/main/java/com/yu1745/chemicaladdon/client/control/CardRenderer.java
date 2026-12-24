package com.yu1745.chemicaladdon.client.control;

import java.util.List;

import org.joml.Matrix4f;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.control.ControlPackets;
import com.yu1745.chemicaladdon.control.graph.Card;
import com.yu1745.chemicaladdon.control.graph.CardLayout;
import com.yu1745.chemicaladdon.control.graph.CardType;
import com.yu1745.chemicaladdon.control.graph.Graph;
import com.yu1745.chemicaladdon.control.graph.Pin;
import com.yu1745.chemicaladdon.control.graph.Signal;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Draws cards, pins and wires in canvas units. */
final class CardRenderer {

	static final int TEXT = 0xFFF3E6CF;
	static final int DIM = 0xFFB5A48E;
	static final int GOLD = 0xFFFBDC7D;
	static final int GREEN = 0xFF8FE06A;
	static final int RED = 0xFFFF6A55;
	static final int NUMBER = 0xFF55B8EE;
	static final int BOOL_ON = 0xFFFF5A3C;
	static final int BOOL_OFF = 0xFF8C3A30;
	static final int NO_SIGNAL = 0xFF8D8A86;

	private static final ResourceLocation ICONS = new ResourceLocation(ChemicalAddon.MODID, "textures/gui/controller_icons.png");
	private static final int BODY = 0xFF3A2F29;
	private static final int EDGE = 0xFF150D0A;
	private static final int INSET = 0xFF1C1410;

	private final Font font;

	CardRenderer(Font font) {
		this.font = font;
	}

	static int headerColor(CardType type) {
		return switch (type.group) {
			case SENSOR -> 0xFF35607C;
			case LOGIC -> 0xFF7D602B;
			case ACTUATOR -> 0xFF8E4A2B;
		};
	}

	static int signalColor(Signal type, double v) {
		if (Signal.isNone(v)) return NO_SIGNAL;
		return type == Signal.NUMBER ? NUMBER : Signal.isOn(v) ? BOOL_ON : BOOL_OFF;
	}

	/** What a card shows besides its own settings. */
	record Live(ControlPackets.CardValues own, boolean stopped) {
		double out(int pin) {
			return own == null || pin >= own.outputs().size() ? Signal.NONE : own.outputs().get(pin);
		}

		boolean missing() {
			return own != null && own.missing();
		}
	}

	void card(GuiGraphics g, Graph graph, Card card, int x, int y, Live live, java.util.function.IntToDoubleFunction inputs, String place,
		boolean selected, boolean hovered, CardLayout.Field hot) {
		CardType type = card.type();
		int w = CardLayout.width(type);
		int h = CardLayout.height(graph, card);
		int frame = live.missing() ? RED : selected ? GOLD : hovered ? 0xFFC9A25A : 0xFF6F5638;
		g.fill(x + 2, y + 2, x + w + 2, y + h + 2, 0x60000000);
		g.fill(x - 1, y - 1, x + w + 1, y + h + 1, EDGE);
		g.fill(x, y, x + w, y + h, frame);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, BODY);
		g.fill(x + 1, y + 1, x + w - 1, y + CardLayout.HEADER, live.missing() ? 0xFF7C2D27 : headerColor(type));
		g.fill(x + 1, y + CardLayout.HEADER, x + w - 1, y + CardLayout.HEADER + 1, EDGE);
		icon(g, type, x + 3, y + 1, 0.75f);
		g.drawString(font, clip(ControlText.name(card), w - 20), x + 17, y + 4, TEXT, false);

		int top = CardLayout.top(type);
		if (type.group == CardType.Group.ACTUATOR) {
			String sub = live.missing() ? ControlText.text("missing", place) : place;
			g.drawString(font, clip(sub, w - 8), x + 5, y + CardLayout.HEADER + 3, live.missing() ? RED : DIM, false);
		}
		if (type == CardType.SEQUENCE && live.own() != null && live.own().step() > 0) {
			int row = y + CardLayout.pinY(type, false, live.own().step() - 1);
			g.fill(x + 1, row - 6, x + w - 1, row + 6, 0xFF6A3428);
		}
		int ins = CardLayout.visibleInputs(graph, card);
		for (int i = 0; i < ins; i++) {
			Pin pin = type.inputs.get(i);
			int py = y + CardLayout.pinY(type, true, i);
			boolean wired = graph.wireInto(card.id(), i) != null;
			pin(g, x, py, pin.type(), wired, inputs.applyAsDouble(i));
			String label = type == CardType.COMPARE && wired ? ControlText.value(ControlText.sourceType(graph, card), Signal.NUMBER, inputs.applyAsDouble(i))
				: ControlText.text("pin." + pin.id());
			int room = type == CardType.SEQUENCE ? (i < 2 ? 70 : 30) : type.group == CardType.Group.ACTUATOR ? w / 2 : w - 40;
			g.drawString(font, clip(label, room), x + 7, py - 4, TEXT, false);
		}
		int outs = CardLayout.visibleOutputs(card);
		for (int i = 0; i < outs; i++) {
			Pin pin = type.outputs.get(i);
			int py = y + CardLayout.pinY(type, false, i);
			double v = live.out(i);
			pin(g, x + w, py, pin.type(), true, v);
			String text;
			int color = pin.type() == Signal.NUMBER ? 0xFF9AD8FA : Signal.isOn(v) ? 0xFFFFA08C : DIM;
			if (type == CardType.SEQUENCE) {
				text = ControlText.text("step_n", i + 1);
			} else {
				// a comparison without a reading says so at its input already
				text = type == CardType.COMPARE && Signal.isNone(v) ? ""
					: live.missing() && i == 0 ? ControlText.text("missing_reading") : ControlText.value(type, pin.type(), v);
				if (live.missing() && i == 0) color = RED;
				if (type.isDevice() || type == CardType.REDSTONE_IN) {
					int room = w - 14 - font.width(text) - (type == CardType.INLET ? 40 : 0);
					boolean gauge = type.group == CardType.Group.SENSOR && i == 0;
					String label = clip(gauge ? place : ControlText.text("pin." + pin.id()), room);
					if (type == CardType.INLET) text = label;
					else g.drawString(font, label, x + 5, py - 4, gauge && live.missing() ? RED : DIM, false);
				}
			}
			g.drawString(font, text, x + w - 7 - font.width(text), py - 4, color, false);
		}
		if (type.group == CardType.Group.ACTUATOR && live.own() != null) {
			boolean controlled = live.own().controlled();
			boolean open = live.own().open();
			String word = type == CardType.STIRRER || type == CardType.BURNER ? "state.run" : "state.valve";
			String text = ControlText.text(!controlled ? "state.free" : word + (open ? ".on" : ".off"));
			g.drawString(font, text, x + w - 5 - font.width(text), y + top + 1,
				!controlled ? DIM : open ? GREEN : RED, false);
		}
		for (CardLayout.Field f : CardLayout.fields(card)) field(g, graph, card, f, x, y, live, f.equals(hot));
		decorations(g, card, x, y + top);
	}

	private void decorations(GuiGraphics g, Card card, int x, int y) {
		if (card.type() == CardType.COMPARE) {
			g.drawString(font, card.param(0) == 0 ? "<" : ">", x + 13, y + 2 * CardLayout.ROW + 1, DIM, false);
			g.drawString(font, ControlText.text("on"), x + 71, y + CardLayout.ROW + 1, 0xFFFFA08C, false);
			g.drawString(font, ControlText.text("off"), x + 71, y + 2 * CardLayout.ROW + 1, DIM, false);
		} else if (card.type() == CardType.SEQUENCE) {
			g.drawString(font, ControlText.text("steps"), x + 7, y + (2 + card.param(CardType.SEQ_STEPS)) * CardLayout.ROW + 1, DIM, false);
		}
	}

	private void field(GuiGraphics g, Graph graph, Card card, CardLayout.Field f, int x, int y, Live live, boolean hot) {
		String text;
		int color = GOLD;
		int fx = x + f.x();
		int fy = y + f.y();
		int fh = CardLayout.ROW - 2;
		if (f.kind() == CardLayout.Kind.TRIGGER) {
			boolean busy = live.own() != null && live.own().step() > 0;
			text = busy ? ControlText.text(live.own().paused() ? "sequence.paused" : "sequence.busy", live.own().step()) : ControlText.text("sequence.start");
			color = busy ? (live.own().paused() ? NO_SIGNAL : GREEN) : TEXT;
		} else {
			int v = card.param(f.param());
			text = fieldText(graph, card, f.param(), v);
			if (isWaiting(graph, card, f.param())) color = DIM;
		}
		boolean button = f.kind() != CardLayout.Kind.NUMBER;
		g.fill(fx, fy, fx + f.w(), fy + fh, hot ? 0xFFC9A25A : EDGE);
		g.fill(fx + 1, fy + 1, fx + f.w() - 1, fy + fh - 1, button ? 0xFF5E4A33 : INSET);
		int elapsed = live.own() == null ? 0 : live.own().seconds();
		int seconds = card.type() == CardType.TIMER && f.param() == 1 ? card.param(1)
			: card.type() == CardType.SEQUENCE && live.own() != null && f.param() == CardType.SEQ_SECONDS + live.own().step() - 1
				&& !isWaiting(graph, card, f.param()) ? card.param(f.param()) : 0;
		if (seconds > 0 && elapsed > 0) {
			g.fill(fx + 1, fy + fh - 2, fx + 1 + Math.min(f.w() - 2, (f.w() - 2) * elapsed / seconds), fy + fh - 1, GREEN);
		}
		text = clip(text, f.w() - 2);
		g.drawString(font, text, fx + (f.w() - font.width(text) + 1) / 2, fy + 1, color, false);
	}

	/** A step that ends on a signal does not use its seconds. */
	static boolean isWaiting(Graph graph, Card card, int param) {
		return card.type() == CardType.SEQUENCE && param >= CardType.SEQ_SECONDS
			&& graph.wireInto(card.id(), CardType.SEQ_NEXT + param - CardType.SEQ_SECONDS) != null;
	}

	static String fieldText(Graph graph, Card card, int param, int v) {
		return switch (card.type()) {
			case COMPARE -> param == 0 ? (v == 0 ? "≥" : "≤") : ControlText.number(ControlText.sourceType(graph, card), v);
			case TIMER -> param == 0 ? ControlText.text("timer." + v) : ControlText.text("seconds", v);
			case SEQUENCE -> param == CardType.SEQ_STEPS ? Integer.toString(v)
				: param == CardType.SEQ_LOOP ? ControlText.text(v == 1 ? "sequence.loop" : "sequence.once")
					: ControlText.text(isWaiting(graph, card, param) ? "sequence.signal" : "seconds", v);
			case SWITCH -> ControlText.text(v == 1 ? "on" : "off");
			default -> Integer.toString(v);
		};
	}

	void icon(GuiGraphics g, CardType type, int x, int y, float scale) {
		g.pose().pushPose();
		g.pose().translate(x, y, 0);
		g.pose().scale(scale, scale, 1);
		ItemStack stack = ControlText.icon(type);
		if (stack.isEmpty()) {
			RenderSystem.enableBlend();
			g.blit(ICONS, 0, 0, (type.ordinal() - CardType.COMPARE.ordinal()) * 16, 0, 16, 16, 160, 16);
		} else {
			g.renderItem(stack, 0, 0);
		}
		g.pose().popPose();
	}

	/** Round for numbers, square for on/off; hollow while nothing is connected. */
	void pin(GuiGraphics g, int cx, int cy, Signal type, boolean filled, double value) {
		int color = filled ? signalColor(type, value) : type == Signal.NUMBER ? NUMBER : BOOL_ON;
		if (type == Signal.NUMBER) {
			disc(g, cx, cy, 4, EDGE);
			disc(g, cx, cy, 3, color);
			if (!filled) disc(g, cx, cy, 2, INSET);
		} else {
			g.fill(cx - 4, cy - 4, cx + 4, cy + 4, EDGE);
			g.fill(cx - 3, cy - 3, cx + 3, cy + 3, color);
			if (!filled) g.fill(cx - 2, cy - 2, cx + 2, cy + 2, INSET);
			else if (Signal.isOn(value)) g.fill(cx - 1, cy - 1, cx + 1, cy + 1, 0xFFFFE2B0);
		}
	}

	private static void disc(GuiGraphics g, int cx, int cy, int r, int color) {
		int cut = Math.max(1, r / 2);
		g.fill(cx - r, cy - r + cut, cx + r, cy + r - cut, color);
		g.fill(cx - r + cut, cy - r, cx + r - cut, cy + r, color);
	}

	// ------------------------------------------------------------------ wires

	/** Points of the curve between two pins, as x, y pairs. */
	static float[] curve(float x0, float y0, float x1, float y1) {
		int n = 24;
		float bend = Math.max(16, Math.min(80, Math.abs(x1 - x0) / 2 + (x1 < x0 ? 30 : 0)));
		float[] out = new float[(n + 1) * 2];
		for (int i = 0; i <= n; i++) {
			float t = i / (float) n;
			float u = 1 - t;
			float a = u * u * u;
			float b = 3 * u * u * t;
			float c = 3 * u * t * t;
			float d = t * t * t;
			out[i * 2] = a * x0 + b * (x0 + bend) + c * (x1 - bend) + d * x1;
			out[i * 2 + 1] = a * y0 + b * y0 + c * y1 + d * y1;
		}
		return out;
	}

	void wire(GuiGraphics g, float[] p, int color, boolean active, boolean dashed, boolean highlight, float time) {
		strip(g, p, highlight ? 2.6f : 1.9f, highlight ? 0xFFFFE9B0 : EDGE, false);
		strip(g, p, 1.0f, color, dashed);
		if (!active) return;
		int n = p.length / 2 - 1;
		for (int k = 0; k < 3; k++) { // signal running along the wire
			float at = ((time / 30f + k / 3f) % 1f) * n;
			int i = Math.min(n - 1, (int) at);
			float f = at - i;
			float x = p[i * 2] + (p[i * 2 + 2] - p[i * 2]) * f;
			float y = p[i * 2 + 1] + (p[i * 2 + 3] - p[i * 2 + 1]) * f;
			quad(g, x - 1.5f, y, x + 1.5f, y, 1.5f, 0xFFFFE2B0);
		}
	}

	private static void strip(GuiGraphics g, float[] p, float half, int color, boolean dashed) {
		for (int i = 0; i + 3 < p.length; i += 2) {
			if (!dashed || i / 2 % 2 == 0) quad(g, p[i], p[i + 1], p[i + 2], p[i + 3], half, color);
		}
	}

	private static void quad(GuiGraphics g, float x0, float y0, float x1, float y1, float half, int color) {
		float dx = x1 - x0;
		float dy = y1 - y0;
		float len = (float) Math.sqrt(dx * dx + dy * dy);
		if (len < 1e-3f) return;
		float ex = dx / len * 0.3f; // slight overlap hides the joints
		float ey = dy / len * 0.3f;
		float nx = -dy / len * half;
		float ny = dx / len * half;
		Matrix4f m = g.pose().last().pose();
		VertexConsumer vc = g.bufferSource().getBuffer(RenderType.gui());
		vc.vertex(m, x0 - ex - nx, y0 - ey - ny, 0).color(color).endVertex();
		vc.vertex(m, x0 - ex + nx, y0 - ey + ny, 0).color(color).endVertex();
		vc.vertex(m, x1 + ex + nx, y1 + ey + ny, 0).color(color).endVertex();
		vc.vertex(m, x1 + ex - nx, y1 + ey - ny, 0).color(color).endVertex();
	}

	static double distance(float[] p, double x, double y) {
		double best = Double.MAX_VALUE;
		for (int i = 0; i + 3 < p.length; i += 2) {
			double dx = p[i + 2] - p[i];
			double dy = p[i + 3] - p[i + 1];
			double t = Math.max(0, Math.min(1, ((x - p[i]) * dx + (y - p[i + 1]) * dy) / Math.max(1e-6, dx * dx + dy * dy)));
			best = Math.min(best, Math.hypot(p[i] + t * dx - x, p[i + 1] + t * dy - y));
		}
		return best;
	}

	String clip(String s, int width) {
		if (font.width(s) <= width) return s;
		return font.plainSubstrByWidth(s, Math.max(0, width - font.width("…"))) + "…";
	}

	static List<CardType> palette() {
		return java.util.Arrays.stream(CardType.values()).filter(t -> !t.isDevice()).toList();
	}
}
