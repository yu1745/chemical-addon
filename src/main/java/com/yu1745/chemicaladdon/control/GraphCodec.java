package com.yu1745.chemicaladdon.control;

import java.util.ArrayList;
import java.util.List;

import com.yu1745.chemicaladdon.control.graph.Card;
import com.yu1745.chemicaladdon.control.graph.CardType;
import com.yu1745.chemicaladdon.control.graph.Graph;
import com.yu1745.chemicaladdon.control.graph.GraphOp;
import com.yu1745.chemicaladdon.control.graph.Wire;

import io.netty.handler.codec.DecoderException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * Graphs in saves, clipboards and packets. Reading never trusts the data: tags
 * go through the same checks as player edits and bad entries are dropped;
 * packets with impossible sizes are refused before anything is allocated.
 */
public final class GraphCodec {

	public static final int MAX_OPS = 300;

	private GraphCodec() {}

	// -------------------------------------------------------------------- nbt

	public static CompoundTag write(Graph graph) {
		CompoundTag tag = new CompoundTag();
		ListTag cards = new ListTag();
		for (Card c : graph.cards()) {
			CompoundTag t = new CompoundTag();
			t.putInt("id", c.id());
			t.putString("type", c.type().key());
			t.putInt("x", c.x());
			t.putInt("y", c.y());
			if (!c.name().isEmpty()) t.putString("name", c.name());
			if (c.cell() != null) t.putIntArray("cell", new int[] { c.cell().x(), c.cell().y(), c.cell().z() });
			if (!c.params().isEmpty()) t.putIntArray("params", c.params());
			cards.add(t);
		}
		tag.put("cards", cards);
		int[] wires = new int[graph.wires().size() * 4];
		int i = 0;
		for (Wire w : graph.wires()) {
			wires[i++] = w.from();
			wires[i++] = w.out();
			wires[i++] = w.to();
			wires[i++] = w.in();
		}
		tag.putIntArray("wires", wires);
		return tag;
	}

	public static Graph read(CompoundTag tag) {
		Graph graph = new Graph();
		ListTag cards = tag.getList("cards", Tag.TAG_COMPOUND);
		for (int i = 0; i < cards.size() && i < Graph.MAX_CARDS; i++) {
			CompoundTag t = cards.getCompound(i);
			int[] cell = t.getIntArray("cell");
			List<Integer> params = new ArrayList<>();
			for (int p : t.getIntArray("params")) params.add(p);
			graph.apply(new GraphOp.PutCard(new Card(t.getInt("id"), CardType.byKey(t.getString("type")), t.getInt("x"),
				t.getInt("y"), t.getString("name"), cell.length == 3 ? new Card.Cell(cell[0], cell[1], cell[2]) : null, params)));
		}
		int[] w = tag.getIntArray("wires");
		for (int i = 0; i + 3 < w.length && i < Graph.MAX_WIRES * 4; i += 4) {
			graph.apply(new GraphOp.Connect(new Wire(w[i], w[i + 1], w[i + 2], w[i + 3])));
		}
		return graph;
	}

	// ---------------------------------------------------------------- packets

	public static void write(FriendlyByteBuf buf, Graph graph) {
		List<GraphOp> ops = new ArrayList<>();
		graph.cards().forEach(c -> ops.add(new GraphOp.PutCard(c)));
		graph.wires().forEach(w -> ops.add(new GraphOp.Connect(w)));
		writeOps(buf, ops);
	}

	public static Graph read(FriendlyByteBuf buf) {
		Graph graph = new Graph();
		readOps(buf).forEach(graph::apply);
		return graph;
	}

	public static void writeOps(FriendlyByteBuf buf, List<GraphOp> ops) {
		buf.writeVarInt(ops.size());
		for (GraphOp op : ops) {
			if (op instanceof GraphOp.PutCard put) {
				buf.writeByte(0);
				writeCard(buf, put.card());
			} else if (op instanceof GraphOp.RemoveCard remove) {
				buf.writeByte(1).writeInt(remove.id());
			} else if (op instanceof GraphOp.Connect connect) {
				Wire w = connect.wire();
				buf.writeByte(2).writeInt(w.from()).writeByte(w.out()).writeInt(w.to()).writeByte(w.in());
			} else if (op instanceof GraphOp.Disconnect cut) {
				buf.writeByte(3).writeInt(cut.card()).writeByte(cut.pin());
			}
		}
	}

	public static List<GraphOp> readOps(FriendlyByteBuf buf) {
		int n = buf.readVarInt();
		if (n < 0 || n > MAX_OPS) throw new DecoderException("too many graph edits: " + n);
		List<GraphOp> ops = new ArrayList<>(n);
		for (int i = 0; i < n; i++) {
			ops.add(switch (buf.readByte()) {
				case 0 -> new GraphOp.PutCard(readCard(buf));
				case 1 -> new GraphOp.RemoveCard(buf.readInt());
				case 2 -> new GraphOp.Connect(new Wire(buf.readInt(), buf.readByte(), buf.readInt(), buf.readByte()));
				case 3 -> new GraphOp.Disconnect(buf.readInt(), buf.readByte());
				default -> throw new DecoderException("unknown graph edit");
			});
		}
		return ops;
	}

	private static void writeCard(FriendlyByteBuf buf, Card c) {
		buf.writeInt(c.id());
		buf.writeByte(c.type().ordinal());
		buf.writeShort(c.x());
		buf.writeShort(c.y());
		buf.writeUtf(c.name(), Card.MAX_NAME);
		buf.writeBoolean(c.cell() != null);
		if (c.cell() != null) {
			buf.writeByte(c.cell().x()).writeByte(c.cell().y()).writeByte(c.cell().z());
		}
		for (int p : c.params()) buf.writeInt(p);
	}

	private static Card readCard(FriendlyByteBuf buf) {
		int id = buf.readInt();
		CardType type = CardType.byOrdinal(buf.readByte());
		if (type == null) throw new DecoderException("unknown card type");
		int x = buf.readShort();
		int y = buf.readShort();
		String name = buf.readUtf(Card.MAX_NAME);
		Card.Cell cell = buf.readBoolean() ? new Card.Cell(buf.readByte(), buf.readByte(), buf.readByte()) : null;
		List<Integer> params = new ArrayList<>();
		for (int i = 0; i < type.params.size(); i++) params.add(buf.readInt());
		return new Card(id, type, x, y, name, cell, params);
	}
}
