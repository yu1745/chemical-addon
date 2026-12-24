package com.yu1745.chemicaladdon.reactor;

import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;
import com.yu1745.chemicaladdon.registry.AllBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;

/**
 * Unseen body of a machine three blocks across. Its core sits on the axis at the feed end and draws
 * everything; these blocks take up the space, and those round the feed end pass items and pipes on.
 */
public class LargeCasingBlock extends Block implements EntityBlock, LargeCasing {

	/**
	 * Core blocks whose machine fills 3 x 3 x {@link #depth()} blocks from the core towards its facing. A ring gear
	 * runs round the core's own slice; it reaches the outside of the body, so cogwheels beside it drive the machine.
	 * Machines with {@link #hasCrossShaft()} have a shaft through the core instead, coming out at both sides.
	 */
	public interface Core {
		int depth();

		default boolean hasCrossShaft() {
			return false;
		}

		/** Stands upright: the core is the middle of the top storey, depth counts down, and only a shaft from above drives it. */
		default boolean isUpright() {
			return false;
		}
	}

	static final String UNNAMED = "block.chemicaladdon.machine_part";
	private static final int MAX_DEPTH = 4;
	/** offset from the core: along its facing, across (0..2 = -1..1, to its clockwise side) and up (0..2 = -1..1); upright: down, across, and along the facing */
	static final IntegerProperty ALONG = IntegerProperty.create("along", 0, MAX_DEPTH - 1);
	static final IntegerProperty ACROSS = IntegerProperty.create("across", 0, 2);
	static final IntegerProperty UP = IntegerProperty.create("up", 0, 2);

