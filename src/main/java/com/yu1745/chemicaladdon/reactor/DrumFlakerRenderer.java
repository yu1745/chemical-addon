package com.yu1745.chemicaladdon.reactor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.fluid.Mixture;

import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.resources.ResourceLocation;

/** The turning drum, its shaft, and the liquor in the trough. */
public class DrumFlakerRenderer extends SafeBlockEntityRenderer<DrumFlakerBlockEntity> {

	/** authored lying along X, centred in the block */
	private static final PartialModel DRUM = PartialModel.of(new ResourceLocation(ChemicalAddon.MODID, "block/drum_flaker_drum"));
	private static final float DRUM_LIFT = 5 / 16f;

	/** Forces the partial to register before models bake. */
	public static void init() {}

	public DrumFlakerRenderer(BlockEntityRendererProvider.Context context) {}

	@Override
	protected void renderSafe(DrumFlakerBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer,
			int light, int overlay) {
		Axis axis = ((DrumFlakerBlock) be.getBlockState().getBlock()).getRotationAxis(be.getBlockState());
		float angle = KineticBlockEntityRenderer.getAngleForBe(be, be.getBlockPos(), axis);
		var solid = buffer.getBuffer(RenderType.solid());
		KineticBlockEntityRenderer.renderRotatingKineticBlock(be, com.simibubi.create.AllBlocks.SHAFT.getDefaultState()
			.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS, axis), ms, solid, light);
		var drum = CachedBuffers.partial(DRUM, be.getBlockState());
		drum.translate(0, DRUM_LIFT, 0);
		drum.rotateCentered(angle, Direction.get(AxisDirection.POSITIVE, axis));
		if (axis == Axis.Z) drum.rotateCentered((float) Math.PI / 2, Direction.UP);
		drum.light(light).renderInto(ms, solid);
		be.getTank().getFluids().stream().filter(Mixture::isMixture).findFirst().ifPresent(liquor -> {
			float top = (3 + 4f * Math.min(1, liquor.getAmount() / (float) DrumFlakerBlockEntity.TANK_CAPACITY)) / 16;
			VesselFluidRenderer.renderFluid(liquor, 1 / 16f, 2.5f / 16, 1 / 16f, 15 / 16f, top, 15 / 16f, ms, buffer, light);
		});
	}
}
