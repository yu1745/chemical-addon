package com.yu1745.chemicaladdon.reactor;

import java.util.List;

import com.yu1745.chemicaladdon.vessel.ShellMaterial;
import com.yu1745.chemicaladdon.vessel.ShellMaterialSource;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.storage.loot.LootParams;

/**
 * Opaque casing block of the vessel shell, one registration per
 * {@link ShellMaterial}. Behaves exactly like the other shell blocks; the vessel
 * rates itself by the weakest casing it is built from. Glass, gauges and ports
 * are shell blocks too but carry no casing material. Casings converted from a
 * vanilla block ({@link ShellConversion}) drop and pick as that vanilla block.
 *
 * <p>Corrosion is per block: {@link #corrosionStage} 0..3 shown as an overlay
 * (rust on steel, a pale etch on brick; copper overrides it with its vanilla
 * oxidation stage). Using the material's repair item lowers it by one.
 */
public class VesselCasingBlock extends ChemicalBrickBlock implements ShellMaterialSource {

	private final ShellMaterial material;

	public static final IntegerProperty CORROSION = IntegerProperty.create("corrosion", 0, 3);

	public VesselCasingBlock(Properties properties, ShellMaterial material) {
		super(properties);
		this.material = material;
		if (stageProperty() == CORROSION) {
			registerDefaultState(defaultBlockState().setValue(CORROSION, 0));
		}
	}

	/** Block-state property that carries the visible corrosion stage. */
	protected IntegerProperty stageProperty() {
		return CORROSION;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		if (stageProperty() == CORROSION) {
			builder.add(CORROSION);
		}
	}

	public int corrosionStage(BlockState state) {
		return state.getValue(stageProperty());
	}

	public BlockState withCorrosionStage(BlockState state, int stage) {
		return state.setValue(stageProperty(), Math.max(0, Math.min(3, stage)));
	}

	/** Item that patches one corrosion stage of this material. */
	protected boolean isRepairItem(ItemStack stack) {
		return switch (material) {
			case COPPER -> stack.getItem() instanceof net.minecraft.world.item.AxeItem;
			case ACID_BRICK -> stack.is(net.minecraft.world.item.Items.BRICK);
			case STEEL -> stack.is(net.minecraft.world.item.Items.IRON_INGOT);
		};
	}

	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
		BlockHitResult hit) {
		ItemStack held = player.getItemInHand(hand);
		if (corrosionStage(state) == 0 || !isRepairItem(held)) {
			return super.use(state, level, pos, player, hand, hit);
		}
		if (!level.isClientSide) {
			level.setBlock(pos, withCorrosionStage(state, corrosionStage(state) - 1), Block.UPDATE_ALL);
			if (held.isDamageableItem()) {
				held.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
			} else if (!player.getAbilities().instabuild) {
				held.shrink(1);
			}
			level.playSound(null, pos, material == ShellMaterial.COPPER ? SoundEvents.AXE_SCRAPE
				: SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.6f, 1.2f);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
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
