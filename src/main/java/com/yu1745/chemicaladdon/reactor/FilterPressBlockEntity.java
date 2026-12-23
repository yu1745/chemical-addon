package com.yu1745.chemicaladdon.reactor;

import java.util.List;
import javax.annotation.Nullable;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.yu1745.chemicaladdon.composition.Chemistry;
import com.yu1745.chemicaladdon.composition.parity.KernelSolutionState;
import com.yu1745.chemicaladdon.fluid.Mixture;
import com.yu1745.chemicaladdon.fluid.SolidColors;
import com.yu1745.chemicaladdon.item.MixedResidueItem;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;
import com.yu1745.chemicaladdon.registry.AllBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.items.ItemStackHandler;
import net.createmod.catnip.animation.LerpedFloat;

/** Engine-backed batch filter. The input is locked while the screw holds the batch. */
public class FilterPressBlockEntity extends KineticBlockEntity implements IHaveGoggleInformation {
    public enum Phase { IDLE, CLOSING, HOLD_FILTERING, OPENING, DISCHARGING }
    public static final int INPUT_CAPACITY = 4000, WASH_CAPACITY = 4000, OUTPUT_CAPACITY = 8000;
    private final ReactorTank input = new ReactorTank(INPUT_CAPACITY, this::contentsChanged);
    private final ReactorTank wash = new ReactorTank(WASH_CAPACITY, this::contentsChanged);
    private final ReactorTank output = new ReactorTank(OUTPUT_CAPACITY, this::contentsChanged);
    private final ItemStackHandler items = inventory();
    private final ItemStackHandler pendingCake = inventory();
    private final FilteringLogic logic = new FilteringLogic();
    private Phase phase = Phase.IDLE;
    private float phaseProgress, extension, previousExtension;
    private final LerpedFloat clientExtension = LerpedFloat.linear().startWithValue(0);
    private final LerpedFloat clientProgress = LerpedFloat.linear().startWithValue(0);
    private int size, portGeneration, timer;
    private boolean assembled, dirty = true, scanning, syncNeeded, awaitingChunks;
    private float pinnedSpeed = -1;
    private LazyOptional<IFluidHandler> feedCap = LazyOptional.of(() -> port(input, 0, portGeneration));
    private LazyOptional<IFluidHandler> washCap = LazyOptional.of(() -> port(wash, 1, portGeneration));
    private LazyOptional<IFluidHandler> filtrateCap = LazyOptional.of(() -> port(output, 2, portGeneration));
    private LazyOptional<IItemHandler> cakeCap = LazyOptional.of(() -> cakePort(portGeneration));

