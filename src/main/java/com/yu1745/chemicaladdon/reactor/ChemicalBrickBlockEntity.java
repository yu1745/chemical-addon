package com.yu1745.chemicaladdon.reactor;

import java.util.List;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.FluidStack;
import com.yu1745.chemicaladdon.fluid.Miscibility;
import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;
import com.yu1745.chemicaladdon.vessel.IMasterBound;
import com.yu1745.chemicaladdon.vessel.VesselBlockEntity;

/**
 * Lightweight BE for structural bricks of multiblock vessels (reactor /
 * settling basin). It carries no data of its own; it proxies FLUID_HANDLER
 * and ITEM_HANDLER capabilities to the assembled master controller, following
 * the Create FluidTank pattern (every structural block is a BE that delegates
 * to the controller; master position is stored and validated lazily).
 */
public class ChemicalBrickBlockEntity extends BlockEntity implements IMasterBound,
	com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation {

	@Nullable
	private BlockPos masterPos;

	protected ChemicalBrickBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	public ChemicalBrickBlockEntity(BlockPos pos, BlockState state) {
		this(AllBlockEntities.VESSEL_CASING.get(), pos, state);
	}

	/** Only a port under the controller's graph has something to say. */
	@Override
	public boolean addToGoggleTooltip(java.util.List<net.minecraft.network.chat.Component> tooltip, boolean isPlayerSneaking) {
		return getValidMaster() instanceof VesselBlockEntity vessel && vessel.control() != null
			&& vessel.control().addPartGoggle(tooltip, worldPosition);
	}

	/** Called by the master controller on assembly / disassembly. */
	public void setMaster(@Nullable BlockPos masterPos) {
		this.masterPos = masterPos;
		setChanged();
		// The client must learn the master pointer for client-side lookups (the decant
		// hose renderer scans down through shell bricks to find the reactor). Assembly
		// happens in-view, so push the update out now instead of waiting for a chunk resend.
		if (level instanceof ServerLevel serverLevel) {
			ClientboundBlockEntityDataPacket packet = ClientboundBlockEntityDataPacket.create(this);
			serverLevel.getServer().getPlayerList()
				.broadcast(null, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), 64.0,
					serverLevel.dimension(), packet);
		}
	}

	@Override
	public CompoundTag getUpdateTag() {
		return saveWithoutMetadata(); // carries masterPos to the client on update / chunk send
	}

	@Nullable
	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	/**
	 * The master this brick was last bound to (or {@code null} if it is a stray /
	 * unbound brick). Unlike {@link #getValidMaster()} this returns the position
	 * even after the master disassembles — used by {@code ChemicalBrickBlock.onRemove}
	 * to decide whether a breaking brick is a structural part (notify its master)
	 * or a stray (no-op, must not tear down a neighbouring vessel).
	 */
	@Nullable
	public BlockPos getMasterPos() {
		return masterPos;
	}

	/** Returns the master vessel controller BE if still valid (assembled), else null. */
	@Nullable
	public BlockEntity getValidMaster() {
		if (masterPos == null || level == null) {
			return null;
		}
		BlockEntity master = level.getBlockEntity(masterPos);
		if (master instanceof VesselBlockEntity vessel && vessel.isAssembled()) {
			return vessel;
		}
		return null; // master missing or disassembled -> no capability
	}

	@Override
	public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
		BlockEntity master = getValidMaster();
		if (cap == ForgeCapabilities.ITEM_HANDLER && master instanceof FurnaceControllerBlockEntity furnace) {
			return furnace.getShellItemCapability(worldPosition, side);
		}
		// The vessel's top face never accepts a pipe: expose no FLUID_HANDLER on UP
		// (side + bottom only). A null side is a generic query and still proxies.
		if (cap == ForgeCapabilities.FLUID_HANDLER && side == Direction.UP) {
			return LazyOptional.empty();
		}
		if (cap == ForgeCapabilities.FLUID_HANDLER && side != null && master instanceof ReactorControllerBlockEntity kettle
			&& !(kettle instanceof TowerControllerBlockEntity) && kettle.isAssembled()) {
			return wallPort.cast();
		}
		if (master != null && (cap == ForgeCapabilities.FLUID_HANDLER || cap == ForgeCapabilities.ITEM_HANDLER)) {
			return ((VesselBlockEntity) master).shellCapability(worldPosition, cap, side);
		}
		return super.getCapability(cap, side);
	}

	private LazyOptional<IFluidHandler> wallPort = LazyOptional.of(WallPort::new);

	@Override
	public void invalidateCaps() {
		super.invalidateCaps();
		wallPort.invalidate();
	}

	@Override
	public void reviveCaps() {
		super.reviveCaps();
		wallPort = LazyOptional.of(WallPort::new);
	}

	/**
	 * A pipe on the wall of a sealed kettle draws what is behind it: gas above the liquid surface, otherwise
	 * whatever the kettle gives. The lowest ring always counts as submerged, so that a kettle can be emptied.
	 */
	private final class WallPort implements IFluidHandler {

		@Nullable
		private VesselBlockEntity kettle() {
			return getValidMaster() instanceof VesselBlockEntity kettle ? kettle : null;
		}

		private boolean inGas(VesselBlockEntity kettle) {
			int ring = worldPosition.getY() - kettle.getBlockPos().getY() - kettle.getInteriorBottomRelY();
			return !kettle.isOpen() && ring > 0 && ring + .5 > kettle.getLiquidDepth();
		}

		private List<FluidStack> behind() {
			VesselBlockEntity kettle = kettle();
			if (kettle == null) return List.of();
			List<FluidStack> all = kettle.getFluidPhases();
			return inGas(kettle) ? all.stream().filter(Miscibility::isGas).toList() : all;
		}

		@Override
		public int getTanks() {
			return Math.max(1, behind().size());
		}

		@Override
		public FluidStack getFluidInTank(int i) {
			List<FluidStack> behind = behind();
			return i < behind.size() ? behind.get(i) : FluidStack.EMPTY;
		}

		@Override
		public int getTankCapacity(int i) {
			IFluidHandler whole = whole();
			return whole == null ? 0 : whole.getTankCapacity(0);
		}

		@Override
		public boolean isFluidValid(int i, FluidStack stack) {
			IFluidHandler whole = whole();
			return whole != null && whole.isFluidValid(0, stack);
		}

		@Nullable
		private IFluidHandler whole() {
			VesselBlockEntity kettle = kettle();
			return kettle == null ? null : kettle.getCapability(ForgeCapabilities.FLUID_HANDLER, null).orElse(null);
		}

		@Override
		public int fill(FluidStack stack, FluidAction action) {
			IFluidHandler whole = whole();
			return whole == null ? 0 : whole.fill(stack, action);
		}

		@Override
		public FluidStack drain(FluidStack stack, FluidAction action) {
			IFluidHandler whole = whole();
			return whole == null || !Miscibility.isGas(stack) && inGas(kettle()) ? FluidStack.EMPTY : whole.drain(stack, action);
		}

		@Override
		public FluidStack drain(int max, FluidAction action) {
			IFluidHandler whole = whole();
			if (whole == null) return FluidStack.EMPTY;
			if (!inGas(kettle())) return whole.drain(max, action);
			List<FluidStack> gases = behind();
			if (gases.isEmpty()) return FluidStack.EMPTY;
			FluidStack gas = gases.get(0).copy();
			gas.setAmount(max);
			return whole.drain(gas, action);
		}
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		if (masterPos != null) {
			tag.putLong("masterPos", masterPos.asLong());
		}
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		masterPos = tag.contains("masterPos") ? BlockPos.of(tag.getLong("masterPos")) : null;
	}
}
