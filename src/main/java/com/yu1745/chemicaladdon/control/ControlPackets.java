package com.yu1745.chemicaladdon.control;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import javax.annotation.Nullable;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.control.graph.Graph;
import com.yu1745.chemicaladdon.control.graph.GraphOp;
import com.yu1745.chemicaladdon.control.graph.Reject;
import com.yu1745.chemicaladdon.vessel.VesselBlockEntity;

import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Messages between the wiring editor and the server. */
public final class ControlPackets {

	private static SimpleChannel channel;

	private ControlPackets() {}

	/** The whole graph, on opening and after every change. {@code lastEdit} is the receiver's newest edit it includes. */
	public record GraphSync(BlockPos pos, boolean open, int lastEdit, @Nullable Reject reject, Graph graph) {}

	/** Live state of one card. */
	public record CardValues(int id, boolean missing, boolean paused, boolean controlled, boolean open, int step, int seconds,
		List<Double> outputs) {}

	public record Values(BlockPos pos, boolean running, boolean faulted, boolean assembled, List<CardValues> cards) {}

	/** A group of edits, numbered per opened screen. */
	public record Edit(BlockPos pos, int number, List<GraphOp> ops) {}

	public enum Command { CLOSE, RUN, STOP, TRIGGER }

	public record Action(BlockPos pos, Command command, int card) {}

	public static void register(SimpleChannel c, int firstId) {
		channel = c;
		c.messageBuilder(GraphSync.class, firstId, NetworkDirection.PLAY_TO_CLIENT)
			.encoder((m, b) -> {
				b.writeBlockPos(m.pos);
				b.writeBoolean(m.open);
				b.writeVarInt(m.lastEdit);
				b.writeByte(m.reject == null ? -1 : m.reject.ordinal());
				GraphCodec.write(b, m.graph);
			})
			.decoder(b -> {
				BlockPos pos = b.readBlockPos();
				boolean open = b.readBoolean();
				int edit = b.readVarInt();
				int reject = b.readByte();
				return new GraphSync(pos, open, edit, reject < 0 ? null : Reject.values()[reject], GraphCodec.read(b));
			})
			.consumerMainThread((m, ctx) -> onClient(() -> () -> com.yu1745.chemicaladdon.client.control.ControlScreen.receive(m)))
			.add();
		c.messageBuilder(Values.class, firstId + 1, NetworkDirection.PLAY_TO_CLIENT)
			.encoder(ControlPackets::writeValues)
			.decoder(ControlPackets::readValues)
			.consumerMainThread((m, ctx) -> onClient(() -> () -> com.yu1745.chemicaladdon.client.control.ControlScreen.receive(m)))
			.add();
		c.messageBuilder(Edit.class, firstId + 2, NetworkDirection.PLAY_TO_SERVER)
			.encoder((m, b) -> {
				b.writeBlockPos(m.pos);
				b.writeVarInt(m.number);
				GraphCodec.writeOps(b, m.ops);
			})
			.decoder(b -> new Edit(b.readBlockPos(), b.readVarInt(), GraphCodec.readOps(b)))
			.consumerMainThread((m, ctx) -> onServer(ctx.get().getSender(), m.pos, (p, g) -> g.edit(p, m.number, m.ops)))
			.add();
		c.messageBuilder(Action.class, firstId + 3, NetworkDirection.PLAY_TO_SERVER)
			.encoder((m, b) -> {
				b.writeBlockPos(m.pos);
				b.writeEnum(m.command);
				b.writeInt(m.card);
			})
			.decoder(b -> new Action(b.readBlockPos(), b.readEnum(Command.class), b.readInt()))
			.consumerMainThread((m, ctx) -> onServer(ctx.get().getSender(), m.pos, (p, g) -> {
				switch (m.command) {
					case CLOSE -> g.close(p);
					case RUN -> g.setRunning(p, true);
					case STOP -> g.setRunning(p, false);
					case TRIGGER -> g.trigger(p, m.card);
				}
			}))
			.add();
	}

	public static void toServer(Object message) {
		channel.sendToServer(message);
	}

	static void toPlayer(ServerPlayer player, Object message) {
		if (player.connection != null) channel.send(PacketDistributor.PLAYER.with(() -> player), message);
	}

	private static void onClient(java.util.function.Supplier<DistExecutor.SafeRunnable> action) {
		DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> action.get());
	}

	/** Never loads a chunk for a client: a position that is not loaded is ignored. */
	private static void onServer(@Nullable ServerPlayer player, BlockPos pos, BiConsumer<ServerPlayer, GraphController> action) {
		if (player == null || !player.level().isLoaded(pos)
			|| !(player.level().getBlockEntity(pos) instanceof VesselBlockEntity vessel) || vessel.control() == null) {
			return;
		}
		action.accept(player, vessel.control());
	}

	private static void writeValues(Values m, FriendlyByteBuf b) {
		b.writeBlockPos(m.pos);
		b.writeByte((m.running ? 1 : 0) | (m.faulted ? 2 : 0) | (m.assembled ? 4 : 0));
		b.writeVarInt(m.cards.size());
		for (CardValues v : m.cards) {
			b.writeInt(v.id);
			b.writeByte((v.missing ? 1 : 0) | (v.paused ? 2 : 0) | (v.controlled ? 4 : 0) | (v.open ? 8 : 0));
			b.writeVarInt(v.step);
			b.writeVarInt(v.seconds);
			b.writeByte(v.outputs.size());
			for (double d : v.outputs) b.writeFloat((float) d);
		}
	}

	private static Values readValues(FriendlyByteBuf b) {
		BlockPos pos = b.readBlockPos();
		int flags = b.readByte();
		int n = b.readVarInt();
		if (n < 0 || n > Graph.MAX_CARDS) throw new DecoderException("too many cards");
		List<CardValues> cards = new ArrayList<>(n);
		for (int i = 0; i < n; i++) {
			int id = b.readInt();
			int f = b.readByte();
			int step = b.readVarInt();
			int seconds = b.readVarInt();
			int outs = b.readByte();
			List<Double> out = new ArrayList<>();
			for (int o = 0; o < outs; o++) out.add((double) b.readFloat());
			cards.add(new CardValues(id, (f & 1) != 0, (f & 2) != 0, (f & 4) != 0, (f & 8) != 0, step, seconds, out));
		}
		return new Values(pos, (flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0, cards);
	}
}
