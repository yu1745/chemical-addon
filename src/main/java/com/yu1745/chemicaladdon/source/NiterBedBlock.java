package com.yu1745.chemicaladdon.source;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.registry.AllItems;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Niter bed (plans/near-term.md 原料来源 · 硝石): a heap of earth and rotting
 * matter. Feed it organic waste; with time the feed rots into a white crust of
 * crude niter (calcium nitrate), which a shovel scrapes off.
 */
public class NiterBedBlock extends Block {

	public static final IntegerProperty FEED = IntegerProperty.create("feed", 0, 4);
	public static final IntegerProperty CRUST = IntegerProperty.create("crust", 0, 4);
	public static final TagKey<Item> NITER_FEED = ItemTags.create(new ResourceLocation(ChemicalAddon.MODID, "niter_feed"));
	/** Chance per random tick that one feed turns into a crust stage (~4 game days per harvest at 1/3). */
	public static final float ROT_CHANCE = 1 / 3f;

	public NiterBedBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(FEED, 0).setValue(CRUST, 0));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FEED, CRUST);
	}

	@Override
	public boolean isRandomlyTicking(BlockState state) {
		return state.getValue(FEED) > 0 && state.getValue(CRUST) < 4;
	}

	@Override
	public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (random.nextFloat() < ROT_CHANCE) {
			rot(level, pos);
		}
	}

	/** One feed rots into one crust stage. */
	public static boolean rot(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof NiterBedBlock) || state.getValue(FEED) == 0 || state.getValue(CRUST) == 4) {
			return false;
		}
		level.setBlock(pos, state.setValue(FEED, state.getValue(FEED) - 1).setValue(CRUST, state.getValue(CRUST) + 1), 3);
		return true;
	}

	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
		BlockHitResult hit) {
		ItemStack held = player.getItemInHand(hand);
		if (held.is(ItemTags.SHOVELS)) {
			if (state.getValue(CRUST) < 4) {
				if (!level.isClientSide) {
					player.displayClientMessage(Component.translatable("block.chemicaladdon.niter_bed.not_ready",
						state.getValue(CRUST), 4), true);
				}
				return InteractionResult.sidedSuccess(level.isClientSide);
			}
			if (!level.isClientSide) {
				level.setBlock(pos, state.setValue(CRUST, 0), 3);
				Block.popResourceFromFace(level, pos, hit.getDirection(), new ItemStack(AllItems.CRUDE_NITER.get()));
				held.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
				level.playSound(null, pos, SoundEvents.SAND_BREAK, SoundSource.BLOCKS, 1f, 1f);
			}
			return InteractionResult.sidedSuccess(level.isClientSide);
		}
		if (held.is(NITER_FEED) && state.getValue(FEED) < 4) {
			if (!level.isClientSide) {
				level.setBlock(pos, state.setValue(FEED, state.getValue(FEED) + 1), 3);
				if (!player.getAbilities().instabuild) {
					held.shrink(1);
				}
				level.playSound(null, pos, SoundEvents.COMPOSTER_FILL, SoundSource.BLOCKS, 1f, 1f);
				((ServerLevel) level).sendParticles(ParticleTypes.COMPOSTER, pos.getX() + .5, pos.getY() + 1.05, pos.getZ() + .5,
					6, .3, 0, .3, 0);
			}
			return InteractionResult.sidedSuccess(level.isClientSide);
		}
		return InteractionResult.PASS;
	}
}
