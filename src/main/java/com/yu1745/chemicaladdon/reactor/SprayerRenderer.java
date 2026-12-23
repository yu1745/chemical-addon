package com.yu1745.chemicaladdon.reactor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.yu1745.chemicaladdon.ChemicalAddon;

import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.animation.AnimationTickHolder;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Shaft through the housing and the four spray arms below it. */
public class SprayerRenderer extends SafeBlockEntityRenderer<SprayerBlockEntity> {

	private static final PartialModel ARMS = PartialModel.of(new ResourceLocation(ChemicalAddon.MODID, "block/sprayer_arms"));

	/** Forces the partial to register before models bake. */
	public static void init() {}

	public SprayerRenderer(BlockEntityRendererProvider.Context context) {}

	/** Turn of the first arm from +X towards +Z; neighbours are half a step apart so that their arms mesh. */
	static float armAngle(SprayerBlockEntity be) {
		int offset = (be.getBlockPos().getX() + be.getBlockPos().getZ() & 1) * 45;
		return (float) Math.toRadians((AnimationTickHolder.getRenderTime(be.getLevel()) * be.getSpeed() * .3f + offset) % 360);
	}

	@Override
	protected void renderSafe(SprayerBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer,
			int light, int overlay) {
		var tank = be.getTank();
		if (tank.getTotalAmount() > 0) {
			// behind the sight glass, above the shaft
			float top = (11 + 3.5f * Math.min(1, tank.getTotalAmount() / (float) SprayerBlockEntity.TANK_CAPACITY)) / 16;
			VesselFluidRenderer.renderFluid(tank.getFluids().get(0), 2.5f / 16, 11 / 16f, 2.5f / 16, 13.5f / 16, top, 13.5f / 16, ms, buffer, light);
		}
		var solid = buffer.getBuffer(RenderType.solid());
		KineticBlockEntityRenderer.renderRotatingKineticBlock(be, com.simibubi.create.AllBlocks.SHAFT.getDefaultState()
			.setValue(BlockStateProperties.AXIS, be.getBlockState().getValue(SprayerBlock.HORIZONTAL_AXIS)), ms, solid, light);
		var arms = CachedBuffers.partial(ARMS, be.getBlockState());
		arms.rotateCentered(-armAngle(be), Direction.UP);
		arms.light(light).renderInto(ms, solid);
	}
}
