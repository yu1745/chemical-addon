package com.yu1745.chemicaladdon.reactor;

import java.util.List;
import javax.annotation.Nullable;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;

/** Lazy controller proxy, following Create tank capability ownership. No chemistry lives here. */
public class FilterPressPartBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {
    @Nullable private BlockPos master;
    public FilterPressPartBlockEntity(BlockPos pos, BlockState state) { super(AllBlockEntities.FILTER_PRESS_PART.get(), pos, state); }
    @Override public void addBehaviours(List<BlockEntityBehaviour> behaviours) {}
    public void bind(BlockPos pos) {
        if (!pos.equals(master)) { master = pos.immutable(); setChanged(); sendData(); }
    }
    @Nullable public FilterPressBlockEntity getMaster() {
        if (level == null) return null;
        if (master != null && level.isLoaded(master) && level.getBlockEntity(master) instanceof FilterPressBlockEntity press
            && press.isStructureValid() && press.containsPart(worldPosition)) return press;
        for (Direction facing : Direction.Plane.HORIZONTAL)
        for (int d = 0; d < 7; d++) for (int v = -3; v <= 3; v++) for (int u = -3; u <= 3; u++) {
            BlockPos candidate = FilterPressStructure.at(worldPosition, facing, -u, -v, -d);
            if (level.isLoaded(candidate) && level.getBlockEntity(candidate) instanceof FilterPressBlockEntity press
                && press.getFacing() == facing && press.isStructureValid() && press.containsPart(worldPosition)) {
                bind(candidate); return press;
            }
        }
        return null;
    }
    @Override public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
        if (cap != ForgeCapabilities.FLUID_HANDLER && cap != ForgeCapabilities.ITEM_HANDLER) return super.getCapability(cap, side);
        FilterPressBlockEntity press = getMaster();
        if (press == null) return LazyOptional.empty();
        int port = press.portAt(worldPosition, side);
        if (cap == ForgeCapabilities.FLUID_HANDLER && port >= 0 && port <= 2) return press.fluidPort(port).cast();
        if (cap == ForgeCapabilities.ITEM_HANDLER && port == 3) return press.getCakeOutputCapability().cast();
        return LazyOptional.empty();
    }
    @Override public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
        FilterPressBlockEntity press = getMaster();
        if (press != null) return press.addToGoggleTooltip(tooltip, sneaking);
        tooltip.add(Component.translatable("goggles.chemicaladdon.filter_press_incomplete")); return true;
    }
    @Override protected void write(CompoundTag tag, boolean clientPacket) { super.write(tag, clientPacket); if (master != null) tag.put("Controller", NbtUtils.writeBlockPos(master)); }
    @Override protected void read(CompoundTag tag, boolean clientPacket) { super.read(tag, clientPacket); master = tag.contains("Controller") ? NbtUtils.readBlockPos(tag.getCompound("Controller")) : null; }
}
