package com.yu1745.chemicaladdon.source;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.annotation.Nullable;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.yu1745.chemicaladdon.fluid.Mixture;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;
import com.yu1745.chemicaladdon.registry.AllFluids;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.templates.FluidTank;

/**
 * Hydrochloric acid furnace: hydrogen burns in chlorine and the gas is absorbed in water on the
 * spot, as in the graphite three-in-one furnaces of real plants. H2 + Cl2 → 2 HCl; the acid always
 * leaves at one strength, so pumps carry it without stalling.
 */
public class AcidSynthesizerBlockEntity extends BlockEntity implements IHaveGoggleInformation {

	private static final int STEP_TICKS = 10;
	private static final int CAPACITY = 2000;
	/** one unit: 30 mB hydrogen + 30 mB chlorine (1 mB = 1 mmol) + 20 mB water → 20 mB of 3 mol/kg acid */
	private static final int GAS_PER_UNIT = 30;
	private static final int WATER_PER_UNIT = 20;
	private static final int MAX_UNITS = 3;
	private static FluidStack acid = FluidStack.EMPTY;

	public enum Status {
		NO_HYDROGEN, NO_CHLORINE, NO_WATER, FULL, BURNING
	}

	private final FluidTank hydrogen = tank(AllFluids.HYDROGEN.get().getSource());
	private final FluidTank chlorine = tank(AllFluids.CHLORINE.get().getSource());
	private final FluidTank water = tank(Fluids.WATER);
	private final FluidTank out = new FluidTank(CAPACITY) {
		@Override
		protected void onContentsChanged() {
			setChanged();
		}
	};
	private final LazyOptional<IFluidHandler> feed = LazyOptional.of(FeedPort::new);
	private final LazyOptional<IFluidHandler> outlet = LazyOptional.of(OutletPort::new);
	private Status status = Status.NO_HYDROGEN;

	public AcidSynthesizerBlockEntity(BlockPos pos, BlockState state) {
		super(AllBlockEntities.ACID_SYNTHESIZER.get(), pos, state);
	}

	private FluidTank tank(net.minecraft.world.level.material.Fluid fluid) {
		return new FluidTank(CAPACITY, s -> s.getFluid().isSame(fluid)) {
			@Override
			protected void onContentsChanged() {
				setChanged();
			}
		};
	}

	public Status getStatus() {
		return status;
	}

	public FluidStack getAcid() {
		return out.getFluid();
	}

	private static FluidStack acid(int amount) {
		if (acid.isEmpty()) acid = Mixture.fromDeclaredComposition(1, Map.of("HCl", 2d * GAS_PER_UNIT / WATER_PER_UNIT), 1000, 25, List.of());
		FluidStack stack = acid.copy();
		stack.setAmount(amount);
		return stack;
	}