	public LargeCasingBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(BlockStateProperties.HORIZONTAL_FACING, ALONG, ACROSS, UP);
	}

	/** Tooltips name the machine, which they learn from the picked item, rather than an unseen part of it. */
	@Override
	public String getDescriptionId() {
		return UNNAMED;
	}

	/** The gear casings are all in the core's own slice. */
	private static int along(BlockState casing) {
		return casing.hasProperty(ALONG) ? casing.getValue(ALONG) : 0;
	}

	private static BlockPos offset(BlockPos core, BlockState casing, int sign) {
		Direction front = casing.getValue(BlockStateProperties.HORIZONTAL_FACING);
		if (casing.getBlock() instanceof LargeColumnCasingBlock) return core.below(sign * along(casing))
			.relative(front.getClockWise(), sign * (casing.getValue(ACROSS) - 1)).relative(front, sign * (casing.getValue(UP) - 1));
		return core.relative(front, sign * along(casing))
			.relative(front.getClockWise(), sign * (casing.getValue(ACROSS) - 1)).above(sign * (casing.getValue(UP) - 1));
	}

	private static void each(BlockState core, Consumer<BlockState> casing) {
		Direction front = core.getValue(BlockStateProperties.HORIZONTAL_FACING);
		BlockState gear = AllBlocks.LARGE_GEAR_CASING.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, front);
		BlockState base = (((Core) core.getBlock()).isUpright() ? AllBlocks.LARGE_COLUMN_CASING.get() : AllBlocks.LARGE_CASING.get()).defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, front);
		boolean shaft = ((Core) core.getBlock()).hasCrossShaft(), upright = ((Core) core.getBlock()).isUpright();
		for (int along = 0; along < ((Core) core.getBlock()).depth(); along++) for (int across = 0; across < 3; across++) for (int up = 0; up < 3; up++)
			if (shaft && along == 0 && across != 1 && up == 1) casing.accept(AllBlocks.LARGE_SHAFT_CASING.get().defaultBlockState()
				.setValue(BlockStateProperties.HORIZONTAL_FACING, front).setValue(ACROSS, across).setValue(UP, up));
			else if (!shaft && !upright && along == 0 && (across == 1) != (up == 1)) casing.accept(gear.setValue(ACROSS, across).setValue(UP, up));
			else if (along != 0 || across != 1 || up != 1) casing.accept(base.setValue(ALONG, along).setValue(ACROSS, across).setValue(UP, up));
	}

	public static boolean fits(BlockPlaceContext context, BlockState core) {
		boolean[] free = {true};
		each(core, casing -> {
			BlockPos pos = offset(context.getClickedPos(), casing, 1);
			if (!context.getLevel().getBlockState(pos).canBeReplaced() || context.getLevel().isOutsideBuildHeight(pos)) free[0] = false;
		});
		return free[0];
	}

	public static void fill(Level level, BlockPos pos, BlockState core) {
		if (!level.isClientSide) each(core, casing -> {
			BlockPos at = offset(pos, casing, 1);
			if (level.getBlockState(at).canBeReplaced()) level.setBlockAndUpdate(at, casing);
		});
	}

	public static void clear(Level level, BlockPos pos, BlockState core) {
		if (!level.isClientSide) each(core, casing -> {
			BlockPos at = offset(pos, casing, 1);
			if (level.getBlockState(at) == casing) level.removeBlock(at, false);
		});
	}

	/** The core of the large machine this block belongs to, or null. */
	@Nullable
	public static BlockPos coreAt(BlockGetter level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.getBlock() instanceof Core ? pos : state.getBlock() instanceof LargeCasing ? core(level, pos, state) : null;
	}

	@Nullable
	static BlockPos core(BlockGetter level, BlockPos pos, BlockState casing) {
		BlockPos core = offset(pos, casing, -1);
		BlockState state = level.getBlockState(core);
		return state.getBlock() instanceof Core && state.getValue(BlockStateProperties.HORIZONTAL_FACING)
			== casing.getValue(BlockStateProperties.HORIZONTAL_FACING) ? core : null;
	}

	static void brokenBy(Level level, BlockPos pos, BlockState state, Player player) {
		BlockPos core = core(level, pos, state);
		if (core != null && !level.isClientSide) level.destroyBlock(core, !player.isCreative());
	}

	static void removed(Level level, BlockPos pos, BlockState state) {
		if (level.isClientSide) return;
		BlockPos core = core(level, pos, state);
		if (core != null) level.destroyBlock(core, true);
	}

	@Override
	public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		super.playerWillDestroy(level, pos, state, player);
		brokenBy(level, pos, state, player);
	}

	@Override
	public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
		super.onRemove(state, level, pos, next, moving);
		if (!next.is(this)) removed(level, pos, state);
	}

	@Override
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.INVISIBLE;
	}

	@Override
	public float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
		return 1;
	}

	@Override
	public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
		return true;
	}

	@Override
	public ItemStack getCloneItemStack(BlockState state, HitResult target, BlockGetter level, BlockPos pos, Player player) {
		BlockPos core = core(level, pos, state);
		return core == null ? ItemStack.EMPTY : new ItemStack(level.getBlockState(core).getBlock());
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new Entity(pos, state);
	}

	public static class Entity extends BlockEntity implements IHaveGoggleInformation {

		public Entity(BlockPos pos, BlockState state) {
			super(AllBlockEntities.LARGE_CASING.get(), pos, state);
		}

		@Nullable
		private BlockEntity coreEntity() {
			BlockPos core = level == null ? null : core(level, worldPosition, getBlockState());
			return core == null ? null : level.getBlockEntity(core);
		}

		@Override
		public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
			if (along(getBlockState()) == 0) {
				BlockEntity core = coreEntity();
				if (core != null) return core.getCapability(cap, side);
			}
			return LazyOptional.empty();
		}

		@Override
		public boolean addToGoggleTooltip(java.util.List<Component> tooltip, boolean isPlayerSneaking) {
			return coreEntity() instanceof IHaveGoggleInformation core && core.addToGoggleTooltip(tooltip, isPlayerSneaking);
		}
	}
}
