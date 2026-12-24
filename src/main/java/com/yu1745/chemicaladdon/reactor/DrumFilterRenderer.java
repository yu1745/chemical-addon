package com.yu1745.chemicaladdon.reactor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.fluid.Mixture;

import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Trough and frame, the slurry, the slowly turning drum with its coat of crystals, and the pinion that drives it. */
public class DrumFilterRenderer extends SafeBlockEntityRenderer<DrumFilterBlockEntity> {

	/** front = +Z, drawn about the middle block of the machine; the body spans -16..32 each way */
	private static final PartialModel FRAME = partial("drum_filter_frame");
	/** both centred in the block, axle along X */
	private static final PartialModel DRUM = partial("drum_filter_drum"), PINION = partial("drum_filter_pinion");
	/** white strip of cake on the top of the drum, 22.5 degrees wide */
	private static final PartialModel CAKE = partial("drum_filter_cake");
	/** drum axis forward of the core's centre */
	private static final float AXIS = 20 / 16f;
	private static final float LEVEL_LOW = -21 / 16f, LEVEL_HIGH = -6 / 16f;

	private static PartialModel partial(String name) {
		return PartialModel.of(new ResourceLocation(ChemicalAddon.MODID, "block/" + name));
	}

	/** Forces the partials to register before models bake. */
	public static void init() {}

	public DrumFilterRenderer(BlockEntityRendererProvider.Context context) {}

	/** Drum turn in degrees (shared with audio). */
	static float turnDeg(DrumFilterBlockEntity be, float partialTicks) {
		return Mth.lerp(partialTicks, be.lastTurn, be.turn);
	}

	/** Drum axis centre (shared with audio). */
	static Vec3 drumPoint(DrumFilterBlockEntity be) {
		return Vec3.atCenterOf(be.getBlockPos()).add(Vec3.atLowerCornerOf(be.front().getNormal()).scale(AXIS));
	}

	/** Doctor blade discharge edge where cake scrapes off (shared with audio). */
	static Vec3 bladePoint(DrumFilterBlockEntity be) {
		return Vec3.atCenterOf(be.getBlockPos()).add(Vec3.atLowerCornerOf(be.front().getNormal()).scale(2.5)).add(0, -0.1, 0);
	}

	@Override
	protected void renderSafe(DrumFilterBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
		var state = be.getBlockState();
		var out = buffer.getBuffer(RenderType.cutoutMipped());
		int above = LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().relative(be.front()).above(2));
		float turn = turnDeg(be, partialTicks);
		ms.pushPose();
		ms.translate(.5, .5, .5);
		ms.mulPose(Axis.YP.rotationDegrees(-be.front().toYRot()));
		CachedBuffers.partial(FRAME, state).translate(-.5f, -.5f, .5f).light(above).renderInto(ms, out);
		ms.pushPose();
		ms.mulPose(Axis.XP.rotationDegrees(-turn * DrumFilterBlockEntity.GEARING));
		CachedBuffers.partial(PINION, state).translate(-.5f, -.5f, -.5f).light(above).renderInto(ms, out);
		ms.popPose();
		ms.pushPose();
		ms.translate(0, 0, AXIS);
		ms.mulPose(Axis.XP.rotationDegrees(turn));
		CachedBuffers.partial(DRUM, state).translate(-.5f, -.5f, -.5f).light(above).renderInto(ms, out);
		for (int i = 0; i < DrumFilterBlockEntity.SEGMENTS; i++) if (be.cake[i] > .05f) {
			ms.pushPose();
			ms.mulPose(Axis.XP.rotationDegrees(i * 360f / DrumFilterBlockEntity.SEGMENTS));
			// a thin coat lies deeper in the drum
			CachedBuffers.partial(CAKE, state).translate(-.5f, -.5f - (1 - be.cake[i]) / 16, -.5f).color(be.cakeColor).light(above).renderInto(ms, out);
			ms.popPose();
		}
		ms.popPose();
		be.getTrough().getFluids().stream().filter(Mixture::isMixture).findFirst().ifPresent(slurry -> {
			float top = Mth.lerp(Math.min(1, slurry.getAmount() / (DrumFilterBlockEntity.TROUGH_CAPACITY * .6f)), LEVEL_LOW, LEVEL_HIGH);
			VesselFluidRenderer.renderFluid(slurry, -17 / 16f, LEVEL_LOW, 2 / 16f, 17 / 16f, top, 38 / 16f, ms, buffer, above);
		});
		ms.popPose();
	}
}