	void serverTick() {
		if (level.getGameTime() % STEP_TICKS != 0) return;
		int units = Math.min(MAX_UNITS, Math.min(Math.min(hydrogen.getFluidAmount(), chlorine.getFluidAmount()) / GAS_PER_UNIT,
			Math.min(water.getFluidAmount(), out.getSpace()) / WATER_PER_UNIT));
		Status next = units > 0 ? Status.BURNING : hydrogen.getFluidAmount() < GAS_PER_UNIT ? Status.NO_HYDROGEN
			: chlorine.getFluidAmount() < GAS_PER_UNIT ? Status.NO_CHLORINE
			: water.getFluidAmount() < WATER_PER_UNIT ? Status.NO_WATER : Status.FULL;
		if (units > 0) {
			hydrogen.drain(units * GAS_PER_UNIT, IFluidHandler.FluidAction.EXECUTE);
			chlorine.drain(units * GAS_PER_UNIT, IFluidHandler.FluidAction.EXECUTE);
			water.drain(units * WATER_PER_UNIT, IFluidHandler.FluidAction.EXECUTE);
			out.fill(acid(units * WATER_PER_UNIT), IFluidHandler.FluidAction.EXECUTE);
			((ServerLevel) level).sendParticles(ParticleTypes.SOUL_FIRE_FLAME, worldPosition.getX() + .5, worldPosition.getY() + 2.05,
				worldPosition.getZ() + .5, 2 * units, .08, .05, .08, .02);
		}
		boolean lit = units > 0;
		if (getBlockState().getValue(BlockStateProperties.LIT) != lit)
			AcidSynthesizerBlock.setLit(level, worldPosition, lit);
		if (next != status || level.getGameTime() % 40 == 0) {
			status = next;
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	/** Sides and top: both gases and water. */
	private final class FeedPort implements IFluidHandler {
		private final FluidTank[] tanks = {hydrogen, chlorine, water};
		@Override public int getTanks() { return tanks.length; }
		@Override public FluidStack getFluidInTank(int i) { return tanks[i].getFluid(); }
		@Override public int getTankCapacity(int i) { return CAPACITY; }
		@Override public boolean isFluidValid(int i, FluidStack stack) { return tanks[i].isFluidValid(stack); }
		@Override public int fill(FluidStack stack, FluidAction action) {
			for (FluidTank tank : tanks) if (tank.isFluidValid(stack)) return tank.fill(stack, action);
			return 0;
		}
		@Override public FluidStack drain(FluidStack stack, FluidAction action) { return FluidStack.EMPTY; }
		@Override public FluidStack drain(int max, FluidAction action) { return FluidStack.EMPTY; }
	}

	/** Bottom: acid only. */
	private final class OutletPort implements IFluidHandler {
		@Override public int getTanks() { return 1; }
		@Override public FluidStack getFluidInTank(int i) { return out.getFluid(); }
		@Override public int getTankCapacity(int i) { return CAPACITY; }
		@Override public boolean isFluidValid(int i, FluidStack stack) { return false; }
		@Override public int fill(FluidStack stack, FluidAction action) { return 0; }
		@Override public FluidStack drain(FluidStack stack, FluidAction action) { return out.drain(stack, action); }
		@Override public FluidStack drain(int max, FluidAction action) { return out.drain(max, action); }
	}

	@Override
	public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
		if (isUpper()) {
			AcidSynthesizerBlockEntity base = base();
			return base == null || side == Direction.DOWN ? LazyOptional.empty() : base.getCapability(cap, side);
		}
		if (cap == ForgeCapabilities.FLUID_HANDLER) return (side == Direction.DOWN ? outlet : feed).cast();
		return super.getCapability(cap, side);
	}

	@Override
	public void invalidateCaps() {
		super.invalidateCaps();
		feed.invalidate();
		outlet.invalidate();
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		tag.put("Hydrogen", hydrogen.writeToNBT(new CompoundTag()));
		tag.put("Chlorine", chlorine.writeToNBT(new CompoundTag()));
		tag.put("Water", water.writeToNBT(new CompoundTag()));
		tag.put("Acid", out.writeToNBT(new CompoundTag()));
		tag.putInt("Status", status.ordinal());
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		hydrogen.readFromNBT(tag.getCompound("Hydrogen"));
		chlorine.readFromNBT(tag.getCompound("Chlorine"));
		water.readFromNBT(tag.getCompound("Water"));
		out.readFromNBT(tag.getCompound("Acid"));
		status = Status.values()[Math.min(Status.values().length - 1, tag.getInt("Status"))];
	}

	@Override
	public CompoundTag getUpdateTag() {
		return saveWithoutMetadata();
	}

	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	private boolean isUpper() {
		return getBlockState().getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER;
	}

	/** The upper block holds nothing itself; it passes pipes and goggles on to the lower one. */
	@Nullable
	private AcidSynthesizerBlockEntity base() {
		return level != null && level.getBlockEntity(worldPosition.below()) instanceof AcidSynthesizerBlockEntity base && !base.isUpper() ? base : null;
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
		if (isUpper()) {
			AcidSynthesizerBlockEntity base = base();
			return base != null && base.addToGoggleTooltip(tooltip, isPlayerSneaking);
		}
		tooltip.add(Component.literal("    ").append(Component.translatable("goggles.chemicaladdon.acid_synthesizer."
			+ status.name().toLowerCase(Locale.ROOT))).withStyle(status == Status.BURNING ? ChatFormatting.GREEN : ChatFormatting.RED));
		tooltip.add(Component.literal("    ").append(Component.translatable("goggles.chemicaladdon.acid_synthesizer.contents",
			hydrogen.getFluidAmount(), chlorine.getFluidAmount(), water.getFluidAmount(), out.getFluidAmount()))
			.withStyle(ChatFormatting.AQUA));
		return true;
	}

	/** Two blocks tall: absorber below, combustion chamber with windows above; LIT while it burns. */
	public static class AcidSynthesizerBlock extends Block implements net.minecraft.world.level.block.EntityBlock {

		private static final net.minecraft.world.phys.shapes.VoxelShape UPPER_SHAPE = Block.box(1, 0, 1, 15, 16, 15);

		public AcidSynthesizerBlock(Properties properties) {
			super(properties);
			registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false)
				.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER));
		}

		@Override
		protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(BlockStateProperties.LIT, BlockStateProperties.DOUBLE_BLOCK_HALF);
		}

		@Override
		public net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos,
			net.minecraft.world.phys.shapes.CollisionContext context) {
			return half(state) == DoubleBlockHalf.UPPER ? UPPER_SHAPE : net.minecraft.world.phys.shapes.Shapes.block();
		}

		private static DoubleBlockHalf half(BlockState state) {
			return state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF);
		}

		static void setLit(Level level, BlockPos base, boolean lit) {
			for (BlockPos pos : new BlockPos[] {base, base.above()}) {
				BlockState state = level.getBlockState(pos);
				if (state.getBlock() instanceof AcidSynthesizerBlock) level.setBlockAndUpdate(pos, state.setValue(BlockStateProperties.LIT, lit));
			}
		}

		@Nullable
		@Override
		public BlockState getStateForPlacement(BlockPlaceContext context) {
			BlockPos above = context.getClickedPos().above();
			return above.getY() < context.getLevel().getMaxBuildHeight() && context.getLevel().getBlockState(above).canBeReplaced(context)
				? defaultBlockState() : null;
		}

		@Override
		public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
			level.setBlockAndUpdate(pos.above(), state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
		}

		/** Either half goes when the other does; only the lower one drops the item. */
		@Override
		public BlockState updateShape(BlockState state, Direction side, BlockState neighbour, LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
			boolean upper = half(state) == DoubleBlockHalf.UPPER;
			if (side == (upper ? Direction.DOWN : Direction.UP) && (!neighbour.is(this) || half(neighbour) == half(state)))
				return Blocks.AIR.defaultBlockState();
			return super.updateShape(state, side, neighbour, level, pos, neighbourPos);
		}

		@Override
		public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
			if (!level.isClientSide && player.isCreative() && half(state) == DoubleBlockHalf.UPPER && level.getBlockState(pos.below()).is(this))
				level.setBlock(pos.below(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
			super.playerWillDestroy(level, pos, state, player);
		}

		@Override
		public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
			return new AcidSynthesizerBlockEntity(pos, state);
		}

		@Nullable
		@Override
		public <T extends BlockEntity> net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(
			Level level, BlockState state, net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
			return level.isClientSide || half(state) == DoubleBlockHalf.UPPER ? null : (l, p, s, be) -> {
				if (be instanceof AcidSynthesizerBlockEntity furnace) furnace.serverTick();
			};
		}
	}
}
