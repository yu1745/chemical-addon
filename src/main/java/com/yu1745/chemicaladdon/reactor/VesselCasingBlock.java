package com.yu1745.chemicaladdon.reactor;

import java.util.List;

import com.yu1745.chemicaladdon.vessel.ShellMaterial;
import com.yu1745.chemicaladdon.vessel.ShellMaterialSource;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;

/**
 * Opaque casing block of the vessel shell, one registration per
 * {@link ShellMaterial}. Behaves exactly like the other shell blocks; the vessel
 * rates itself by the weakest casing it is built from. Glass, gauges and ports
 * are shell blocks too but carry no casing material. Casings converted from a
 * vanilla block ({@link ShellConversion}) drop and pick as that vanilla block.
 */
public class VesselCasingBlock extends ChemicalBrickBlock implements ShellMaterialSource {

	private final ShellMaterial material;

	public VesselCasingBlock(Properties properties, ShellMaterial material) {
		super(properties);
		this.material = material;
	}

	@Override
	public ShellMaterial shellMaterial() {
		return material;
	}

	@Override
	public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
		ItemStack vanilla = ShellConversion.vanillaOf(state);
		return vanilla != null ? List.of(vanilla) : super.getDrops(state, params);
	}

	@Override
	public ItemStack getCloneItemStack(BlockGetter level, BlockPos pos, BlockState state) {
		ItemStack vanilla = ShellConversion.vanillaOf(state);
		return vanilla != null ? vanilla : super.getCloneItemStack(level, pos, state);
	}
}
