package com.yu1745.chemicaladdon.control;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.control.graph.AutoLayout;
import com.yu1745.chemicaladdon.control.graph.Card;
import com.yu1745.chemicaladdon.control.graph.CardType;
import com.yu1745.chemicaladdon.control.graph.Graph;
import com.yu1745.chemicaladdon.control.graph.GraphOp;
import com.yu1745.chemicaladdon.control.graph.GraphRuntime;
import com.yu1745.chemicaladdon.control.graph.Reject;
import com.yu1745.chemicaladdon.control.graph.Signal;
import com.yu1745.chemicaladdon.control.graph.Wire;
import com.yu1745.chemicaladdon.reactor.DecantHoseBlockEntity;
import com.yu1745.chemicaladdon.reactor.DecantPortBlockEntity;
import com.yu1745.chemicaladdon.reactor.MeteringInletBlockEntity;
import com.yu1745.chemicaladdon.vessel.VesselBlockEntity;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Runs the wiring graph of one vessel controller (docs/controller-graph.md).
 * The server owns graph, memory and gates; clients get the gates with the block
 * entity (valve lamps, goggles) and the graph only while its screen is open.
 *
 * <p>A <i>gate</i> exists for every part whose input is wired. Parts ask
 * {@link #isBlocked}; without a gate they work as if there were no graph.
 */
public final class GraphController {

	public static final int PERIOD = 4;
	private static final int SCAN_PERIOD = 20;
	/** A part that was shut stays shut at least this long, so a jittering signal cannot make a pipe flicker. */
	private static final int MIN_CLOSED_TICKS = 20;
	private static final double REACH_SQR = 8 * 8;

	public record GateKey(CardType type, BlockPos pos) {}

	private static final class Gate {
		boolean open;
		long changedAt;

		Gate(boolean open) {
			this.open = open;
		}
	}

	private static final class Viewer {
		final ServerPlayer player;
		int lastEdit;

		Viewer(ServerPlayer player) {
			this.player = player;
		}
	}

	private final VesselBlockEntity vessel;
	private Graph graph = new Graph();
	private final GraphRuntime runtime = new GraphRuntime();
	private boolean running = true;
	private boolean faulted;
	private int emitted;
	private final Map<GateKey, Gate> gates = new LinkedHashMap<>();
	private final Map<UUID, Viewer> viewers = new HashMap<>();
	private final Set<Integer> missing = new HashSet<>();
	private final Map<Integer, Boolean> doseReset = new HashMap<>();
	private ControlPackets.Values lastValues;
	private boolean clientHasGraph;

	public GraphController(VesselBlockEntity vessel) {
		this.vessel = vessel;
	}

	// --------------------------------------------------------- asked by parts

	/** Whether the graph keeps this part shut (both sides). */
	public boolean isBlocked(CardType type, BlockPos pos) {
		Gate g = gates.get(new GateKey(type, pos));
		return g != null && !g.open;
	}

	public boolean isHeatBlocked() {
		return isBlocked(CardType.BURNER, vessel.getBlockPos());
	}

	/** Parts under control and whether they are open, for the lamps. */
	public void forEachGate(java.util.function.BiConsumer<GateKey, Boolean> action) {
		gates.forEach((k, g) -> action.accept(k, g.open));
	}

	/** Goggle line of a part; false when the graph does not control it. */
	public boolean addPartGoggle(List<Component> tooltip, BlockPos pos) {
		boolean any = false;
		for (var e : gates.entrySet()) {
			if (e.getKey().pos().equals(pos) && e.getKey().type() != CardType.BURNER) {
				String key = e.getKey().type() == CardType.STIRRER ? "stirrer" : "valve";
				tooltip.add(Component.literal(" ").append(Component.translatable("goggles.chemicaladdon.control." + key
					+ (e.getValue().open ? ".on" : ".off")).withStyle(e.getValue().open ? ChatFormatting.GREEN : ChatFormatting.RED)));
				any = true;
			}
		}
		return any;
	}

	/** Goggle lines of the controller. */
	public void addControllerGoggle(List<Component> tooltip) {
		if (!clientHasGraph) return;
		tooltip.add(Component.literal(" ").append(Component.translatable("goggles.chemicaladdon.control."
			+ (faulted ? "fault" : running ? "running" : "stopped"), gates.values().stream().filter(g -> g.open).count(), gates.size())
			.withStyle(faulted ? ChatFormatting.RED : running ? ChatFormatting.GREEN : ChatFormatting.GOLD)));
		if (isHeatBlocked()) {
			tooltip.add(Component.literal(" ").append(Component.translatable("goggles.chemicaladdon.control.heat.off")
				.withStyle(ChatFormatting.GOLD)));
		}
	}

	/** Redstone strength given out at the front. */
	public int emittedSignal() {
		return emitted;
	}

	public boolean usesFrontAsOutput() {
		return graph.cards().stream().anyMatch(c -> c.type() == CardType.REDSTONE_OUT);
	}

	// ------------------------------------------------------------------- tick

	public void tick() {
		if (viewers.isEmpty() && !graph.hasWires() && gates.isEmpty()) return;
		long time = vessel.getLevel().getGameTime() + Math.floorMod(vessel.getBlockPos().hashCode(), SCAN_PERIOD);
		if (time % PERIOD != 0) return;
		viewers.values().removeIf(v -> !canUse(v.player));
		if (!viewers.isEmpty() && time % SCAN_PERIOD == 0 && discover()) {
			graphChanged();
		}
		evaluate();
		updateGates();
		if (!viewers.isEmpty()) sendValues(false);
	}

	private void evaluate() {
		boolean live = running && !faulted && vessel.isAssembled();
		if (!live) {
			if (viewers.isEmpty()) return;
			runtime.reset(); // readings stay visible, memory stays empty
		}
		missing.clear();
		for (Card c : graph.cards()) {
			if (c.type().isDevice() && !VesselParts.isPresent(vessel, c)) missing.add(c.id());
		}
		boolean frontIsOutput = usesFrontAsOutput();
		int[] redstone = { -1 };
		try {
			runtime.step(live ? PERIOD : 0, (card, pin) -> {
				if (card.type() == CardType.REDSTONE_IN) {
					if (redstone[0] < 0) redstone[0] = VesselParts.redstone(vessel, frontIsOutput);
					return pin == 0 ? Signal.of(redstone[0] > 0) : redstone[0];
				}
				return missing.contains(card.id()) ? Signal.NONE : VesselParts.read(vessel, card, pin);
			});
		} catch (RuntimeException e) {
			ChemicalAddon.LOGGER.error("Control graph at {} stopped", vessel.getBlockPos(), e);
			faulted = true;
			runtime.reset();
			vessel.notifyUpdate();
		}
	}

	private void updateGates() {
		boolean live = running && !faulted && vessel.isAssembled();
		long now = vessel.getLevel().getGameTime();
		Set<GateKey> wanted = new HashSet<>();
		List<GateKey> changed = new ArrayList<>();
		int signal = 0;
		for (Card c : graph.cards()) {
			if (c.type() == CardType.REDSTONE_OUT) {
				if (live && Signal.isOn(runtime.input(c.id(), 0))) signal = 15;
				continue;
			}
			if (c.type().group != CardType.Group.ACTUATOR) continue;
			if (c.type() == CardType.INLET) clearDose(c, live);
			if (graph.wireInto(c.id(), 0) == null) continue;
			GateKey key = keyOf(c);
			wanted.add(key);
			boolean open = live && Signal.isOn(runtime.input(c.id(), 0));
			Gate g = gates.get(key);
			if (g == null) {
				gates.put(key, new Gate(open));
				changed.add(key);
			} else if (g.open != open && (!open || now - g.changedAt >= MIN_CLOSED_TICKS)) {
				g.open = open;
				g.changedAt = now;
				changed.add(key);
			}
		}
		for (GateKey k : List.copyOf(gates.keySet())) {
			if (!wanted.contains(k)) {
				gates.remove(k);
				changed.add(k);
			}
		}
		for (GateKey k : changed) onGateChanged(k);
		if (!changed.isEmpty()) vessel.notifyUpdate();
		if (signal != emitted) {
			emitted = signal;
			vessel.setChanged();
			Block block = vessel.getBlockState().getBlock();
			vessel.getLevel().updateNeighborsAt(vessel.getBlockPos(), block);
			if (vessel.getInward() != null) {
				vessel.getLevel().updateNeighborsAt(vessel.getBlockPos().relative(vessel.getInward().getOpposite()), block);
			}
		}
	}

	private GateKey keyOf(Card c) {
		return new GateKey(c.type(), c.cell() == null ? vessel.getBlockPos() : VesselParts.posOf(vessel, c.cell()));
	}

	private void onGateChanged(GateKey key) {
		vessel.onControlGateChanged(key.type(), key.pos());
		if (isBlocked(key.type(), key.pos())) return;
		// a port the graph opens again starts on whatever is in the vessel now
		BlockEntity be = vessel.getLevel().isLoaded(key.pos()) ? vessel.getLevel().getBlockEntity(key.pos()) : null;
		if (be instanceof DecantPortBlockEntity port) port.relatch();
		if (be instanceof DecantHoseBlockEntity hose) hose.relatch();
	}

	private void clearDose(Card c, boolean live) {
		double v = runtime.input(c.id(), 1);
		boolean on = live && Signal.isOn(v);
		Boolean before = doseReset.put(c.id(), on || !live || Signal.isNone(v)); // unknown counts as "was on": no edge
		if (on && Boolean.FALSE.equals(before)
			&& vessel.getLevel().getBlockEntity(VesselParts.posOf(vessel, c.cell())) instanceof MeteringInletBlockEntity inlet) {
			inlet.resetBatch();
		}
	}

	/** The shell broke: shut everything and forget timers and batches, so a rebuilt vessel starts idle. */
	public void onStructureLost() {
		runtime.reset();
		gates.values().forEach(g -> g.open = false);
	}

	// ----------------------------------------------------------------- parts

	/** Add cards for parts that appeared and drop unused cards of parts that left. Returns whether the graph changed. */
	private boolean discover() {
		boolean changed = false;
		Set<VesselParts.Part> parts = VesselParts.scan(vessel);
		for (Card c : List.copyOf(graph.cards())) {
			if (c.type().isDevice() && !parts.contains(new VesselParts.Part(c.type(), c.cell())) && c.name().isEmpty()
				&& !graph.isWired(c.id()) && vessel.isAssembled()) {
				changed |= graph.apply(new GraphOp.RemoveCard(c.id())) == null;
			}
		}
		for (VesselParts.Part p : parts) {
			if (graph.device(p.type(), p.cell()) == null) {
				Card card = Card.create(freshId(), p.type(), 0, 0, p.cell());
				changed |= graph.apply(new GraphOp.PutCard(AutoLayout.placeNew(graph, card))) == null;
			}
		}
		return changed;
	}

	private int freshId() {
		return graph.freeId(1 + vessel.getLevel().random.nextInt(1_000_000_000));
	}

	private void graphChanged() {
		faulted = false;
		runtime.load(graph);
		doseReset.keySet().removeIf(id -> graph.card(id) == null);
		vessel.notifyUpdate();
		for (Viewer v : viewers.values()) sendGraph(v, false, null);
		lastValues = null;
	}

	// --------------------------------------------------------------- editing

	public boolean canUse(ServerPlayer player) {
		return player.isAlive() && !player.hasDisconnected() && !player.isSpectator() && player.mayBuild() && !vessel.isRemoved()
			&& player.level() == vessel.getLevel() && player.distanceToSqr(vessel.getBlockPos().getCenter()) <= REACH_SQR
			&& vessel.getLevel().mayInteract(player, vessel.getBlockPos());
	}

	/** Show the editor to this player. */
	public void open(ServerPlayer player) {
		if (!canUse(player)) return;
		if (discover()) graphChanged();
		Viewer v = new Viewer(player);
		viewers.put(player.getUUID(), v);
		sendGraph(v, true, null);
		evaluate();
		updateGates();
		lastValues = null;
		sendValues(true);
	}

	public void close(ServerPlayer player) {
		viewers.remove(player.getUUID());
	}

	/** One group of edits from a player who has the editor open. */
	public void edit(ServerPlayer player, int number, List<GraphOp> ops) {
		Viewer v = viewers.get(player.getUUID());
		if (v == null || !canUse(player)) return;
		v.lastEdit = number;
		Reject reject = graph.applyAll(ops);
		if (reject == null) {
			graphChanged();
		} else {
			sendGraph(v, false, reject);
		}
	}

	public void setRunning(ServerPlayer player, boolean run) {
		if (viewers.containsKey(player.getUUID()) && canUse(player)) setRunning(run);
	}

	public void trigger(ServerPlayer player, int card) {
		if (viewers.containsKey(player.getUUID()) && canUse(player) && running && !faulted) runtime.trigger(card);
	}

	public void setRunning(boolean run) {
		running = run;
		faulted = false;
		runtime.reset();
		vessel.notifyUpdate();
		lastValues = null;
	}

	// ------------------------------------------------------- tests and paste

	/** Server-side edit without a player (tests, clipboard). */
	public Reject applyDirectly(List<GraphOp> ops) {
		Reject r = graph.applyAll(ops);
		if (r == null) graphChanged();
		return r;
	}

	/** Bring the device cards up to date and return a copy of the graph. */
	public Graph snapshot() {
		if (discover()) graphChanged();
		return graph.copy();
	}

	public GraphRuntime runtime() {
		return runtime;
	}

	public boolean isRunning() {
		return running;
	}

	public boolean hasProgram() {
		return vessel.getLevel() != null && vessel.getLevel().isClientSide ? clientHasGraph : graph.hasWires();
	}

	public boolean copyTo(CompoundTag tag) {
		if (!hasProgram() || vessel.getInward() == null) return false;
		tag.put("graph", GraphCodec.write(graph));
		tag.putString("inward", vessel.getInward().getSerializedName());
		return true;
	}

	/**
	 * Replace the logic with the copied one. Parts are matched by place (turned
	 * with the controller), then by kind in order; the rest stay as missing cards.
	 */
	public boolean pasteFrom(CompoundTag tag, boolean simulate) {
		Direction from = Direction.byName(tag.getString("inward"));
		if (!tag.contains("graph", Tag.TAG_COMPOUND) || from == null || from.getAxis().isVertical()
			|| vessel.getInward() == null || !vessel.isAssembled()) {
			return false;
		}
		if (simulate) return true;
		Graph source = GraphCodec.read(tag.getCompound("graph"));
		Rotation turn = Rotation.NONE;
		for (Rotation r : Rotation.values()) {
			if (r.rotate(from) == vessel.getInward()) turn = r;
		}
		Graph target = new Graph();
		for (VesselParts.Part p : VesselParts.scan(vessel)) {
			target.apply(new GraphOp.PutCard(AutoLayout.placeNew(target, Card.create(target.freeId(1), p.type(), 0, 0, p.cell()))));
		}
		Map<Integer, Integer> ids = new HashMap<>();
		Set<Integer> used = new HashSet<>();
		for (int pass = 0; pass < 2; pass++) {
			for (Card c : source.cards()) {
				if (ids.containsKey(c.id()) || !source.isWired(c.id()) && c.type().isDevice()) continue;
				Card.Cell cell = c.cell() == null ? null : turned(c.cell(), turn);
				Card match = c.type().isDevice() ? target.device(c.type(), cell) : null;
				if (match == null && c.type().isDevice() && pass == 0) continue; // exact places first
				if (match == null && c.type().isDevice()) {
					match = target.cards().stream().filter(t -> t.type() == c.type() && !used.contains(t.id())).findFirst().orElse(null);
				}
				Card put = match != null ? new Card(match.id(), c.type(), c.x(), c.y(), c.name(), match.cell(), c.params())
					: c.withId(target.freeId(1)).withCell(cell);
				if (target.apply(new GraphOp.PutCard(put)) == null) {
					ids.put(c.id(), put.id());
					used.add(put.id());
				}
			}
		}
		for (Wire w : source.wires()) {
			if (ids.containsKey(w.from()) && ids.containsKey(w.to())) {
				target.apply(new GraphOp.Connect(new Wire(ids.get(w.from()), w.out(), ids.get(w.to()), w.in())));
			}
		}
		graph = target;
		runtime.reset();
		graphChanged();
		return true;
	}

	private static Card.Cell turned(Card.Cell c, Rotation r) {
		BlockPos p = new BlockPos(c.x(), c.y(), c.z()).rotate(r);
		return new Card.Cell(p.getX(), p.getY(), p.getZ());
	}

	// ------------------------------------------------------------------ sync

	private void sendGraph(Viewer v, boolean open, @Nullable Reject reject) {
		ControlPackets.toPlayer(v.player, new ControlPackets.GraphSync(vessel.getBlockPos(), open, v.lastEdit, reject, graph.copy()));
	}

	private void sendValues(boolean force) {
		List<ControlPackets.CardValues> cards = new ArrayList<>();
		for (Card c : graph.cards()) {
			double[] out = new double[c.type().outputs.size()];
			for (int i = 0; i < out.length; i++) out[i] = runtime.output(c.id(), i);
			Gate g = c.type().group == CardType.Group.ACTUATOR ? gates.get(keyOf(c)) : null;
			cards.add(new ControlPackets.CardValues(c.id(), missing.contains(c.id()), runtime.isPaused(c.id()), g != null,
				g != null && g.open, runtime.stepOf(c.id()), runtime.elapsedOf(c.id()) / 20, java.util.Arrays.stream(out).boxed().toList()));
		}
		ControlPackets.Values now = new ControlPackets.Values(vessel.getBlockPos(), running, faulted, vessel.isAssembled(), cards);
		if (!force && now.equals(lastValues)) return;
		lastValues = now;
		for (Viewer v : viewers.values()) ControlPackets.toPlayer(v.player, now);
	}

	// ----------------------------------------------------------- persistence

	public void write(CompoundTag tag, boolean clientPacket) {
		CompoundTag c = new CompoundTag();
		c.putBoolean("running", running);
		c.putBoolean("faulted", faulted);
		c.putInt("emitted", emitted);
		ListTag list = new ListTag();
		gates.forEach((k, g) -> {
			CompoundTag t = new CompoundTag();
			t.putString("type", k.type().key());
			BlockPos o = k.pos().subtract(vessel.getBlockPos());
			t.putIntArray("cell", new int[] { o.getX(), o.getY(), o.getZ() });
			t.putBoolean("open", g.open);
			list.add(t);
		});
		c.put("gates", list);
		if (clientPacket) {
			c.putBoolean("program", graph.hasWires());
		} else {
			c.put("graph", GraphCodec.write(graph));
			c.putIntArray("states", runtime.saveStates());
		}
		tag.put("control", c);
	}

	public void read(CompoundTag tag, boolean clientPacket) {
		CompoundTag c = tag.getCompound("control");
		running = !c.contains("running") || c.getBoolean("running");
		faulted = c.getBoolean("faulted");
		emitted = c.getInt("emitted");
		gates.clear();
		for (Tag entry : c.getList("gates", Tag.TAG_COMPOUND)) {
			CompoundTag t = (CompoundTag) entry;
			CardType type = CardType.byKey(t.getString("type"));
			int[] cell = t.getIntArray("cell");
			if (type != null && cell.length == 3) {
				gates.put(new GateKey(type, vessel.getBlockPos().offset(cell[0], cell[1], cell[2])), new Gate(t.getBoolean("open")));
			}
		}
		if (clientPacket) {
			clientHasGraph = c.getBoolean("program");
		} else {
			graph = GraphCodec.read(c.getCompound("graph"));
			runtime.load(graph);
			runtime.loadStates(c.getIntArray("states"));
		}
	}
}
