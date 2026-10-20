package com.yu1745.chemicaladdon.source;

import com.yu1745.chemicaladdon.registry.AllItems;

import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraftforge.event.village.VillagerTradesEvent;

/** L1 early salt (plans/near-term.md 原料来源): novice fishermen sell rock salt for curing their catch. */
public final class SaltTrades {

	private SaltTrades() {
	}

	/** One emerald for four rock salt; restocks like other novice trades. */
	public static final VillagerTrades.ItemListing FISHERMAN_SALT = new VillagerTrades.ItemListing() {
		@Override
		public MerchantOffer getOffer(Entity trader, RandomSource random) {
			return new MerchantOffer(new ItemStack(Items.EMERALD), new ItemStack(AllItems.ROCK_SALT.get(), 4), 12, 2, 0.05f);
		}
	};

	public static void onVillagerTrades(VillagerTradesEvent event) {
		if (event.getType() == VillagerProfession.FISHERMAN) {
			event.getTrades().get(1).add(FISHERMAN_SALT);
		}
	}
}
