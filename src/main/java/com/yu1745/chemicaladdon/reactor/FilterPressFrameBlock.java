package com.yu1745.chemicaladdon.reactor;

import com.simibubi.create.foundation.block.IBE;
import com.yu1745.chemicaladdon.registry.AllBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Four-pixel frame beams; native PipeBlock supplies the 64 cached connection shapes.
 * Like Create girders, neighbourhood updates determine joins even before assembly. */
public class FilterPressFrameBlock extends PipeBlock implements IBE<FilterPressPartBlockEntity> {
    public FilterPressFrameBlock(Properties properties) {
        super(.125f, properties);
        BlockState state = defaultBlockState().setValue(FilterPressPartBlock.FACING, Direction.NORTH)
            .setValue(FilterPressPartBlock.ROLE, FilterPressPartBlock.Role.PLAIN)
            .setValue(FilterPressPartBlock.ASSEMBLED, false);
        for (var property : PROPERTY_BY_DIRECTION.values()) state = state.setValue(property, false);
        registerDefaultState(state);
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FilterPressPartBlock.FACING, FilterPressPartBlock.ROLE, FilterPressPartBlock.ASSEMBLED);
        for (var property : PROPERTY_BY_DIRECTION.values()) builder.add(property);
    }
    public BlockState connections(BlockState state, BlockGetter level, BlockPos pos) {
        for (Direction face : Direction.values())
            state = state.setValue(PROPERTY_BY_DIRECTION.get(face), level.getBlockState(pos.relative(face)).is(this));
        return state;
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return connections(defaultBlockState(), context.getLevel(), context.getClickedPos());
    }
    @Override public BlockState updateShape(BlockState state, Direction face, BlockState neighbour,
        LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        return state.setValue(PROPERTY_BY_DIRECTION.get(face), neighbour.is(this));
    }
    @Override public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!old.is(this)) {
            BlockState connected = connections(state, level, pos);
            if (connected != state) level.setBlock(pos, connected, 2);
        }
        if (!old.is(this) || old.getValue(FilterPressPartBlock.FACING) != state.getValue(FilterPressPartBlock.FACING))
            FilterPressStructure.changed(level, pos);
    }
    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        super.onRemove(state, level, pos, next, moving);
        if (!next.is(this)) FilterPressStructure.changed(level, pos);
    }
    @Override public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
        FilterPressStructure.changed(level, pos);
    }
    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape beams = super.getShape(state, level, pos, context);
        return switch (state.getValue(FilterPressPartBlock.ROLE)) {
            case FEED, WASH -> Shapes.or(beams, box(5, 10, 5, 11, 16, 11));
            case CAKE -> Shapes.or(beams, box(5, 0, 5, 11, 6, 11));
            default -> beams;
        };
    }
    @Override public Class<FilterPressPartBlockEntity> getBlockEntityClass() { return FilterPressPartBlockEntity.class; }
    @Override public BlockEntityType<? extends FilterPressPartBlockEntity> getBlockEntityType() { return AllBlockEntities.FILTER_PRESS_PART.get(); }
}
