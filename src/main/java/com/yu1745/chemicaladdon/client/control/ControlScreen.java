package com.yu1745.chemicaladdon.client.control;

import static com.yu1745.chemicaladdon.client.control.ControlText.text;
import static com.yu1745.chemicaladdon.client.control.ControlText.tr;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.systems.RenderSystem;
import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.yu1745.chemicaladdon.control.ControlPackets;
import com.yu1745.chemicaladdon.control.graph.AutoLayout;
import com.yu1745.chemicaladdon.control.graph.Card;
import com.yu1745.chemicaladdon.control.graph.CardLayout;
import com.yu1745.chemicaladdon.control.graph.CardType;
import com.yu1745.chemicaladdon.control.graph.Graph;
import com.yu1745.chemicaladdon.control.graph.GraphOp;
import com.yu1745.chemicaladdon.control.graph.Pin;
import com.yu1745.chemicaladdon.control.graph.Reject;
import com.yu1745.chemicaladdon.control.graph.Signal;
import com.yu1745.chemicaladdon.control.graph.Template;
import com.yu1745.chemicaladdon.control.graph.Wire;
import com.yu1745.chemicaladdon.vessel.VesselBlockEntity;

import net.createmod.catnip.gui.AbstractSimiScreen;
import net.createmod.catnip.gui.ScreenOpener;
import net.createmod.catnip.gui.UIRenderHelper;
import net.createmod.catnip.outliner.Outliner;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;

/**
 * The wiring editor of a vessel controller. It edits its own copy of the graph
 * at once and sends the same edits to the server, whose copy is the real one:
 * whatever comes back replaces this one as soon as no edit is under way.
 */
public class ControlScreen extends AbstractSimiScreen {

	private static final int MARGIN = 6;
	private static final int BAR = 22;
	private static final int HINT = 13;
	private static final int PIN_RADIUS = 7;
	private static final int UNDO_LIMIT = 100;

	private enum Drag { NONE, PAN, MOVE, BOX, WIRE, PALETTE }

	private record Step(List<GraphOp> redo, List<GraphOp> undo) {}

	private record PinRef(int card, boolean input, int pin) {}

	private record MenuEntry(Component label, CardType icon, Runnable action) {}

	private final BlockPos pos;
	private Graph graph;
	private Map<Integer, ControlPackets.CardValues> values = Map.of();
	private boolean running = true;
	private boolean faulted;
	private boolean assembled = true;

	private int lastSent;
	private final Deque<Step> undo = new ArrayDeque<>();
	private final Deque<Step> redo = new ArrayDeque<>();
	private String mergeKey = "";
	private long mergeTime;

	private double panX;
	private double panY;
	/** Zoom in screen pixels per canvas unit; whole numbers keep the font sharp. */
	private int pixels;
	private boolean viewSet;
	private int areaX, areaY, areaW, areaH;
	private int paletteColumns, paletteRow, paletteWidth;
	private boolean paletteLabels;

	private final Set<Integer> selected = new LinkedHashSet<>();
	private Drag drag = Drag.NONE;
	private double dragX, dragY; // where the drag began (canvas units; screen units for PAN)
	private boolean dragged;
	private PinRef wireStart;
	private Wire detached;
	private CardType newCard;

	private CardRenderer cards;
	private IconButton runButton, undoButton, redoButton;
	private EditBox editor;
	private int editCard;
	private int editParam; // -1 = the name
	private List<MenuEntry> menu;
	private int menuX, menuY, menuW;
	private boolean help;
	private boolean peek;
	private Component message;
	private long messageUntil;
	private long lastClick;
	private int lastClickCard;

	public ControlScreen(BlockPos pos, Graph graph) {
		super(tr("title"));
		this.pos = pos;
		this.graph = graph;
	}

	// ---------------------------------------------------------------- network

	public static void receive(ControlPackets.GraphSync m) {
		if (Minecraft.getInstance().screen instanceof ControlScreen s && s.pos.equals(m.pos())) {
			s.onGraph(m);
		} else if (m.open()) {
			ScreenOpener.open(new ControlScreen(m.pos(), m.graph()));
		}
	}

	/** The first readings can arrive before the screen they are for is shown. */
	private static ControlPackets.Values early;

	public static void receive(ControlPackets.Values m) {
		if (Minecraft.getInstance().screen instanceof ControlScreen s && s.pos.equals(m.pos())) s.onValues(m);
		else early = m;
	}

	private void onValues(ControlPackets.Values m) {
		Map<Integer, ControlPackets.CardValues> next = new HashMap<>();
		m.cards().forEach(v -> next.put(v.id(), v));
		values = next;
		running = m.running();
		faulted = m.faulted();
		assembled = m.assembled();
		updateButtons();
	}

	private void onGraph(ControlPackets.GraphSync m) {
		if (m.lastEdit() < lastSent) return; // older than what this screen already shows
		graph = m.graph();
		selected.removeIf(id -> graph.card(id) == null);
		if (m.reject() != null) {
			say(tr("refused", tr("reject." + m.reject().key())).withStyle(ChatFormatting.RED));
			undo.clear();
			redo.clear();
		}
		updateButtons();
	}

	/** Apply edits here and on the server. Returns false when they are not allowed. */
	private boolean perform(List<GraphOp> ops) {
		if (ops.isEmpty()) return true;
		Reject r = graph.applyAll(ops);
		if (r != null) {
			say(tr("reject." + r.key()).withStyle(ChatFormatting.RED));
			return false;
		}
		ControlPackets.toServer(new ControlPackets.Edit(pos, ++lastSent, ops));
		selected.removeIf(id -> graph.card(id) == null);
		return true;
	}

	private boolean commit(List<GraphOp> ops) {
		return commit(ops, "");
	}

	/** Edits with the same non-empty {@code key} in quick succession are undone together. */
	private boolean commit(List<GraphOp> ops, String key) {
		if (ops.isEmpty()) return true;
		List<GraphOp> inverse = inverse(graph, ops);
		if (!perform(ops)) return false;
		long now = Util.getMillis();
		if (!key.isEmpty() && key.equals(mergeKey) && now - mergeTime < 1000 && !undo.isEmpty()) {
			undo.push(new Step(ops, undo.pop().undo()));
		} else {
			undo.push(new Step(ops, inverse));
			while (undo.size() > UNDO_LIMIT) undo.removeLast();
		}
		mergeKey = key;
		mergeTime = now;
		redo.clear();
		updateButtons();
		return true;
	}

	private static List<GraphOp> inverse(Graph before, List<GraphOp> ops) {
		Graph g = before.copy();
		List<List<GraphOp>> groups = new ArrayList<>();
		for (GraphOp op : ops) {
			List<GraphOp> back = new ArrayList<>();
			if (op instanceof GraphOp.PutCard put) {
				Card old = g.card(put.card().id());
				back.add(old == null ? new GraphOp.RemoveCard(put.card().id()) : new GraphOp.PutCard(old));
			} else if (op instanceof GraphOp.RemoveCard remove && g.card(remove.id()) != null) {
				back.add(new GraphOp.PutCard(g.card(remove.id())));
				g.wires().stream().filter(w -> w.from() == remove.id() || w.to() == remove.id())
					.forEach(w -> back.add(new GraphOp.Connect(w)));
			} else if (op instanceof GraphOp.Connect c) {
				Wire old = g.wireInto(c.wire().to(), c.wire().in());
				back.add(old == null ? new GraphOp.Disconnect(c.wire().to(), c.wire().in()) : new GraphOp.Connect(old));
			} else if (op instanceof GraphOp.Disconnect c && g.wireInto(c.card(), c.pin()) != null) {
				back.add(new GraphOp.Connect(g.wireInto(c.card(), c.pin())));
			}
			g.apply(op);
			groups.add(back);
		}
		Collections.reverse(groups);
		return groups.stream().flatMap(List::stream).toList();
	}

