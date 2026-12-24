package com.yu1745.chemicaladdon.reactor;

import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import com.simibubi.create.AllRecipeTypes;
import com.simibubi.create.content.processing.recipe.ProcessingOutput;
import com.simibubi.create.content.processing.recipe.ProcessingRecipe;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.registries.ForgeRegistries;

/** Breaks anything dug with a pickaxe that Create can crush or mill, giving only what is certain to come out. */
public class JawCrusherBlockEntity extends DrumMillBlockEntity {

	/** ticks at 32 RPM for the present charge; client only */
	private int duration = 1;

	public JawCrusherBlockEntity(BlockPos pos, BlockState state) {
		super(AllBlockEntities.JAW_CRUSHER.get(), pos, state);
	}

	@Override
	@Nullable
	protected ProcessingRecipe<?> recipeFor(ItemStack stack) {
		if (level == null || !(stack.getItem() instanceof BlockItem rock)
			|| !rock.getBlock().defaultBlockState().is(BlockTags.MINEABLE_WITH_PICKAXE)) return null;
		ProcessingRecipe<?> found = null;
		for (AllRecipeTypes type : new AllRecipeTypes[] {AllRecipeTypes.CRUSHING, AllRecipeTypes.MILLING})
			for (var recipe : level.getRecipeManager().getAllRecipesFor(type.getType())) {
				if (!(recipe instanceof ProcessingRecipe<?> breaking) || !breaking.getIngredients().get(0).test(stack)) continue;
				List<ItemStack> sure = results(breaking);
				if (sure.isEmpty() || ForgeRegistries.ITEMS.getKey(sure.get(0).getItem()).getPath().endsWith("_grain")) continue;
				if (recipe.getId().getNamespace().equals(ChemicalAddon.MODID)) return breaking; // ours before Create's for the same rock
				if (found == null) found = breaking;
			}
		return found;
	}

	@Override
	protected List<ItemStack> results(ProcessingRecipe<?> recipe) {
		return recipe.getRollableResults().stream().filter(result -> result.getChance() >= 1).map(ProcessingOutput::getStack).toList();
	}

	@Override
	protected String statusKey(Status status) {
		return "jaw_crusher." + status.name().toLowerCase(Locale.ROOT);
	}

	@Override
	protected Vec3 mouth() {
		return Vec3.atCenterOf(worldPosition).add(Vec3.atLowerCornerOf(front().getNormal()).scale(1.5 + .3)).add(0, -.7, 0);
	}

	/** Rock between the jaws and how far down it is, 0 to 1. */
	ItemStack getCharge() {
		return charge;
	}

	double getProgress() {
		return Math.min(1, progress / duration);
	}

	/** The client moves the rock on between updates. */
	@Override
	public void tick() {
		super.tick();
		if (level != null && level.isClientSide && isWorking()) progress += Math.abs(getSpeed()) / 32;
	}

	@Override
	@OnlyIn(Dist.CLIENT)
	public void tickAudio() {
		// Do not delegate to DrumMillBlockEntity.tickAudio(): crushers must not play mill sounds.
		MachineSounds.hearCrusher(this);
	}

	@Override
	protected void write(CompoundTag tag, boolean clientPacket) {
		super.write(tag, clientPacket);
		if (!clientPacket) return;
		ProcessingRecipe<?> recipe = recipeFor(charge);
		tag.putInt("Duration", recipe == null ? 1 : Math.max(1, recipe.getProcessingDuration()));
	}

	@Override
	protected void read(CompoundTag tag, boolean clientPacket) {
		super.read(tag, clientPacket);
		if (clientPacket) duration = Math.max(1, tag.getInt("Duration"));
	}
}
