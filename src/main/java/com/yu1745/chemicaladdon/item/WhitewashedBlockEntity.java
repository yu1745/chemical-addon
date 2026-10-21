package com.yu1745.chemicaladdon.item;

import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Remembers the block under the lime wash so washing or breaking gives it back. */
public class WhitewashedBlockEntity extends BlockEntity {

	private BlockState original = Blocks.STONE.defaultBlockState();

	public WhitewashedBlockEntity(BlockPos pos, BlockState state) {
		super(AllBlockEntities.WHITEWASHED.get(), pos, state);
	}

	public BlockState getOriginal() {
		return original;
	}

	public void setOriginal(BlockState original) {
		this.original = original;
		setChanged();
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		tag.put("Original", NbtUtils.writeBlockState(original));
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		if (tag.contains("Original")) {
			var lookup = level != null ? level.holderLookup(Registries.BLOCK)
				: net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup();
			original = NbtUtils.readBlockState(lookup, tag.getCompound("Original"));
		}
	}
}
