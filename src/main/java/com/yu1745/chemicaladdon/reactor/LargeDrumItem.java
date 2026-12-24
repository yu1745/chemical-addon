package com.yu1745.chemicaladdon.reactor;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;

/** Sets the axis of a large drum one block off the clicked face, so the drum lies on the floor or against its neighbour. */
public class LargeDrumItem extends BlockItem {

	public LargeDrumItem(Block block, Properties properties) {
		super(block, properties);
	}

	@Override
	public InteractionResult place(BlockPlaceContext context) {
		// clicked on the end of a kiln: the next section goes on its axis, wherever the end was hit
		Direction clicked = context.getClickedFace();
		BlockPos core = LargeCasingBlock.coreAt(context.getLevel(), context.getClickedPos().relative(clicked.getOpposite()));
		if (core != null && getBlock() instanceof RotaryKilnBlock && context.getLevel().getBlockState(core).is(getBlock())
			&& context.getLevel().getBlockState(core).getValue(LargeDrumBlock.HORIZONTAL_FACING).getAxis() == clicked.getAxis())
			return super.place(BlockPlaceContext.at(context, core.relative(clicked), clicked));
		if (getBlock() instanceof LargeCasingBlock.Core machine && machine.isUpright())
			return super.place(BlockPlaceContext.at(context, context.getClickedPos().above(machine.depth() - 1), Direction.UP));
		InteractionResult result = super.place(context);
		if (result != InteractionResult.FAIL) return result;
		Direction face = context.getClickedFace();
		if (face.getAxis() == context.getHorizontalDirection().getAxis()) return result;
		BlockPos above = context.getClickedPos().relative(face);
		return super.place(BlockPlaceContext.at(context, above, face));
	}
}