	private void undo() {
		if (undo.isEmpty()) return;
		Step s = undo.pop();
		if (perform(s.undo())) redo.push(s);
		mergeKey = "";
		updateButtons();
	}

	private void redo() {
		if (redo.isEmpty()) return;
		Step s = redo.pop();
		if (perform(s.redo())) undo.push(s);
		mergeKey = "";
		updateButtons();
	}

	private void say(Component c) {
		message = c;
		messageUntil = Util.getMillis() + 5000;
	}

	// ----------------------------------------------------------------- layout

	@Override
	protected void init() {
		setWindowSize(width, height);
		super.init();
		if (early != null && early.pos().equals(pos)) onValues(early);
		early = null;
		clearWidgets();
		closeEditor(false);
		menu = null;
		cards = new CardRenderer(font);
		areaY = BAR + 4;
		areaH = height - areaY - HINT - 4;
		int count = CardRenderer.palette().size();
		paletteLabels = width >= 520;
		paletteColumns = !paletteLabels && areaH < count * 17 ? 2 : 1;
		paletteRow = Math.max(12, Math.min(20, areaH * paletteColumns / count));
		paletteWidth = paletteLabels ? 76 : 20 * paletteColumns;
		areaX = MARGIN + paletteWidth + 5;
		areaW = width - areaX - MARGIN;

		int x = width - MARGIN - 18;
		button(x, AllIcons.I_CONFIRM, "close", this::onClose);
		x -= 22;
		button(x, AllIcons.I_VIEW_SCHEDULE, "help", () -> help = !help);
		x -= 18;
		int tx = x;
		button(x, AllIcons.I_SCHEMATIC, "templates", () -> openTemplates(tx));
		x -= 22;
		button(x, AllIcons.I_TARGET, "fit", this::fitView);
		x -= 18;
		button(x, AllIcons.I_FLATTEN, "arrange", this::arrange);
		x -= 22;
		redoButton = button(x, AllIcons.I_CONFIG_NEXT, "redo", this::redo);
		x -= 18;
		undoButton = button(x, AllIcons.I_CONFIG_PREV, "undo", this::undo);
		x -= 22;
		runButton = button(x, AllIcons.I_STOP, "stop",
			() -> ControlPackets.toServer(new ControlPackets.Action(pos, running ? ControlPackets.Command.STOP : ControlPackets.Command.RUN, 0)));
		updateButtons();
		if (!viewSet) {
			viewSet = true;
			fitView(READABLE);
		} else {
			pixels = Math.max(1, Math.min(maxPixels(), pixels));
		}
	}

	private IconButton button(int x, AllIcons icon, String key, Runnable action) {
		IconButton b = new IconButton(x, 3, icon);
		b.withCallback(action);
		tip(b, key);
		addRenderableWidget(b);
		return b;
	}

	private static void tip(IconButton b, String key) {
		b.getToolTip().clear();
		b.getToolTip().add(tr("button." + key));
		b.getToolTip().add(tr("button." + key + ".tip").withStyle(ChatFormatting.GRAY));
	}

	private void updateButtons() {
		if (runButton == null) return;
		runButton.setIcon(running ? AllIcons.I_STOP : AllIcons.I_PLAY);
		tip(runButton, running ? "stop" : "run");
		undoButton.setActive(!undo.isEmpty());
		redoButton.setActive(!redo.isEmpty());
	}

	private int guiScale() {
		return Math.max(1, (int) minecraft.getWindow().getGuiScale());
	}

	private int maxPixels() {
		return Math.max(2, guiScale() * 2);
	}

	private static final int READABLE = 2;

	private double zoom() {
		return pixels / (double) guiScale();
	}

	private double toCanvasX(double x) {
		return (x - areaX) / zoom() + panX;
	}

	private double toCanvasY(double y) {
		return (y - areaY) / zoom() + panY;
	}

	private int toScreenX(double x) {
		return (int) Math.round((x - panX) * zoom()) + areaX;
	}

	private int toScreenY(double y) {
		return (int) Math.round((y - panY) * zoom()) + areaY;
	}

	private boolean inArea(double x, double y) {
		return x >= areaX && x < areaX + areaW && y >= areaY && y < areaY + areaH;
	}

	private void fitView() {
		fitView(1);
	}

	/**
	 * Largest sharp zoom, up to the size of the other GUI text (or readable, if that is not), at which everything is in view, but not
	 * below {@code least}: at one pixel per unit Chinese text cannot be read, so
	 * only an explicit request goes that far. What does not fit is cut off at the
	 * bottom and right.
	 */
	private void fitView(int least) {
		int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE;
		for (Card c : graph.cards()) {
			x0 = Math.min(x0, c.x());
			y0 = Math.min(y0, c.y());
			x1 = Math.max(x1, c.x() + CardLayout.width(c.type()));
			y1 = Math.max(y1, c.y() + CardLayout.height(graph, c));
		}
		pixels = Math.max(READABLE, guiScale());
		if (x0 > x1) {
			panX = panY = -10;
			return;
		}
		while (pixels > least && ((x1 - x0 + 16) * zoom() > areaW || (y1 - y0 + 12) * zoom() > areaH)) pixels--;
		panX = Math.min(x0 - 8, (x0 + x1) / 2.0 - areaW / zoom() / 2);
		panY = Math.min(y0 - 6, (y0 + y1) / 2.0 - areaH / zoom() / 2);
		if ((x1 - x0 + 16) * zoom() > areaW) panX = x0 - 8;
		if ((y1 - y0 + 12) * zoom() > areaH) panY = y0 - 6;
	}

	private void arrange() {
		commit(AutoLayout.arrange(graph));
		fitView(READABLE);
	}

	// ------------------------------------------------------------------ parts

	private VesselBlockEntity vessel() {
		return minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof VesselBlockEntity v ? v : null;
	}

	private int freshId() {
		return graph.freeId(1 + (int) (Math.random() * 1_000_000_000));
	}

	private List<Card> drawOrder() {
		List<Card> order = new ArrayList<>(graph.cards());
		order.sort(java.util.Comparator.comparing((Card c) -> selected.contains(c.id())));
		return order;
	}

	private int shownX(Card c) {
		return drag == Drag.MOVE && dragged && selected.contains(c.id()) ? AutoLayout.snap(c.x() + (int) (toCanvasX(mouseX) - dragX)) : c.x();
	}

	private int shownY(Card c) {
		return drag == Drag.MOVE && dragged && selected.contains(c.id()) ? AutoLayout.snap(c.y() + (int) (toCanvasY(mouseY) - dragY)) : c.y();
	}

	private Card cardAt(double cx, double cy) {
		List<Card> order = drawOrder();
		for (int i = order.size() - 1; i >= 0; i--) {
			Card c = order.get(i);
			if (cx >= c.x() - 2 && cx < c.x() + CardLayout.width(c.type()) + 2 && cy >= c.y() && cy < c.y() + CardLayout.height(graph, c)) return c;
		}
		return null;
	}