    public FilterPressBlockEntity(BlockPos pos, BlockState state) { super(AllBlockEntities.FILTER_PRESS.get(), pos, state); }
    private ItemStackHandler inventory() {
        return new ItemStackHandler(9) { @Override protected void onContentsChanged(int slot) { contentsChanged(); } };
    }
    private void contentsChanged() { setChanged(); syncNeeded = true; }
    public Direction getFacing() { return getBlockState().getValue(FilterPressBlock.HORIZONTAL_FACING); }
    public ReactorTank getInput() { return input; }
    public ReactorTank getWash() { return wash; }
    public ReactorTank getOutput() { return output; }
    public ItemStackHandler getItems() { return items; }
    public ItemStackHandler getPendingCake() { return pendingCake; }
    public int getFilterSize() { return size; }
    public int getFilterArea() { return size * size; }
    public Phase getCyclePhase() { return phase; }
    public float getProgress() { return phaseProgress; }
    public float getProgress(float partialTicks) { return level != null && level.isClientSide ? clientProgress.getValue(partialTicks) : phaseProgress; }
    public float getPlatenExtension() { return extension; }
    public float getPlatenExtension(float partialTicks) { return level != null && level.isClientSide ? clientExtension.getValue(partialTicks) : Mth.lerp(partialTicks, previousExtension, extension); }
    public boolean isRunning() {
        float spd = pinnedSpeed >= 0 ? pinnedSpeed : Math.abs(getSpeed());
        return isStructureValid() && spd > 0 && !isOverStressed();
    }
    /** ARGB tint derived from the active slurry/cake solid, falling back to warm mineral cream. */
    public int getCakeColor() {
        int fallback = 0xFFC8B496;
        for (int i = 0; i < pendingCake.getSlots(); i++) {
            var stack = pendingCake.getStackInSlot(i);
            if (!stack.isEmpty()) {
                var solids = MixedResidueItem.engineSolids(stack);
                if (!solids.isEmpty()) return blendSolidColor(solids);
            }
        }
        for (var fluid : input.getFluids()) {
            var state = Mixture.engineSolution(fluid);
            if (state != null && !state.solids().isEmpty()) return blendSolidColor(state.solids());
        }
        return fallback;
    }
    private static int blendSolidColor(List<KernelSolutionState.SolidPhase> solids) {
        double total = 0, r = 0, g = 0, b = 0;
        for (var sp : solids) {
            if (sp.mol() <= 0) continue;
            var id = ResourceLocation.tryParse(sp.speciesId());
            int c = id != null ? SolidColors.of(id) : 0xFFC8B496;
            r += ((c >> 16) & 0xFF) * sp.mol();
            g += ((c >> 8) & 0xFF) * sp.mol();
            b += (c & 0xFF) * sp.mol();
            total += sp.mol();
        }
        if (total <= 0) return 0xFFC8B496;
        return 0xFF000000 | (Mth.clamp((int) Math.round(r / total), 0, 255) << 16)
            | (Mth.clamp((int) Math.round(g / total), 0, 255) << 8)
            | Mth.clamp((int) Math.round(b / total), 0, 255);
    }
    public int getFiltrateColor() {
        return 0xFFA2DCF0;
    }
    /** Normalized slurry fill level [0..1] in the chamber, used to drive the visible liquid surface. */
    public float getSlurryFill() {
        int cap = Math.max(1, INPUT_CAPACITY * Math.max(1, getFilterArea()));
        return Mth.clamp((float) input.getTotalAmount() / cap, 0f, 1f);
    }
    /** Murky translucent slurry tint blending solution colour with the active suspended solid colour. */
    public int getSlurryColor() {
        int base = getFiltrateColor();
        int solid = getCakeColor();
        int r = (int) (((base >> 16) & 0xFF) * 0.45 + ((solid >> 16) & 0xFF) * 0.55);
        int g = (int) (((base >> 8) & 0xFF) * 0.45 + ((solid >> 8) & 0xFF) * 0.55);
        int b = (int) ((base & 0xFF) * 0.45 + (solid & 0xFF) * 0.55);
        return 0xFF000000 | (Mth.clamp(r, 0, 255) << 16) | (Mth.clamp(g, 0, 255) << 8) | Mth.clamp(b, 0, 255);
    }
    public void pinSpeedForTest(float speed) { pinnedSpeed = Math.max(0, speed); }

