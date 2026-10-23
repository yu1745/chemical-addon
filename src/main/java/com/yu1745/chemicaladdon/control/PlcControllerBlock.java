package com.yu1745.chemicaladdon.control;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.network.NetworkHooks;

public class PlcControllerBlock extends Block implements EntityBlock {
	public PlcControllerBlock(Properties properties){super(properties);}
	@Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> builder){builder.add(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING);}

	@Override
	public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext context) {
		// the front (screen / door) faces the player who places it
		return defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	public BlockState rotate(BlockState state, net.minecraft.world.level.block.Rotation rotation) {
		return state.setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, rotation.rotate(state.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING)));
	}

	@Override
	public BlockState mirror(BlockState state, net.minecraft.world.level.block.Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING)));
	}

	@Nullable @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new PlcControllerBlockEntity(pos,state);}
	@Nullable @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> type){return type==com.yu1745.chemicaladdon.registry.AllBlockEntities.PLC_CONTROLLER.get()?(l,p,s,b)->PlcControllerBlockEntity.tick(l,p,s,(PlcControllerBlockEntity)b):null;}
	@Override public InteractionResult use(BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit){if(!level.isClientSide&&player instanceof ServerPlayer sp&&level.getBlockEntity(pos) instanceof PlcControllerBlockEntity plc)NetworkHooks.openScreen(sp,plc,pos);return InteractionResult.sidedSuccess(level.isClientSide);}
}