	private PinRef pinAt(double cx, double cy) {
		List<Card> order = drawOrder();
		for (int i = order.size() - 1; i >= 0; i--) {
			Card c = order.get(i);
			PinRef best = null;
			double bestD = PIN_RADIUS;
			int ins = CardLayout.visibleInputs(graph, c);
			for (int p = 0; p < ins + CardLayout.visibleOutputs(c); p++) {
				boolean input = p < ins;
				int pin = input ? p : p - ins;
				double d = Math.hypot(cx - pinX(c, input), cy - (c.y() + CardLayout.pinY(c.type(), input, pin)));
				if (d < bestD) {
					bestD = d;
					best = new PinRef(c.id(), input, pin);
				}
			}
			if (best != null) return best;
			if (cx >= c.x() && cx < c.x() + CardLayout.width(c.type()) && cy >= c.y() && cy < c.y() + CardLayout.height(graph, c)) return null;
		}
		return null;
	}

	private static int pinX(Card c, boolean input) {
		return input ? c.x() : c.x() + CardLayout.width(c.type());
	}

	private static Pin pin(Card c, PinRef p) {
		return (p.input() ? c.type().inputs : c.type().outputs).get(p.pin());
	}

	private CardLayout.Field fieldAt(Card c, double cx, double cy) {
		if (c == null) return null;
		for (CardLayout.Field f : CardLayout.fields(c)) {
			if (f.contains(cx - c.x(), cy - c.y()) && !(f.param() >= 0 && CardRenderer.isWaiting(graph, c, f.param()))) return f;
		}
		return null;
	}

	private double output(Wire w) {
		ControlPackets.CardValues v = values.get(w.from());
		return v == null || w.out() >= v.outputs().size() ? Signal.NONE : v.outputs().get(w.out());
	}

	private float[] curveOf(Wire w) {
		Card a = graph.card(w.from());
		Card b = graph.card(w.to());
		return CardRenderer.curve(shownX(a) + CardLayout.width(a.type()), shownY(a) + CardLayout.pinY(a.type(), false, w.out()),
			shownX(b), shownY(b) + CardLayout.pinY(b.type(), true, w.in()));
	}

	private Wire wireAt(double cx, double cy) {
		Wire best = null;
		double bestD = 4;
		for (Wire w : graph.wires()) {
			double d = CardRenderer.distance(curveOf(w), cx, cy);
			if (d < bestD) {
				bestD = d;
				best = w;
			}
		}
		return best;
	}

	// ---------------------------------------------------------------- wiring

	/** What a wire being dragged would do if dropped here. */
	private record Target(Wire wire, Reject reject) {}

	private Graph graphWithoutDetached() {
		if (detached == null) return graph;
		Graph g = graph.copy();
		g.apply(new GraphOp.Disconnect(detached.to(), detached.in()));
		return g;
	}

	private Wire join(PinRef other) {
		return wireStart.input() ? new Wire(other.card(), other.pin(), wireStart.card(), wireStart.pin())
			: new Wire(wireStart.card(), wireStart.pin(), other.card(), other.pin());
	}

	/** The pin under the mouse, else the first pin of the card under the mouse that takes this wire. */
	private Target target(double cx, double cy) {
		Graph g = graphWithoutDetached();
		PinRef at = pinAt(cx, cy);
		if (at != null && at.input() != wireStart.input()) return new Target(join(at), g.checkWire(join(at)));
		Card c = cardAt(cx, cy);
		if (c == null || c.id() == wireStart.card()) return null;
		Reject why = null;
		Target taken = null;
		int n = wireStart.input() ? CardLayout.visibleOutputs(c) : CardLayout.visibleInputs(g, c);
		for (int i = 0; i < n; i++) {
			Wire w = join(new PinRef(c.id(), !wireStart.input(), i));
			Reject r = g.checkWire(w);
			if (r == null) {
				if (g.wireInto(w.to(), w.in()) == null || wireStart.input()) return new Target(w, null);
				if (taken == null) taken = new Target(w, null);
			} else {
				why = r;
			}
		}
		return taken != null ? taken : new Target(null, why == null ? Reject.NO_SUCH_PIN : why);
	}

	private void dropWire(double cx, double cy, int sx, int sy) {
		Target t = target(cx, cy);
		if (t != null && t.reject() != null) {
			say(tr("reject." + t.reject().key()).withStyle(ChatFormatting.RED));
			return; // a wire picked up and dropped on a wrong pin stays where it was
		}
		List<GraphOp> ops = new ArrayList<>();
		if (detached != null && (t == null || !t.wire().equals(detached))) ops.add(new GraphOp.Disconnect(detached.to(), detached.in()));
		if (t != null && !t.wire().equals(detached)) {
			Card to = graph.card(t.wire().to());
			if (to.type() == CardType.COMPARE) {
				Card suited = ControlText.suited(to, graph.card(t.wire().from()).type());
				if (!suited.equals(to)) ops.add(new GraphOp.PutCard(suited));
			}
			ops.add(new GraphOp.Connect(t.wire()));
		}
		if (t == null && detached == null && inArea(sx, sy)) {
			quickAdd(cx, cy, sx, sy);
			return;
		}
		if (commit(ops) && !ops.isEmpty()) click(1.4f);
	}

	/** Dropped on nothing: offer the logic cards this wire fits. */
	private void quickAdd(double cx, double cy, int sx, int sy) {
		PinRef start = wireStart;
		Signal type = pin(graph.card(start.card()), start).type();
		List<MenuEntry> entries = new ArrayList<>();
		for (CardType t : CardRenderer.palette()) {
			List<Pin> pins = start.input() ? t.outputs : t.inputs;
			int found = -1;
			for (int i = 0; i < pins.size() && found < 0; i++) {
				if (pins.get(i).type() == type) found = i;
			}
			if (found < 0) continue;
			int pin = found;
			entries.add(new MenuEntry(tr("card." + t.key()), t, () -> {
				Card c = Card.create(freshId(), t, 0, 0);
				c = c.at(AutoLayout.snap((int) cx - (start.input() ? CardLayout.width(t) : 0)),
					AutoLayout.snap((int) cy - CardLayout.pinY(t, !start.input(), pin)));
				if (t == CardType.COMPARE) c = ControlText.suited(c, graph.card(start.card()).type());
				Wire w = start.input() ? new Wire(c.id(), pin, start.card(), start.pin()) : new Wire(start.card(), start.pin(), c.id(), pin);
				if (commit(List.of(new GraphOp.PutCard(c), new GraphOp.Connect(w)))) select(c.id());
			}));
		}
		if (entries.size() == 1) entries.get(0).action().run();
		else openMenu(entries, sx, sy);
	}

	private void select(int id) {
		selected.clear();
		selected.add(id);
	}

	// ------------------------------------------------------------------ menus

	private void openMenu(List<MenuEntry> entries, int x, int y) {
		if (entries.isEmpty()) return;
		menu = entries;
		menuW = 24 + entries.stream().mapToInt(e -> font.width(e.label())).max().orElse(40);
		menuX = Math.min(x, width - menuW - 4);
		menuY = Math.max(2, Math.min(y, height - entries.size() * menuRow() - 6));
	}

	private int menuRow() {
		return menu != null && menu.size() * 16 > height - 8 ? 12 : 16;
	}

	private void openTemplates(int x) {
		List<MenuEntry> entries = new ArrayList<>();
		for (Template t : Template.values()) {
			entries.add(new MenuEntry(tr("template." + t.key()), null, () -> {
				Template.Result r = t.build(graph);
				if (!commit(r.ops())) return;
				fitView(READABLE);
				if (r.missing().isEmpty()) {
					say(tr("template.done").withStyle(ChatFormatting.GREEN));
				} else {
					String names = String.join(text("comma"), r.missing().stream().map(m -> text("card." + m.key())).toList());
					say(tr("template.missing", names).withStyle(ChatFormatting.GOLD));
				}
			}));
		}
		openMenu(entries, x, BAR + 2);
	}