    public void structureChanged() {
        dirty = true;
        resetPorts(); // A cached pipe endpoint must not survive a topology change.
    }
    public boolean isStructureValid() {
        if (level == null || isRemoved()) return false;
        if (level.isClientSide) return assembled;
        if (scanning) return assembled;
        if (awaitingChunks && FilterPressStructure.loaded(level, worldPosition, getFacing(), 5)) dirty = true;
        if (assembled && !FilterPressStructure.loaded(level, worldPosition, getFacing(), size)) {
            if (!dirty) resetPorts();
            dirty = true;
            return false;
        }
        if (dirty) {
            scanning = true;
            int found = FilterPressStructure.detect(level, worldPosition, getFacing());
            awaitingChunks = found == 0 && !FilterPressStructure.loaded(level, worldPosition, getFacing(), 5);
            boolean wasAssembled = assembled;
            int oldSize = size;
            boolean changed = assembled != (found != 0) || found != 0 && size != found;
            assembled = found != 0;
            if (assembled) {
                size = found;
                updateCapacities();
                bindParts();
            } else if (wasAssembled && oldSize > 0) {
                releaseScreens(oldSize);
            }
            dirty = false;
            scanning = false;
            if (changed) {
                resetPorts();
                if (hasNetwork()) getOrCreateNetwork().updateStressFor(this, calculateStressApplied());
                contentsChanged();
                sendData();
                invalidateRenderBoundingBox();
            }
        }
        return assembled;
    }
    private void updateCapacities() {
        int area = Math.max(1, getFilterArea());
        // setCapacity does not discard inventory. An overfull rebuilt chamber
        // rejects further filling/processing until its nominal room is available.
        input.setCapacity(INPUT_CAPACITY * area);
        wash.setCapacity(WASH_CAPACITY * area);
        output.setCapacity(OUTPUT_CAPACITY * area);
    }
    private void bindParts() {
        int r = (size + 1) / 2;
        int bottom = FilterPressStructure.height(size) - 1;
        for (int d = 0; d <= bottom; d++) for (int v = -r; v <= r; v++) for (int u = -r; u <= r; u++) {
            BlockPos pos = FilterPressStructure.at(worldPosition, getFacing(), u, v, d);
            if (level.getBlockEntity(pos) instanceof FilterPressPartBlockEntity part) part.bind(worldPosition);
            BlockState state = level.getBlockState(pos);
            if (state.hasProperty(FilterPressPartBlock.ROLE)) {
                var role = FilterPressPartBlock.Role.PLAIN;
                if (Math.abs(u) == r || Math.abs(v) == r) {
                    role = Math.abs(v) == r ? FilterPressPartBlock.Role.HORIZONTAL : FilterPressPartBlock.Role.VERTICAL;
                    if (Math.abs(v) == r && Math.abs(u) == r)
                        role = v > 0 ? (u > 0 ? FilterPressPartBlock.Role.TOP_RIGHT : FilterPressPartBlock.Role.TOP_LEFT)
                            : (u > 0 ? FilterPressPartBlock.Role.BOTTOM_RIGHT : FilterPressPartBlock.Role.BOTTOM_LEFT);
                    if (u == -r && v == 0 && d == bottom - 1) role = FilterPressPartBlock.Role.FEED;
                    if (u == r && v == 0 && d == bottom - 1) role = FilterPressPartBlock.Role.WASH;
                    if (u == 0 && v == -r && d == bottom - 1) role = FilterPressPartBlock.Role.FILTRATE;
                }
                boolean hideStatic = state.is(AllBlocks.FILTER_PRESS_SCREEN.get())
                    || state.is(AllBlocks.FILTER_PRESS_FRAME.get());
                if (state.getValue(FilterPressPartBlock.ROLE) != role
                    || state.getValue(FilterPressPartBlock.FACING) != getFacing()
                    || state.getValue(FilterPressPartBlock.ASSEMBLED) != hideStatic)
                    level.setBlock(pos, state.setValue(FilterPressPartBlock.ROLE, role)
                        .setValue(FilterPressPartBlock.FACING, getFacing())
                        .setValue(FilterPressPartBlock.ASSEMBLED, hideStatic), 2);
            }
        }
    }
    public void releaseScreens(int targetSize) {
        if (level == null || level.isClientSide || targetSize <= 0) return;
        int r = (targetSize + 1) / 2;
        int h = FilterPressStructure.height(targetSize);
        for (int d = 0; d < h; d++) for (int v = -r; v <= r; v++) for (int u = -r; u <= r; u++) {
            BlockPos pos = FilterPressStructure.at(worldPosition, getFacing(), u, v, d);
            if (!level.isLoaded(pos)) continue;
            BlockState state = level.getBlockState(pos);
            if ((state.is(AllBlocks.FILTER_PRESS_SCREEN.get()) || state.is(AllBlocks.FILTER_PRESS_FRAME.get()))
                && state.getValue(FilterPressPartBlock.ASSEMBLED))
                level.setBlock(pos, state.setValue(FilterPressPartBlock.ASSEMBLED, false), 2);
        }
    }
    public boolean containsPart(BlockPos pos) {
        var delta = pos.subtract(worldPosition);
        int d = -delta.getY();
        int v = delta.getX() * getFacing().getStepX() + delta.getZ() * getFacing().getStepZ();
        Direction across = getFacing().getCounterClockWise();
        int u = delta.getX() * across.getStepX() + delta.getZ() * across.getStepZ();
        int r = (size + 1) / 2;
        int bottom = FilterPressStructure.height(size) - 1;
        return d >= 0 && d <= bottom && Math.abs(u) <= r && Math.abs(v) <= r;
    }
    /** Returns the sole externally reachable face for each process connection. */
    public int portAt(BlockPos pos, @Nullable Direction side) {
        if (!isStructureValid()) return -1;
        int r = (size + 1) / 2;
        int bottom = FilterPressStructure.height(size) - 1;
        if (pos.equals(FilterPressStructure.at(worldPosition, getFacing(), -r, 0, bottom - 1)) && side == getFacing().getClockWise()) return 0;
        if (pos.equals(FilterPressStructure.at(worldPosition, getFacing(), r, 0, bottom - 1)) && side == getFacing().getCounterClockWise()) return 1;
        if (pos.equals(FilterPressStructure.at(worldPosition, getFacing(), 0, -r, bottom - 1)) && side == getFacing().getOpposite()) return 2;
        if (pos.equals(FilterPressStructure.at(worldPosition, getFacing(), 0, 0, bottom)) && side == Direction.DOWN) return 3;
        return -1;
    }
    @Override public float calculateStressApplied() {
        lastStressApplied = assembled ? 8f * Math.max(1, getFilterArea()) : 0;
        return lastStressApplied;
    }
    @Override public void tick() {
        super.tick();
        previousExtension = extension;
        if (level == null) return;
        if (level.isClientSide) { clientExtension.tickChaser(); clientProgress.tickChaser(); return; }
        boolean valid = isStructureValid();
        float speed = pinnedSpeed >= 0 ? pinnedSpeed : Math.abs(getSpeed());
        if (valid && speed > 0 && !isOverStressed()) {
            float step = Math.min(4, speed / 32f);
            switch (phase) {
                case IDLE -> {
                    if (empty(pendingCake) && FilteringLogic.canProcess(level, input, output, wash, pendingCake)) {
                        phase = Phase.CLOSING;
                        phaseProgress = 0;
                    }
                }
                case CLOSING -> {
                    phaseProgress = advance(phaseProgress, step / 40);
                    extension = phaseProgress;
                    if (phaseProgress >= 1) next(Phase.HOLD_FILTERING);
                }
                case HOLD_FILTERING -> {
                    if (timer % FilteringLogic.TICK_INTERVAL == 0) {
                        // Area controls filtration flux, not mechanical travel. A full
                        // chamber takes the same hold time at all sizes; an equal small
                        // charge passes a larger screen faster (10 tick process quantum).
                        float filtrationRate = FilteringLogic.hasSuspended(input)
                            ? step * INPUT_CAPACITY * getFilterArea() / Math.max(1, input.getTotalAmount()) : step;
                        boolean done = logic.tick(level, input, output, wash, pendingCake, worldPosition, filtrationRate);
                        phaseProgress = logic.getProgress();
                        if (done) next(Phase.OPENING);
                    }
                }
                case OPENING -> {
                    phaseProgress = advance(phaseProgress, step / 40);
                    extension = 1 - phaseProgress;
                    if (phaseProgress >= 1) next(Phase.DISCHARGING);
                }
                case DISCHARGING -> {
                    phaseProgress = advance(phaseProgress, step / 20);
                    if (phaseProgress >= 1 && discharge()) next(Phase.IDLE);
                }
            }
            contentsChanged();
        }
        if (++timer % 5 == 0 && syncNeeded) { sendData(); syncNeeded = false; }
    }
    /** Retained entry point for fixtures; the block ticker invokes it exactly once. */
    public void serverTick() { tick(); }
    private void next(Phase next) { phase = next; phaseProgress = 0; contentsChanged(); }
    private static float advance(float progress, float delta) {
        float next = progress + delta;
        // Repeated 1/40 additions in a float otherwise require a spurious 41st tick.
        return next >= 1 - 1e-6f ? 1 : next;
    }
    private static boolean empty(ItemStackHandler handler) {
        for (int i = 0; i < handler.getSlots(); i++) if (!handler.getStackInSlot(i).isEmpty()) return false;
        return true;
    }
    private boolean discharge() {
        ItemStackHandler trial = new ItemStackHandler(items.getSlots());
        trial.deserializeNBT(items.serializeNBT().copy());
        for (int i = 0; i < pendingCake.getSlots(); i++)
            if (!ItemHandlerHelper.insertItemStacked(trial, pendingCake.getStackInSlot(i).copy(), false).isEmpty()) return false;
        items.deserializeNBT(trial.serializeNBT());
        for (int i = 0; i < pendingCake.getSlots(); i++) pendingCake.setStackInSlot(i, ItemStack.EMPTY);
        return true;
    }
    public LazyOptional<IFluidHandler> fluidPort(int mode) {
        return mode == 0 ? feedCap : mode == 1 ? washCap : mode == 2 ? filtrateCap : LazyOptional.empty();
    }
    public LazyOptional<IItemHandler> getCakeOutputCapability() { return cakeCap; }
    private IFluidHandler port(ReactorTank tank, int mode, int generation) {
        return new IFluidHandler() {
            private boolean active() { return generation == portGeneration && isStructureValid() && generation == portGeneration; }
            @Override public int getTanks() { return Math.max(1, tank.getTanks()); }
            @Override public FluidStack getFluidInTank(int i) { return active() && i >= 0 && i < tank.getTanks() ? tank.getFluidInTank(i).copy() : FluidStack.EMPTY; }
            @Override public int getTankCapacity(int i) { return (mode == 2 ? OUTPUT_CAPACITY : INPUT_CAPACITY) * Math.max(1, getFilterArea()); }
            @Override public boolean isFluidValid(int i, FluidStack stack) {
                if (!active() || phase != Phase.IDLE || mode == 2) return false;
                return mode == 0 ? Mixture.isMixture(stack) && Mixture.engineSolution(stack) != null && !Mixture.getSuspended(stack).isEmpty()
                    : stack.getFluid() == Fluids.WATER;
            }
            @Override public int fill(FluidStack stack, FluidAction action) {
                if (!isFluidValid(0, stack)) return 0;
                int room = Math.max(0, getTankCapacity(0) - tank.getTotalAmount());
                FluidStack offered = stack.copy(); offered.setAmount(Math.min(room, stack.getAmount()));
                return tank.fill(offered, action);
            }
            @Override public FluidStack drain(FluidStack stack, FluidAction action) { return mode == 2 && active() ? tank.drain(stack, action) : FluidStack.EMPTY; }
            @Override public FluidStack drain(int amount, FluidAction action) { return mode == 2 && active() ? tank.drain(amount, action) : FluidStack.EMPTY; }
        };
    }
    private IItemHandler cakePort(int generation) {
        return new IItemHandler() {
            private boolean active() { return generation == portGeneration && isStructureValid() && generation == portGeneration; }
            @Override public int getSlots() { return items.getSlots(); }
            @Override public ItemStack getStackInSlot(int slot) { return active() ? items.getStackInSlot(slot).copy() : ItemStack.EMPTY; }
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) { return stack; }
            @Override public ItemStack extractItem(int slot, int count, boolean simulate) { return active() ? items.extractItem(slot, count, simulate) : ItemStack.EMPTY; }
            @Override public int getSlotLimit(int slot) { return items.getSlotLimit(slot); }
            @Override public boolean isItemValid(int slot, ItemStack stack) { return false; }
        };
    }
    private void resetPorts() {
        feedCap.invalidate(); washCap.invalidate(); filtrateCap.invalidate(); cakeCap.invalidate();
        portGeneration++;
        feedCap = LazyOptional.of(() -> port(input, 0, portGeneration));
        washCap = LazyOptional.of(() -> port(wash, 1, portGeneration));
        filtrateCap = LazyOptional.of(() -> port(output, 2, portGeneration));
        cakeCap = LazyOptional.of(() -> cakePort(portGeneration));
    }
    @Override public void invalidateCaps() {
        super.invalidateCaps();
        feedCap.invalidate(); washCap.invalidate(); filtrateCap.invalidate(); cakeCap.invalidate(); portGeneration++;
    }
    @Override public void reviveCaps() { super.reviveCaps(); resetPorts(); dirty = true; }
    @Override public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.FLUID_HANDLER || cap == ForgeCapabilities.ITEM_HANDLER) return LazyOptional.empty();
        return super.getCapability(cap, side);
    }
    @Override protected void write(CompoundTag tag, boolean clientPacket) {
        super.write(tag, clientPacket);
        tag.putInt("PressVersion", 1); tag.putInt("FilterSize", size); tag.putBoolean("Assembled", assembled);
        tag.putString("CyclePhase", phase.name()); tag.putFloat("CycleProgress", phaseProgress);
        tag.putFloat("Extension", extension); tag.putFloat("FilterProgress", logic.getProgress());
        tag.put("input", input.serializeNBT()); tag.put("wash", wash.serializeNBT()); tag.put("output", output.serializeNBT());
        tag.put("items", items.serializeNBT()); tag.put("PendingCake", pendingCake.serializeNBT());
    }
    /** Recover process inventories with the dropped drive, without carrying a kinetic network or world binding. */
    public CompoundTag recoveryTag() {
        CompoundTag all = new CompoundTag(); write(all, false);
        CompoundTag result = new CompoundTag();
        for (String key : List.of("PressVersion", "FilterSize", "CyclePhase", "CycleProgress", "Extension", "FilterProgress", "input", "wash", "output", "items", "PendingCake"))
            result.put(key, all.get(key).copy());
        return result;
    }
    @Override protected void read(CompoundTag tag, boolean clientPacket) {
        super.read(tag, clientPacket);
        int savedSize = tag.getInt("FilterSize"); size = savedSize == 1 || savedSize == 3 || savedSize == 5 ? savedSize : 0;
        assembled = tag.getBoolean("Assembled") && size > 0;
        try { phase = Phase.valueOf(tag.getString("CyclePhase")); } catch (IllegalArgumentException ex) { phase = Phase.IDLE; }
        phaseProgress = Mth.clamp(tag.getFloat("CycleProgress"), 0, 1);
        previousExtension = extension;
        extension = Mth.clamp(tag.getFloat("Extension"), 0, 1);
        if (clientPacket) {
            clientExtension.chase(extension, Math.max(.001f, Math.abs(extension - clientExtension.getValue()) / 5), LerpedFloat.Chaser.LINEAR);
            float progTarget = phaseProgress;
            if (progTarget + .25f < clientProgress.getValue()) clientProgress.startWithValue(progTarget);
            else clientProgress.chase(progTarget, Math.max(.001f, Math.abs(progTarget - clientProgress.getValue()) / 5), LerpedFloat.Chaser.LINEAR);
        } else {
            clientExtension.startWithValue(extension);
            clientProgress.startWithValue(phaseProgress);
        }
        if (!clientPacket) previousExtension = extension;
        logic.setProgress(tag.getFloat("FilterProgress"));
        input.deserializeNBT(tag.getCompound("input")); wash.deserializeNBT(tag.getCompound("wash")); output.deserializeNBT(tag.getCompound("output"));
        items.deserializeNBT(tag.getCompound("items")); pendingCake.deserializeNBT(tag.getCompound("PendingCake"));
        updateCapacities(); dirty = !clientPacket; invalidateRenderBoundingBox();
    }
    @Override protected AABB createRenderBoundingBox() {
        return new AABB(worldPosition).inflate(8);
    }
    @Override public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
        tooltip.add(Component.translatable("block.chemicaladdon.filter_press"));
        if (!isStructureValid()) {
            tooltip.add(Component.translatable("goggles.chemicaladdon.filter_press_incomplete").withStyle(ChatFormatting.RED)); return true;
        }
        tooltip.add(Component.translatable("goggles.chemicaladdon.filter_press_size", size, size, getFilterArea()));
        tooltip.add(Component.translatable("goggles.chemicaladdon.filter_press_phase_" + phase.name().toLowerCase(java.util.Locale.ROOT)));
        tooltip.add(Component.translatable("goggles.chemicaladdon.filter_press_feed", input.getTotalAmount(), INPUT_CAPACITY * getFilterArea()));
        tooltip.add(Component.translatable("goggles.chemicaladdon.filter_press_wash", wash.getTotalAmount(), WASH_CAPACITY * getFilterArea()));
        tooltip.add(Component.translatable("goggles.chemicaladdon.filter_press_filtrate", output.getTotalAmount(), OUTPUT_CAPACITY * getFilterArea()));
        String warning = isOverStressed() ? "overstressed" : (pinnedSpeed >= 0 ? pinnedSpeed : Math.abs(getSpeed())) == 0 ? "no_power"
            : phase == Phase.DISCHARGING && phaseProgress >= 1 ? "cake_blocked"
            : phase == Phase.IDLE && input.suspendedUnits() < (long) MaterialUnits.MB_PER_ITEM * Chemistry.UNIT_PER_MB ? "no_slurry" : null;
        if (warning != null) tooltip.add(Component.translatable("goggles.chemicaladdon.filter_press_" + warning).withStyle(ChatFormatting.RED));
        if ((phase == Phase.IDLE || phase == Phase.HOLD_FILTERING) && output.getTankCapacity(0) - output.getTotalAmount() < input.getTotalAmount() + wash.getTotalAmount())
            tooltip.add(Component.translatable("goggles.chemicaladdon.filter_press_filtrate_blocked", input.getTotalAmount() + wash.getTotalAmount(), output.getTankCapacity(0) - output.getTotalAmount()).withStyle(ChatFormatting.RED));
        return true;
    }
}
