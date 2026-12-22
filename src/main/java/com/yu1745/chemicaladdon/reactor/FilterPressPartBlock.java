package com.yu1745.chemicaladdon.reactor;

import javax.annotation.Nullable;
import com.simibubi.create.foundation.block.IBE;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;
import com.yu1745.chemicaladdon.registry.AllBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Static screen and frame modules, with event-driven controller invalidation. */
public class FilterPressPartBlock extends HorizontalDirectionalBlock implements IBE<FilterPressPartBlockEntity> {
    public enum Role implements StringRepresentable {
        PLAIN, HORIZONTAL, VERTICAL, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, FEED, WASH, FILTRATE, CAKE;
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }
    public static final EnumProperty<Role> ROLE = EnumProperty.create("role", Role.class);
    public static final BooleanProperty ASSEMBLED = BooleanProperty.create("assembled");
    public FilterPressPartBlock(Properties p) {
        super(p);
        registerDefaultState(defaultBlockState()
            .setValue(FACING, Direction.NORTH)
            .setValue(ROLE, Role.PLAIN)
            .setValue(ASSEMBLED, false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, ROLE, ASSEMBLED); }
    @Nullable @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override public Class<FilterPressPartBlockEntity> getBlockEntityClass() { return FilterPressPartBlockEntity.class; }
    @Override public BlockEntityType<? extends FilterPressPartBlockEntity> getBlockEntityType() { return AllBlockEntities.FILTER_PRESS_PART.get(); }
    @Override public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!old.is(state.getBlock()) || old.getValue(FACING) != state.getValue(FACING)) FilterPressStructure.changed(level, pos);
    }
    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        super.onRemove(state, level, pos, next, moving);
        if (!state.is(next.getBlock())) FilterPressStructure.changed(level, pos);
    }
    @Override public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
        FilterPressStructure.changed(level, pos);
    }
    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        boolean alongZ = state.getValue(FACING).getAxis() == Direction.Axis.Z;
        if (state.is(AllBlocks.FILTER_PRESS_SCREEN.get())) return alongZ ? box(0, 0, 6, 16, 16, 10) : box(6, 0, 0, 10, 16, 16);
        return box(2, 2, 2, 14, 14, 14);
    }
}
