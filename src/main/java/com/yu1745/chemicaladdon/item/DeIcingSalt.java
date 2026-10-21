package com.yu1745.chemicaladdon.item;

import com.yu1745.chemicaladdon.registry.AllItems;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

/**
 * Calcium chloride (and bittern magnesium chloride) as de-icing salt (L4/L6 product, plans/near-term.md 产品的独有优势):
 * scattering one on a block melts snow layers, snow and ice in a 7×7 patch around it
 * (three blocks deep), instead of digging them out one by one. The salted patch
 * then stays clear for {@link #PROTECT_TICKS} (one game day): it is re-thawed
 * every {@link #RECHECK_TICKS} while loaded, so new snow or ice does not stay.
 */
public final class DeIcingSalt {

	public static final int RADIUS = 3;
	public static final long PROTECT_TICKS = 24000;
	private static final int RECHECK_TICKS = 100;

	private DeIcingSalt() {
	}

	/** Melt the patch around {@code pos}; returns how many blocks thawed. */
	public static int melt(Level level, BlockPos pos) {
		int thawed = 0;
		for (BlockPos p : BlockPos.betweenClosed(pos.offset(-RADIUS, -1, -RADIUS), pos.offset(RADIUS, 1, RADIUS))) {
			BlockState state = level.getBlockState(p);
			if (state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.POWDER_SNOW)) {
				level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
				thawed++;
			} else if (state.is(Blocks.ICE) || state.is(Blocks.FROSTED_ICE)) {
				level.setBlock(p, Blocks.WATER.defaultBlockState(), 3);
				thawed++;
			}
		}
		if (thawed > 0) {
			level.playSound(null, pos, SoundEvents.SAND_PLACE, SoundSource.BLOCKS, 0.8f, 1.4f);
		}
		return thawed;
	}

	public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
		if (!event.getItemStack().is(AllItems.CALCIUM_CHLORIDE.get()) && !event.getItemStack().is(AllItems.MAGNESIUM_CHLORIDE.get())) {
			return;
		}
		Level level = event.getLevel();
		if (level.isClientSide || melt(level, event.getPos()) == 0) {
			return; // nothing to thaw: the salt keeps its normal use (feeding a vessel)
		}
		if (level instanceof ServerLevel server) {
			Salted.of(server).add(event.getPos(), level.getGameTime() + PROTECT_TICKS);
		}
		if (!event.getEntity().getAbilities().instabuild) {
			event.getItemStack().shrink(1);
		}
		event.setCanceled(true);
		event.setCancellationResult(InteractionResult.SUCCESS);
	}

	/** Keep salted patches clear until they expire. */
	public static void onLevelTick(TickEvent.LevelTickEvent event) {
		if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)
			|| level.getGameTime() % RECHECK_TICKS != 0) {
			return;
		}
		Salted salted = level.getDataStorage().get(Salted::load, Salted.ID);
		if (salted != null) salted.tick(level);
	}

	/** Salted patch centres and their expiry game time, per dimension. */
	public static final class Salted extends SavedData {
		static final String ID = "chemicaladdon_deicing";
		private final java.util.Map<BlockPos, Long> patches = new java.util.HashMap<>();

		public static Salted of(ServerLevel level) {
			return level.getDataStorage().computeIfAbsent(Salted::load, Salted::new, ID);
		}

		static Salted load(CompoundTag tag) {
			Salted s = new Salted();
			for (net.minecraft.nbt.Tag t : tag.getList("Patches", 10)) {
				CompoundTag p = (CompoundTag) t;
				s.patches.put(BlockPos.of(p.getLong("Pos")), p.getLong("Until"));
			}
			return s;
		}

		public void add(BlockPos pos, long until) {
			patches.put(pos.immutable(), until);
			setDirty();
		}

		public boolean protects(BlockPos pos) {
			return patches.containsKey(pos);
		}

		void tick(ServerLevel level) {
			long now = level.getGameTime();
			if (patches.values().removeIf(until -> until <= now)) setDirty();
			for (BlockPos pos : patches.keySet()) {
				if (level.isLoaded(pos)) melt(level, pos);
			}
		}

		@Override
		public CompoundTag save(CompoundTag tag) {
			ListTag list = new ListTag();
			patches.forEach((pos, until) -> {
				CompoundTag p = new CompoundTag();
				p.putLong("Pos", pos.asLong());
				p.putLong("Until", until);
				list.add(p);
			});
			tag.put("Patches", list);
			return tag;
		}
	}
}