	private void openCardMenu(Card c, int x, int y) {
		if (!selected.contains(c.id())) select(c.id());
		List<MenuEntry> entries = new ArrayList<>();
		entries.add(new MenuEntry(tr("menu.rename"), null, () -> edit(c, -1)));
		if (!c.type().isDevice()) entries.add(new MenuEntry(tr("menu.duplicate"), null, this::duplicate));
		if (graph.isWired(c.id())) entries.add(new MenuEntry(tr("menu.unwire"), null, () -> commit(cut(selected))));
		if (canDelete(c)) entries.add(new MenuEntry(tr("menu.delete"), null, this::deleteSelected));
		openMenu(entries, x, y);
	}

	private boolean canDelete(Card c) {
		ControlPackets.CardValues v = values.get(c.id());
		return !c.type().isDevice() || v != null && v.missing();
	}

	private List<GraphOp> cut(Set<Integer> ids) {
		List<GraphOp> ops = new ArrayList<>();
		for (Wire w : graph.wires()) {
			if (ids.contains(w.from()) || ids.contains(w.to())) ops.add(new GraphOp.Disconnect(w.to(), w.in()));
		}
		return ops;
	}

	/** Cards of parts that are in place cannot go away; deleting them removes their wires. */
	private void deleteSelected() {
		List<GraphOp> ops = cut(selected);
		boolean kept = false;
		for (int id : selected) {
			if (canDelete(graph.card(id))) ops.add(new GraphOp.RemoveCard(id));
			else kept = true;
		}
		if (kept) say(tr("device_stays"));
		commit(ops);
	}

	private void duplicate() {
		Map<Integer, Integer> ids = new HashMap<>();
		List<GraphOp> ops = new ArrayList<>();
		Graph trial = graph.copy();
		for (int id : selected) {
			Card c = graph.card(id);
			if (c.type().isDevice()) continue;
			Card copy = c.withId(trial.freeId(freshId())).at(c.x() + 12, c.y() + 12);
			GraphOp op = new GraphOp.PutCard(copy);
			trial.apply(op);
			ops.add(op);
			ids.put(id, copy.id());
		}
		for (Wire w : graph.wires()) {
			if (ids.containsKey(w.to()) && ids.containsKey(w.from())) {
				ops.add(new GraphOp.Connect(new Wire(ids.get(w.from()), w.out(), ids.get(w.to()), w.in())));
			}
		}
		if (commit(ops) && !ids.isEmpty()) {
			selected.clear();
			selected.addAll(ids.values());
		}
	}

	private void add(CardType type, double cx, double cy) {
		Card c = Card.create(freshId(), type, 0, 0).at(AutoLayout.snap((int) cx - CardLayout.width(type) / 2), AutoLayout.snap((int) cy - 7));
		if (commit(List.of(new GraphOp.PutCard(c)))) {
			select(c.id());
			click(1.2f);
		}
	}

	// ----------------------------------------------------------- text editing

	private void edit(Card c, int param) {
		closeEditor(true);
		editCard = c.id();
		editParam = param;
		int x, y, w;
		if (param < 0) {
			x = toScreenX(c.x() + 16);
			y = toScreenY(c.y() + 1);
			w = Math.max(80, (int) ((CardLayout.width(c.type()) - 18) * zoom()));
		} else {
			CardLayout.Field f = CardLayout.fields(c).stream().filter(e -> e.param() == param).findFirst().orElseThrow();
			x = toScreenX(c.x() + f.x());
			y = toScreenY(c.y() + f.y());
			w = Math.max(44, (int) (f.w() * zoom()));
		}
		editor = new EditBox(font, Math.max(2, Math.min(x, width - w - 4)), Math.max(BAR, Math.min(y, height - 18)), w, 14, title);
		editor.setMaxLength(param < 0 ? Card.MAX_NAME : 5);
		if (param >= 0) editor.setFilter(s -> s.matches("-?\\d*"));
		editor.setValue(param < 0 ? c.name() : Integer.toString(c.param(param)));
		editor.moveCursorToEnd();
		editor.setHighlightPos(0);
		editor.setFocused(true);
	}

	private void closeEditor(boolean apply) {
		EditBox box = editor;
		editor = null;
		Card c = graph.card(editCard);
		if (box == null || !apply || c == null) return;
		if (editParam < 0) {
			String name = box.getValue().strip();
			if (!name.equals(c.name())) commit(List.of(new GraphOp.PutCard(c.named(name))));
		} else {
			try {
				setParam(c, editParam, Integer.parseInt(box.getValue()));
			} catch (NumberFormatException e) {
				// left empty: keep the old value
			}
		}
	}

	private void setParam(Card c, int param, int value) {
		Card next = c.with(param, value);
		if (next.equals(c)) return;
		List<GraphOp> ops = new ArrayList<>();
		ops.add(new GraphOp.PutCard(next));
		if (c.type() == CardType.SEQUENCE && param == CardType.SEQ_STEPS) {
			// wires at steps that are gone would be invisible
			for (Wire w : graph.wires()) {
				if (w.to() == c.id() && w.in() >= CardType.SEQ_NEXT + next.param(param)
					|| w.from() == c.id() && w.out() >= next.param(param)) {
					ops.add(new GraphOp.Disconnect(w.to(), w.in()));
				}
			}
		}
		commit(ops, c.id() + ":" + param);
	}

	// ------------------------------------------------------------------ mouse

	private double mouseX, mouseY;

	@Override
	public void mouseMoved(double x, double y) {
		mouseX = x;
		mouseY = y;
	}

	@Override
	public boolean mouseClicked(double x, double y, int button) {
		mouseX = x;
		mouseY = y;
		if (help) {
			help = false;
			return true;
		}
		if (menu != null) {
			int i = menuIndex(x, y);
			MenuEntry e = i < 0 ? null : menu.get(i);
			menu = null;
			if (e != null) {
				click(1);
				e.action().run();
			}
			return true;
		}
		if (editor != null) {
			if (editor.isMouseOver(x, y)) return editor.mouseClicked(x, y, button);
			closeEditor(true);
		}
		if (super.mouseClicked(x, y, button)) return true;
		CardType fromPalette = paletteAt(x, y);
		if (fromPalette != null && button == 0) {
			drag = Drag.PALETTE;
			newCard = fromPalette;
			dragX = x;
			dragY = y;
			dragged = false;
			return true;
		}
		if (!inArea(x, y)) return false;
		double cx = toCanvasX(x);
		double cy = toCanvasY(y);
		PinRef pin = pinAt(cx, cy);
		Card card = cardAt(cx, cy);
		dragged = false;
		if (button == 1) {
			Wire w = pin != null && pin.input() ? graph.wireInto(pin.card(), pin.pin()) : card == null ? wireAt(cx, cy) : null;
			if (w != null) {
				commit(List.of(new GraphOp.Disconnect(w.to(), w.in())));
				click(0.8f);
			} else if (card != null) {
				openCardMenu(card, (int) x, (int) y);
			} else {
				beginPan(x, y);
			}
			return true;
		}
		if (button == 2) {
			beginPan(x, y);
			return true;
		}
		if (pin != null) {
			detached = pin.input() ? graph.wireInto(pin.card(), pin.pin()) : null;
			wireStart = detached != null ? new PinRef(detached.from(), false, detached.out()) : pin;
			drag = Drag.WIRE;
			dragX = x;
			dragY = y;
			return true;
		}
		CardLayout.Field f = fieldAt(card, cx, cy);
		if (f != null) {
			select(card.id());
			clickField(card, f);
			return true;
		}
		if (card != null) {
			long now = Util.getMillis();
			if (card.id() == lastClickCard && now - lastClick < 300 && cy < card.y() + CardLayout.HEADER) {
				lastClick = 0;
				edit(card, -1);
				return true;
			}
			lastClick = now;
			lastClickCard = card.id();
			if (hasShiftDown() || hasControlDown()) {
				if (!selected.remove(card.id())) selected.add(card.id());
			} else if (!selected.contains(card.id())) {
				select(card.id());
			}
			drag = Drag.MOVE;
			dragX = cx;
			dragY = cy;
			return true;
		}
		if (hasShiftDown()) {
			drag = Drag.BOX;
			dragX = cx;
			dragY = cy;
		} else {
			beginPan(x, y);
		}
		return true;
	}

