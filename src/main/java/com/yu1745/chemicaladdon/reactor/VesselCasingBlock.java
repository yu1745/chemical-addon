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
	/**
	 * Chamfered corner of an assembled shell (plans/near-term.md, 倒角成类圆柱): 0 = plain cube,
	 * 1..4 = the outer corner is south-east, south-west, north-west, north-east. Set by the
	 * vessel on assembly for its four vertical corner columns, cleared when it comes apart.
	 */
	public static final IntegerProperty CHAMFER = IntegerProperty.create("chamfer", 0, 4);

	/** Chamfered shape for an outer corner at south-east (+X +Z), in 1/16 block units: the
	 *  triangle x + z <= 16 of the OBJ prism (tools/gen_chamfer_obj.py) in 1 px steps. */
	private static final double[][] CHAMFER_BOXES = new double[16][];

	static {
		for (int i = 0; i < 16; i++) {
			CHAMFER_BOXES[i] = new double[] { 0, 0, i, 16 - i, 16, i + 1 };
		}
	}
	private static final net.minecraft.world.phys.shapes.VoxelShape[] CHAMFER_SHAPES = new net.minecraft.world.phys.shapes.VoxelShape[5];

	static {
		CHAMFER_SHAPES[0] = net.minecraft.world.phys.shapes.Shapes.block();
		for (int corner = 1; corner <= 4; corner++) {
			net.minecraft.world.phys.shapes.VoxelShape shape = net.minecraft.world.phys.shapes.Shapes.empty();
			for (double[] b : CHAMFER_BOXES) {
				double x1 = b[0], z1 = b[2], x2 = b[3], z2 = b[5];
				for (int turn = 1; turn < corner; turn++) {
					// quarter turn clockwise seen from above: (x, z) -> (16 - z, x)
					double nx1 = 16 - z2, nx2 = 16 - z1, nz1 = x1, nz2 = x2;
					x1 = nx1; x2 = nx2; z1 = nz1; z2 = nz2;
				}
				shape = net.minecraft.world.phys.shapes.Shapes.or(shape, Block.box(x1, b[1], z1, x2, b[4], z2));
			}
			CHAMFER_SHAPES[corner] = shape.optimize();
		}
	}

	public VesselCasingBlock(Properties properties, ShellMaterial material) {
		super(properties);
		this.material = material;
		registerDefaultState(defaultBlockState().setValue(CHAMFER, 0));
		if (stageProperty() == CORROSION) {
			registerDefaultState(defaultBlockState().setValue(CORROSION, 0));
		}
	}

	@SuppressWarnings("deprecation")
	@Override
	public net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos,
		net.minecraft.world.phys.shapes.CollisionContext context) {
		return CHAMFER_SHAPES[state.getValue(CHAMFER)];
	}

	@SuppressWarnings("deprecation")
	@Override
	public net.minecraft.world.phys.shapes.VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
		return CHAMFER_SHAPES[state.getValue(CHAMFER)];
	}

	@SuppressWarnings("deprecation")
	@Override
	public boolean useShapeForLightOcclusion(BlockState state) {
		return state.getValue(CHAMFER) != 0;
	}

	/** Block-state property that carries the visible corrosion stage. */
	protected IntegerProperty stageProperty() {
		return CORROSION;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(CHAMFER);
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
