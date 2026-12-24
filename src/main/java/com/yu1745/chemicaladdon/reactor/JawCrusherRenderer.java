package com.yu1745.chemicaladdon.reactor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.yu1745.chemicaladdon.ChemicalAddon;

import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;

/** Frame, flywheels on the cross shaft, the jaw it swings, and the rock working its way down. */
public class JawCrusherRenderer extends SafeBlockEntityRenderer<JawCrusherBlockEntity> {

	/** front = +Z, in the core block's frame; the body spans -16..32, -16..32, 0..32 */
	private static final PartialModel FRAME = partial("jaw_crusher_frame");
	/** the swinging jaw, drawn in place at its rearmost; hung from (y 28, z 9) */
	private static final PartialModel JAW = partial("jaw_crusher_jaw");
	/** centred in the block, axle along X */
	private static final PartialModel FLYWHEEL = partial("jaw_crusher_flywheel");
	/** out from the middle of the core, in blocks */
	private static final float FLYWHEEL_AT = 21 / 16f;
	private static final float SWING_DEGREES = 3;

	private static PartialModel partial(String name) {
		return PartialModel.of(new ResourceLocation(ChemicalAddon.MODID, "block/" + name));
	}

	/** Forces the partials to register before models bake. */
	public static void init() {}

	public JawCrusherRenderer(BlockEntityRendererProvider.Context context) {}

	/** Shaft turn about the model's X axis in radians (shared with audio). */
	static float turn(JawCrusherBlockEntity be) {
		Direction front = be.front();
		return KineticBlockEntityRenderer.getAngleForBe(be, be.getBlockPos(), front.getClockWise().getAxis())
			* -front.getClockWise().getAxisDirection().getStep();
	}

	/** Jaw closing fraction: 0 = open, 1 = closed at turn = pi (shared with audio). */
	static float bite(float turn) {
		return MachineSoundMath.jawBite(turn);
	}

	@Override
	protected void renderSafe(JawCrusherBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
		var state = be.getBlockState();
		Direction front = be.front();
		var out = buffer.getBuffer(RenderType.cutoutMipped());
		int above = LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().above(2));
		float turn = turn(be);
		ms.pushPose();
		ms.translate(.5, .5, .5);
		ms.mulPose(Axis.YP.rotationDegrees(-front.toYRot()));
		CachedBuffers.partial(FRAME, state).translate(-.5f, -.5f, -.5f).light(above).renderInto(ms, out);
		for (int side = -1; side <= 1; side += 2) {
			ms.pushPose();
			ms.translate(side * FLYWHEEL_AT, 0, 0);
			ms.mulPose(Axis.XP.rotation(turn));
			CachedBuffers.partial(FLYWHEEL, state).translate(-.5f, -.5f, -.5f).light(above).renderInto(ms, out);
			ms.popPose();
		}
		float bite = bite(turn);
		ms.pushPose();
		ms.translate(0, 20 / 16f, 1 / 16f);
		ms.mulPose(Axis.XP.rotationDegrees(-SWING_DEGREES * bite));
		CachedBuffers.partial(JAW, state).translate(-.5f, -28 / 16f, -9 / 16f).light(above).renderInto(ms, out);
		ms.popPose();
		renderRock(be, partialTicks, bite, ms, buffer, above, overlay);
		ms.popPose();
	}

	/** The gap narrows from 14 units at the top to 3 at the bottom, and the pieces with it. */
	private static void renderRock(JawCrusherBlockEntity be, float partialTicks, float bite, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
		if (be.getCharge().isEmpty()) return;
		var items = Minecraft.getInstance().getItemRenderer();
		float down = (float) be.getProgress();
		for (int i = 0; i < 6; i++) {
			float at = Mth.frac(down + i * .618f);
			float size = Mth.lerp(at, .75f, .25f);
			ms.pushPose();
			ms.translate((Mth.frac(i * .38f) - .5f) * 1.1f, Mth.lerp(at, 20, -16) / 16f, (Mth.lerp(at, 12, 12) + bite) / 16f);
			ms.mulPose(Axis.YP.rotationDegrees(i * 77 + at * 90));
			ms.mulPose(Axis.XP.rotationDegrees(i * 41 + at * 200));
			ms.scale(size, size, size);
			items.renderStatic(be.getCharge(), ItemDisplayContext.FIXED, light, overlay, ms, buffer, be.getLevel(), i);
			ms.popPose();
		}
	}
}