	private void beginPan(double x, double y) {
		drag = Drag.PAN;
		dragX = x;
		dragY = y;
	}

	private void clickField(Card card, CardLayout.Field f) {
		switch (f.kind()) {
			case NUMBER -> edit(card, f.param());
			case CYCLE -> {
				CardType.Param p = card.type().params.get(f.param());
				int v = card.param(f.param());
				setParam(card, f.param(), v >= p.max() ? p.min() : v + 1);
				mergeKey = "";
				click(1);
			}
			case TRIGGER -> {
				if (!running) say(tr("start_stopped").withStyle(ChatFormatting.GOLD));
				else ControlPackets.toServer(new ControlPackets.Action(pos, ControlPackets.Command.TRIGGER, card.id()));
				click(1);
			}
		}
	}

	@Override
	public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
		mouseX = x;
		mouseY = y;
		if (editor != null) return editor.mouseDragged(x, y, button, dx, dy);
		if (drag == Drag.NONE) return super.mouseDragged(x, y, button, dx, dy);
		if (drag == Drag.PAN) {
			panX -= (x - dragX) / zoom();
			panY -= (y - dragY) / zoom();
			dragged |= Math.hypot(x - dragX, y - dragY) > 0;
			dragX = x;
			dragY = y;
			return true;
		}
		double sx = drag == Drag.MOVE || drag == Drag.BOX ? toScreenX(dragX) : dragX;
		double sy = drag == Drag.MOVE || drag == Drag.BOX ? toScreenY(dragY) : dragY;
		dragged |= Math.hypot(x - sx, y - sy) > 2;
		return true;
	}

	@Override
	public boolean mouseReleased(double x, double y, int button) {
		mouseX = x;
		mouseY = y;
		Drag was = drag;
		double cx = toCanvasX(x);
		double cy = toCanvasY(y);
		switch (was) {
			case MOVE -> {
				if (dragged) {
					List<GraphOp> ops = new ArrayList<>();
					for (int id : selected) {
						Card c = graph.card(id);
						if (c != null) ops.add(new GraphOp.PutCard(c.at(shownX(c), shownY(c))));
					}
					drag = Drag.NONE;
					commit(ops);
				}
			}
			case BOX -> {
				for (Card c : graph.cards()) {
					if (c.x() < Math.max(cx, dragX) && c.x() + CardLayout.width(c.type()) > Math.min(cx, dragX)
						&& c.y() < Math.max(cy, dragY) && c.y() + CardLayout.height(graph, c) > Math.min(cy, dragY)) {
						selected.add(c.id());
					}
				}
			}
			case WIRE -> {
				if (dragged && graph.card(wireStart.card()) != null) dropWire(cx, cy, (int) x, (int) y);
				detached = null;
			}
			case PALETTE -> {
				if (!dragged) add(newCard, toCanvasX(areaX + areaW / 2.0), toCanvasY(areaY + areaH / 2.0));
				else if (inArea(x, y)) add(newCard, cx, cy);
			}
			case PAN -> {
				if (!dragged) selected.clear();
			}
			case NONE -> {
				return super.mouseReleased(x, y, button);
			}
		}
		drag = Drag.NONE;
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double delta) {
		if (menu != null || help) return true;
		if (editor != null) closeEditor(true);
		if (!inArea(x, y) || delta == 0) return super.mouseScrolled(x, y, delta);
		double cx = toCanvasX(x);
		double cy = toCanvasY(y);
		Card c = cardAt(cx, cy);
		CardLayout.Field f = fieldAt(c, cx, cy);
		if (f != null && f.kind() == CardLayout.Kind.NUMBER) {
			int step = f.param() == CardType.SEQ_STEPS && c.type() == CardType.SEQUENCE ? 1 : hasShiftDown() ? 10 : 1;
			setParam(graph.card(c.id()), f.param(), c.param(f.param()) + (delta > 0 ? step : -step));
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(AllSoundEvents.SCROLL_VALUE.getMainEvent(), 1.5f, 0.25f));
			return true;
		}
		pixels = Math.max(1, Math.min(maxPixels(), pixels + (delta > 0 ? 1 : -1)));
		panX = cx - (x - areaX) / zoom();
		panY = cy - (y - areaY) / zoom();
		return true;
	}

	private void click(float pitch) {
		minecraft.getSoundManager().play(SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.25f));
	}

	private CardType paletteAt(double x, double y) {
		int cell = paletteWidth / paletteColumns;
		if (x < MARGIN || x >= MARGIN + paletteWidth || y < areaY) return null;
		int i = (int) ((y - areaY) / paletteRow) * paletteColumns + (int) ((x - MARGIN) / cell);
		List<CardType> all = CardRenderer.palette();
		return i < all.size() ? all.get(i) : null;
	}

	private int menuIndex(double x, double y) {
		if (menu == null || x < menuX || x >= menuX + menuW || y < menuY + 2) return -1;
		int i = (int) (y - menuY - 2) / menuRow();
		return i < menu.size() ? i : -1;
	}

	// --------------------------------------------------------------- keyboard

	@Override
	public boolean charTyped(char c, int modifiers) {
		return editor != null ? editor.charTyped(c, modifiers) : super.charTyped(c, modifiers);
	}

	@Override
	public boolean keyPressed(int key, int scan, int modifiers) {
		if (editor != null) {
			if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) closeEditor(true);
			else if (key == GLFW.GLFW_KEY_ESCAPE) closeEditor(false);
			else editor.keyPressed(key, scan, modifiers);
			return true;
		}
		if (key == GLFW.GLFW_KEY_ESCAPE && (help || menu != null || drag != Drag.NONE)) {
			help = false;
			menu = null;
			drag = Drag.NONE;
			detached = null;
			return true;
		}
		boolean ctrl = hasControlDown() || (modifiers & GLFW.GLFW_MOD_CONTROL) != 0;
		boolean shift = hasShiftDown() || (modifiers & GLFW.GLFW_MOD_SHIFT) != 0;
		if (drag == Drag.NONE) {
			switch (key) {
				case GLFW.GLFW_KEY_DELETE, GLFW.GLFW_KEY_BACKSPACE -> {
					deleteSelected();
					return true;
				}
				case GLFW.GLFW_KEY_Z -> {
					if (ctrl) {
						if (shift) redo();
						else undo();
						return true;
					}
				}
				case GLFW.GLFW_KEY_Y -> {
					if (ctrl) {
						redo();
						return true;
					}
				}
				case GLFW.GLFW_KEY_A -> {
					if (ctrl) {
						graph.cards().forEach(c -> selected.add(c.id()));
						return true;
					}
				}
				case GLFW.GLFW_KEY_D -> {
					if (ctrl) {
						duplicate();
						return true;
					}
				}
				case GLFW.GLFW_KEY_F2 -> {
					if (selected.size() == 1) {
						edit(graph.card(selected.iterator().next()), -1);
						return true;
					}
				}
				case GLFW.GLFW_KEY_F -> {
					fitView();
					return true;
				}
				case GLFW.GLFW_KEY_L -> {
					arrange();
					return true;
				}
				case GLFW.GLFW_KEY_H -> {
					help = !help;
					return true;
				}
				default -> {}
			}
		}
		if (key == GLFW.GLFW_KEY_V) {
			peek = true;
			return true;
		}
		return super.keyPressed(key, scan, modifiers);
	}

	@Override
	public boolean keyReleased(int key, int scan, int modifiers) {
		if (key == GLFW.GLFW_KEY_V) peek = false;
		return super.keyReleased(key, scan, modifiers);
	}

	// ------------------------------------------------------------------- tick

	@Override
	public void tick() {
		super.tick();
		if (editor != null) editor.tick();
		VesselBlockEntity v = vessel();
		if (v == null || minecraft.player == null || minecraft.player.distanceToSqr(pos.getCenter()) > 64) {
			onClose();
			return;
		}
		Card hovered = menu == null && drag == Drag.NONE && inArea(mouseX, mouseY) ? cardAt(toCanvasX(mouseX), toCanvasY(mouseY)) : null;
		if (hovered != null) outline(v, hovered, 1);
		for (int id : selected) {
			if (graph.card(id) != null) outline(v, graph.card(id), 1);
		}
	}

	private void outline(VesselBlockEntity v, Card c, int ticks) {
		if (!c.type().isDevice()) return;
		if (c.cell() == null) {
			v.forEachUnderFloor(p -> {
				if (minecraft.level.getBlockState(p).getBlock() instanceof com.simibubi.create.content.processing.burner.BlazeBurnerBlock) {
					box("control-burner" + p, new AABB(p), ticks);
				}
			});
			return;
		}
		BlockPos p = pos.offset(c.cell().x(), c.cell().y(), c.cell().z());
		var shape = minecraft.level.getBlockState(p).getShape(minecraft.level, p);
		box("control-part" + p + c.type(), (shape.isEmpty() ? new AABB(BlockPos.ZERO) : shape.bounds()).move(p), ticks);
	}

	private static void box(Object slot, AABB box, int ticks) {
		Outliner.getInstance().showAABB(slot, box.inflate(1 / 64.0), ticks).colored(0xFFD86B).lineWidth(1 / 16f);
	}

	@Override
	public void removed() {
		super.removed();
		closeEditor(true);
		ControlPackets.toServer(new ControlPackets.Action(pos, ControlPackets.Command.CLOSE, 0));
		VesselBlockEntity v = vessel();
		if (v == null) return;
		for (int id : selected) {
			if (graph.card(id) != null) outline(v, graph.card(id), 100); // lets the player walk over to it
		}
	}

	// ----------------------------------------------------------------- render

	@Override
	public void renderBackground(GuiGraphics g) {
		if (!peek) g.fill(0, 0, width, height, 0x90100C0A);
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float partial) {
		if (peek) {
			g.drawCenteredString(font, tr("peek"), width / 2, 6, CardRenderer.TEXT);
			return;
		}
		super.render(g, mx, my, partial);
	}

	@Override
	protected void renderWindow(GuiGraphics g, int mx, int my, float partial) {
		g.fill(0, 0, width, BAR, 0xE0241A15);
		g.fill(0, BAR, width, BAR + 1, 0xFF8A6A3A);
		int room = runButton.getX() - 14;
		String name = cards.clip(title.getString(), room);
		g.drawString(font, name, MARGIN, 3, CardRenderer.GOLD, false);
		String state = faulted ? "fault" : !assembled ? "broken" : running ? "running" : "stopped";
		int color = faulted || !assembled ? CardRenderer.RED : running ? CardRenderer.GREEN : CardRenderer.GOLD;
		g.fill(MARGIN, 14, MARGIN + 5, 19, color);
		g.drawString(font, cards.clip(text("status." + state), room - 8), MARGIN + 8, 13, color, false);

		drawPalette(g, mx, my);
		brassFrame(g, areaX - 3, areaY - 3, areaW + 6, areaH + 6);
		g.fill(areaX, areaY, areaX + areaW, areaY + areaH, 0xD8191210);
		g.enableScissor(areaX, areaY, areaX + areaW, areaY + areaH);
		drawCanvas(g, mx, my, partial);
		g.disableScissor();
		drawOffscreen(g);
		drawHint(g, mx, my);
	}

	private void drawPalette(GuiGraphics g, int mx, int my) {
		int cell = paletteWidth / paletteColumns;
		CardType hot = menu == null && drag == Drag.NONE ? paletteAt(mx, my) : null;
		List<CardType> all = CardRenderer.palette();
		for (int i = 0; i < all.size(); i++) {
			int x = MARGIN + i % paletteColumns * cell;
			int y = areaY + i / paletteColumns * paletteRow;
			CardType t = all.get(i);
			g.fill(x, y, x + cell - 1, y + paletteRow - 1, t == hot ? 0xFFC9A25A : 0xFF6F5638);
			g.fill(x + 1, y + 1, x + cell - 2, y + paletteRow - 2, t == hot ? 0xFF6E5226 : 0xFF3A2F29);
			float s = Math.min(1, (paletteRow - 3) / 16f);
			s = Math.max(0.5f, (float) Math.floor(s * 4) / 4);
			int size = (int) (16 * s);
			cards.icon(g, t, paletteLabels ? x + 3 : x + (cell - 1 - size) / 2, y + (paletteRow - 1 - size) / 2, s);
			if (paletteLabels) {
				g.drawString(font, cards.clip(text("card." + t.key()), cell - size - 8), x + size + 6, y + (paletteRow - 8) / 2, CardRenderer.TEXT, false);
			}
		}
	}

	private void drawCanvas(GuiGraphics g, int mx, int my, float partial) {
		double cx = toCanvasX(mx);
		double cy = toCanvasY(my);
		g.pose().pushPose();
		g.pose().translate(areaX, areaY, 0);
		g.pose().scale((float) zoom(), (float) zoom(), 1);
		g.pose().translate(-panX, -panY, 0);
		int grid = 16;
		if (pixels >= 2) {
			for (int x = Math.floorDiv((int) panX, grid) * grid; x < panX + areaW / zoom(); x += grid) {
				for (int y = Math.floorDiv((int) panY, grid) * grid; y < panY + areaH / zoom(); y += grid) {
					g.fill(x, y, x + 1, y + 1, 0xFF3D3029);
				}
			}
		}
		boolean idle = menu == null && drag == Drag.NONE && inArea(mx, my) && editor == null;
		Card hovered = idle || drag == Drag.WIRE ? cardAt(cx, cy) : null;
		PinRef hotPin = idle ? pinAt(cx, cy) : null;
		Wire hotWire = idle && hovered == null && hotPin == null ? wireAt(cx, cy) : null;
		float time = Util.getMillis() % 60_000 / 50f;
		for (Wire w : graph.wires()) {
			if (w.equals(detached) && dragged) continue;
			Signal type = graph.card(w.from()).type().outputs.get(w.out()).type();
			double v = output(w);
			boolean near = w.equals(hotWire) || hotPin != null && (hotPin.input() ? w.to() == hotPin.card() && w.in() == hotPin.pin()
				: w.from() == hotPin.card() && w.out() == hotPin.pin());
			cards.wire(g, curveOf(w), CardRenderer.signalColor(type, v), type == Signal.BOOL && Signal.isOn(v), Signal.isNone(v), near, time);
		}
		CardLayout.Field hot = idle ? fieldAt(hovered, cx, cy) : null;
		VesselBlockEntity vessel = vessel();
		for (Card c : drawOrder()) {
			int x = shownX(c);
			int y = shownY(c);
			if (toScreenX(x + 150) < areaX || toScreenX(x - 8) > areaX + areaW || toScreenY(y + 140) < areaY || toScreenY(y - 8) > areaY + areaH) continue;
			g.flush();
			RenderSystem.clear(GLFW_DEPTH, Minecraft.ON_OSX); // item icons of the cards below must not poke through
			cards.card(g, graph, c, x, y, new CardRenderer.Live(values.get(c.id()), !running), i -> {
				Wire w = graph.wireInto(c.id(), i);
				return w == null ? Signal.NONE : output(w);
			}, ControlText.place(vessel, c), selected.contains(c.id()), hovered == c, hovered == c ? hot : null);
		}
		g.flush();
		RenderSystem.clear(GLFW_DEPTH, Minecraft.ON_OSX);
		if (hotPin != null) ring(g, graph.card(hotPin.card()), hotPin, 0xFFFFFFFF);
		if (drag == Drag.WIRE && dragged) drawDraggedWire(g, cx, cy, time);
		if (drag == Drag.BOX && dragged) {
			int x0 = (int) Math.min(cx, dragX), x1 = (int) Math.max(cx, dragX), y0 = (int) Math.min(cy, dragY), y1 = (int) Math.max(cy, dragY);
			g.fill(x0, y0, x1, y1, 0x30FFD86B);
			g.renderOutline(x0, y0, x1 - x0, y1 - y0, CardRenderer.GOLD);
		}
		if (drag == Drag.PALETTE && dragged) {
			Card ghost = Card.create(1, newCard, 0, 0);
			cards.card(g, new Graph(), ghost, (int) cx - CardLayout.width(newCard) / 2, (int) cy - 7, new CardRenderer.Live(null, false),
				i -> Signal.NONE, "", true, false, null);
		}
		g.flush();
		g.pose().popPose();
		if (graph.cards().isEmpty()) {
			g.drawCenteredString(font, tr("empty"), areaX + areaW / 2, areaY + areaH / 2 - 4, CardRenderer.DIM);
		}
	}

	private static final int GLFW_DEPTH = org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT;

	private void ring(GuiGraphics g, Card c, PinRef p, int color) {
		int x = pinX(c, p.input()) + shownX(c) - c.x();
		int y = shownY(c) + CardLayout.pinY(c.type(), p.input(), p.pin());
		g.renderOutline(x - 6, y - 6, 12, 12, color);
	}

	private void drawDraggedWire(GuiGraphics g, double cx, double cy, float time) {
		Card from = graph.card(wireStart.card());
		if (from == null) return;
		Signal type = pin(from, wireStart).type();
		// show every pin this wire fits
		Graph trial = graphWithoutDetached();
		for (Card c : graph.cards()) {
			if (c.id() == from.id()) continue;
			int n = wireStart.input() ? CardLayout.visibleOutputs(c) : CardLayout.visibleInputs(graph, c);
			for (int i = 0; i < n; i++) {
				PinRef p = new PinRef(c.id(), !wireStart.input(), i);
				if (trial.checkWire(join(p)) == null) ring(g, c, p, 0xFF9FE07A);
			}
		}
		Target t = target(cx, cy);
		boolean bad = t != null && t.reject() != null;
		float x = (float) cx;
		float y = (float) cy;
		if (t != null && t.wire() != null) {
			PinRef end = wireStart.input() ? new PinRef(t.wire().from(), false, t.wire().out()) : new PinRef(t.wire().to(), true, t.wire().in());
			Card c = graph.card(end.card());
			x = pinX(c, end.input());
			y = c.y() + CardLayout.pinY(c.type(), end.input(), end.pin());
			ring(g, c, end, bad ? CardRenderer.RED : 0xFFFFFFFF);
		}
		float sx = pinX(from, wireStart.input());
		float sy = from.y() + CardLayout.pinY(from.type(), wireStart.input(), wireStart.pin());
		int color = bad ? 0xFFE02020 : type == Signal.NUMBER ? CardRenderer.NUMBER : CardRenderer.BOOL_ON;
		cards.wire(g, wireStart.input() ? CardRenderer.curve(x, y, sx, sy) : CardRenderer.curve(sx, sy, x, y), color, false, bad, false, time);
	}

	/** At each edge, how many cards lie wholly beyond it. */
	private void drawOffscreen(GuiGraphics g) {
		int left = 0, right = 0, up = 0, down = 0;
		for (Card c : graph.cards()) {
			if (toScreenX(c.x() + CardLayout.width(c.type())) <= areaX) left++;
			else if (toScreenX(c.x()) >= areaX + areaW) right++;
			else if (toScreenY(c.y() + CardLayout.height(graph, c)) <= areaY) up++;
			else if (toScreenY(c.y()) >= areaY + areaH) down++;
		}
		if (left > 0) edgeTag(g, "← " + left, areaX + 2, areaY + areaH - 14, 0);
		if (right > 0) edgeTag(g, right + " →", areaX + areaW - 2, areaY + areaH - 14, 2);
		if (up > 0) edgeTag(g, "↑ " + up, areaX + areaW / 2, areaY + 2, 1);
		if (down > 0) edgeTag(g, "↓ " + down, areaX + areaW / 2, areaY + areaH - 14, 1);
	}

	/** {@code align}: how many halves of its width the tag lies left of {@code x}. */
	private void edgeTag(GuiGraphics g, String s, int x, int y, int align) {
		int w = font.width(s) + 8;
		x -= w * align / 2;
		g.pose().pushPose();
		g.pose().translate(0, 0, 200);
		g.fill(x, y, x + w, y + 12, 0xFFC9A25A);
		g.fill(x + 1, y + 1, x + w - 1, y + 11, 0xFF3A2F29);
		g.drawString(font, s, x + 4, y + 2, CardRenderer.GOLD, false);
		g.pose().popPose();
	}

	private void drawHint(GuiGraphics g, int mx, int my) {
		Component c;
		int color = CardRenderer.DIM;
		Target t = drag == Drag.WIRE && dragged && inArea(mx, my) && graph.card(wireStart.card()) != null
			? target(toCanvasX(mx), toCanvasY(my)) : null;
		if (t != null && t.reject() != null) {
			c = tr("reject." + t.reject().key());
			color = CardRenderer.RED;
		} else if (drag == Drag.WIRE && dragged) {
			c = tr(t != null ? "hint.release" : detached != null ? "hint.unplug" : "hint.wire");
		} else if (message != null && Util.getMillis() < messageUntil) {
			c = message;
			color = CardRenderer.TEXT;
		} else if (!graph.hasWires()) {
			c = tr("hint.first");
		} else {
			c = tr("hint.idle");
		}
		g.fill(0, height - HINT, width, height, 0xE0241A15);
		g.drawString(font, cards.clip(c.getString(), width - 2 * MARGIN), MARGIN, height - 11,
			c.getStyle().getColor() != null && c == message ? 0xFF000000 | c.getStyle().getColor().getValue() : color, false);
	}

	/** Create's brass frame, as around its value boards. */
	static void brassFrame(GuiGraphics g, int x, int y, int w, int h) {
		AllGuiTextures.BRASS_FRAME_TL.render(g, x, y);
		AllGuiTextures.BRASS_FRAME_TR.render(g, x + w - 4, y);
		AllGuiTextures.BRASS_FRAME_BL.render(g, x, y + h - 4);
		AllGuiTextures.BRASS_FRAME_BR.render(g, x + w - 4, y + h - 4);
		UIRenderHelper.drawStretched(g, x, y + 4, 3, h - 8, 0, AllGuiTextures.BRASS_FRAME_LEFT);
		UIRenderHelper.drawStretched(g, x + w - 3, y + 4, 3, h - 8, 0, AllGuiTextures.BRASS_FRAME_RIGHT);
		for (int i = 0; i < w - 8; i += 256) {
			int part = Math.min(256, w - 8 - i);
			UIRenderHelper.drawCropped(g, x + 4 + i, y, part, 3, 0, AllGuiTextures.BRASS_FRAME_TOP);
			UIRenderHelper.drawCropped(g, x + 4 + i, y + h - 3, part, 3, 0, AllGuiTextures.BRASS_FRAME_BOTTOM);
		}
	}

	@Override
	protected void renderWindowForeground(GuiGraphics g, int mx, int my, float partial) {
		g.pose().pushPose();
		g.pose().translate(0, 0, 300);
		if (editor != null) editor.render(g, mx, my, partial);
		if (menu != null) {
			int row = menuRow();
			int h = menu.size() * row + 4;
			g.fill(menuX - 1, menuY - 1, menuX + menuW + 1, menuY + h + 1, 0xFF150D0A);
			g.fill(menuX, menuY, menuX + menuW, menuY + h, 0xFFC9A25A);
			g.fill(menuX + 1, menuY + 1, menuX + menuW - 1, menuY + h - 1, 0xFF2A201B);
			int hot = menuIndex(mx, my);
			for (int i = 0; i < menu.size(); i++) {
				int y = menuY + 2 + i * row;
				if (i == hot) g.fill(menuX + 1, y, menuX + menuW - 1, y + row, 0xFF6E5226);
				if (menu.get(i).icon() != null) cards.icon(g, menu.get(i).icon(), menuX + 4, y + (row - 12) / 2, 0.75f);
				g.drawString(font, menu.get(i).label(), menuX + (menu.get(i).icon() != null ? 20 : 8), y + (row - 8) / 2, CardRenderer.TEXT, false);
			}
		}
		if (help) drawHelp(g);
		g.pose().popPose();
		if (menu != null || help || drag != Drag.NONE || editor != null) return;
		List<Component> tip = tooltip(mx, my);
		for (var child : children()) {
			if (child instanceof IconButton b && b.isMouseOver(mx, my)) tip = b.getToolTip();
		}
		// vanilla keeps tooltips in at the sides and the bottom only
		if (!tip.isEmpty()) g.renderComponentTooltip(font, tip, mx, Math.max(my, 18));
	}

	private static final String[] HELP = { "wire", "drop", "unplug", "move", "box", "zoom", "value", "rename", "delete", "undo", "copy", "view", "peek", "clipboard" };

	private void drawHelp(GuiGraphics g) {
		int keyW = 0;
		int textW = 0;
		for (String k : HELP) {
			keyW = Math.max(keyW, font.width(tr("help." + k + ".key")));
			textW = Math.max(textW, font.width(tr("help." + k)));
		}
		int w = Math.min(width - 12, keyW + textW + 24);
		int row = Math.min(11, (height - 34) / HELP.length);
		int h = HELP.length * row + 22;
		int x = (width - w) / 2;
		int y = (height - h) / 2;
		g.fill(x, y, x + w, y + h, 0xF8241A15);
		brassFrame(g, x - 3, y - 3, w + 6, h + 6);
		g.drawString(font, tr("button.help"), x + 8, y + 5, CardRenderer.GOLD, false);
		for (int i = 0; i < HELP.length; i++) {
			g.drawString(font, tr("help." + HELP[i] + ".key"), x + 8, y + 18 + i * row, CardRenderer.GOLD, false);
			g.drawString(font, cards.clip(text("help." + HELP[i]), w - keyW - 20), x + 16 + keyW, y + 18 + i * row, CardRenderer.TEXT, false);
		}
	}

	private List<Component> tooltip(int mx, int my) {
		List<Component> tip = new ArrayList<>();
		CardType p = paletteAt(mx, my);
		if (p != null) {
			tip.add(tr("card." + p.key()));
			wrap(tip, "card." + p.key() + ".tip");
			return tip;
		}
		if (!inArea(mx, my)) return tip;
		double cx = toCanvasX(mx);
		double cy = toCanvasY(my);
		PinRef at = pinAt(cx, cy);
		if (at != null) {
			Card c = graph.card(at.card());
			Pin pin = pin(c, at);
			boolean step = c.type() == CardType.SEQUENCE;
			tip.add(step && !at.input() ? tr("step_n", at.pin() + 1) : tr("pin." + pin.id()));
			tip.add(tr(pin.type() == Signal.NUMBER ? "signal.number" : "signal.bool").withStyle(
				pin.type() == Signal.NUMBER ? ChatFormatting.AQUA : ChatFormatting.RED));
			if (at.input()) wrap(tip, "pin." + pin.id() + ".tip");
			Wire w = at.input() ? graph.wireInto(c.id(), at.pin()) : null;
			if (at.input() && w == null) tip.add(tr("unwired").withStyle(ChatFormatting.DARK_GRAY));
			else {
				double v = at.input() ? output(w) : values.containsKey(c.id()) && at.pin() < values.get(c.id()).outputs().size()
					? values.get(c.id()).outputs().get(at.pin()) : Signal.NONE;
				tip.add(tr("now", ControlText.value(at.input() ? graph.card(w.from()).type() : c.type(), pin.type(), v)).withStyle(ChatFormatting.GOLD));
			}
			return tip;
		}
		Card c = cardAt(cx, cy);
		if (c == null) {
			Wire w = wireAt(cx, cy);
			if (w != null) {
				Card from = graph.card(w.from());
				Signal type = from.type().outputs.get(w.out()).type();
				tip.add(Component.literal(ControlText.name(from) + " → " + ControlText.name(graph.card(w.to()))));
				tip.add(tr("now", ControlText.value(from.type(), type, output(w))).withStyle(ChatFormatting.GOLD));
				if (Signal.isNone(output(w))) wrap(tip, "none.tip");
				tip.add(tr("wire.tip").withStyle(ChatFormatting.DARK_GRAY));
			}
			return tip;
		}
		CardLayout.Field f = fieldAt(c, cx, cy);
		if (f != null) {
			String id = f.param() < 0 ? "trigger" : c.type().params.get(f.param()).id();
			tip.add(tr("param." + id));
			wrap(tip, "param." + id + ".tip");
			if (f.kind() == CardLayout.Kind.NUMBER) tip.add(tr("param.number").withStyle(ChatFormatting.DARK_GRAY));
			return tip;
		}
		if (cy < c.y() + CardLayout.top(c.type())) {
			tip.add(Component.literal(ControlText.name(c)));
			if (!c.name().isEmpty()) tip.add(tr("card." + c.type().key()).withStyle(ChatFormatting.GRAY));
			String place = ControlText.place(vessel(), c);
			if (!place.isEmpty()) tip.add(Component.literal(place).withStyle(ChatFormatting.GRAY));
			ControlPackets.CardValues v = values.get(c.id());
			if (v != null && v.missing()) wrap(tip, "missing.tip");
			else wrap(tip, "card." + c.type().key() + ".tip");
		}
		return tip;
	}

	/** Lang texts carry their own line breaks. */
	private static void wrap(List<Component> tip, String key) {
		String full = "control.chemicaladdon." + key;
		if (!net.minecraft.client.resources.language.I18n.exists(full)) return;
		for (String line : text(key).split("\n")) tip.add(Component.literal(line).withStyle(ChatFormatting.GRAY));
	}
}
