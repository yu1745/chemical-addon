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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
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
			((ServerLevel) level).sendParticles(ParticleTypes.SOUL_FIRE_FLAME, worldPosition.getX() + .5, worldPosition.getY() + 1.3,
				worldPosition.getZ() + .5, 6 * units, .12, .5, .12, .02);
		}
		boolean lit = units > 0;
		if (getBlockState().getValue(BlockStateProperties.LIT) != lit)
			level.setBlockAndUpdate(worldPosition, getBlockState().setValue(BlockStateProperties.LIT, lit));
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

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
		tooltip.add(Component.literal("    ").append(Component.translatable("goggles.chemicaladdon.acid_synthesizer."
			+ status.name().toLowerCase(Locale.ROOT))).withStyle(status == Status.BURNING ? ChatFormatting.GREEN : ChatFormatting.RED));
		tooltip.add(Component.literal("    ").append(Component.translatable("goggles.chemicaladdon.acid_synthesizer.contents",
			hydrogen.getFluidAmount(), chlorine.getFluidAmount(), water.getFluidAmount(), out.getFluidAmount()))
			.withStyle(ChatFormatting.AQUA));
		return true;
	}

	/** The furnace block; LIT while it burns. */
	public static class AcidSynthesizerBlock extends Block implements net.minecraft.world.level.block.EntityBlock {

		public AcidSynthesizerBlock(Properties properties) {
			super(properties);
			registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false));
		}

		@Override
		protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(BlockStateProperties.LIT);
		}

		@Override
		public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
			return new AcidSynthesizerBlockEntity(pos, state);
		}

		@Nullable
		@Override
		public <T extends BlockEntity> net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(
			net.minecraft.world.level.Level level, BlockState state, net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
			return level.isClientSide ? null : (l, p, s, be) -> {
				if (be instanceof AcidSynthesizerBlockEntity furnace) furnace.serverTick();
			};
		}
	}
}
