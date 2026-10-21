package com.yu1745.chemicaladdon.source;

import java.util.ArrayList;
import java.util.List;

import com.mojang.datafixers.util.Pair;
import com.yu1745.chemicaladdon.ChemicalAddon;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

/**
 * Villages grow a small niter yard (plans/near-term.md 原料来源 · 硝石): the
 * {@code chemicaladdon:village/niter_yard} piece (tools/gen_village_niter.py) is
 * added to every vanilla village's house pool before worlds generate.
 */
public final class VillageNiterYards {

	private static final String[] VILLAGES = { "plains", "desert", "savanna", "snowy", "taiga" };
	/** Pool weight; vanilla small houses sit around 2–3 each. */
	public static final int WEIGHT = 2;
	public static final String PIECE = ChemicalAddon.MODID + ":village/niter_yard";

	private VillageNiterYards() {
	}

	public static void onServerAboutToStart(ServerAboutToStartEvent event) {
		var access = event.getServer().registryAccess();
		var pools = access.registryOrThrow(Registries.TEMPLATE_POOL);
		for (String village : VILLAGES) {
			StructureTemplatePool pool = pools.get(new ResourceLocation("minecraft", "village/" + village + "/houses"));
			if (pool != null) {
				add(pool, StructurePoolElement.legacy(PIECE).apply(StructureTemplatePool.Projection.RIGID), WEIGHT);
			}
		}
	}

	/** True when {@code pool} already offers the niter yard (tests, and to stay idempotent across restarts). */
	public static boolean offers(StructureTemplatePool pool) {
		List<Pair<StructurePoolElement, Integer>> raw = ObfuscationReflectionHelper.getPrivateValue(
			StructureTemplatePool.class, pool, "f_210559_");
		return raw.stream().anyMatch(p -> p.getFirst().toString().contains(PIECE));
	}

	private static void add(StructureTemplatePool pool, StructurePoolElement element, int weight) {
		if (offers(pool)) {
			return;
		}
		ObjectArrayList<StructurePoolElement> templates = ObfuscationReflectionHelper.getPrivateValue(
			StructureTemplatePool.class, pool, "f_210560_");
		for (int i = 0; i < weight; i++) {
			templates.add(element);
		}
		List<Pair<StructurePoolElement, Integer>> raw = new ArrayList<>(ObfuscationReflectionHelper.<List<Pair<StructurePoolElement, Integer>>, StructureTemplatePool>getPrivateValue(
			StructureTemplatePool.class, pool, "f_210559_"));
		raw.add(Pair.of(element, weight));
		ObfuscationReflectionHelper.setPrivateValue(StructureTemplatePool.class, pool, raw, "f_210559_");
	}
}
