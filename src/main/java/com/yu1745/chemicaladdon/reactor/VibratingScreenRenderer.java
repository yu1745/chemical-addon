package com.yu1745.chemicaladdon.reactor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.simibubi.create.foundation.blockEntity.behaviour.filtering.FilteringRenderer;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.yu1745.chemicaladdon.ChemicalAddon;

import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.animation.AnimationTickHolder;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;

/** The shaking deck, one piece to a block, and the items hopping along it. */
public class VibratingScreenRenderer extends SafeBlockEntityRenderer<VibratingScreenBlockEntity> {

	/** front = +Z; mesh between its side boards, surface at y 11.5 */
	private static final PartialModel DECK = PartialModel.of(new ResourceLocation(ChemicalAddon.MODID, "block/vibrating_screen_deck"));
	private static final float SURFACE = 11.5f / 16, SHAKE = .6f / 16;

	/** Forces the partials to register before models bake. */
	public static void init() {}

	public VibratingScreenRenderer(BlockEntityRendererProvider.Context context) {}

	/** Oscillation speed in rad/tick (shared with audio). */
	static float pace(VibratingScreenBlockEntity be) {
		return MachineSoundMath.screenPaceRadPerTick(Math.abs(be.getSpeed()));
	}

	/** Oscillation angle in radians (shared with audio). */
	static float beat(VibratingScreenBlockEntity be) {
		return (float) (AnimationTickHolder.getRenderTime(be.getLevel()) * (double) pace(be) % Mth.TWO_PI);
	}

	/** Nearest point on the screen deck surface to `from` (shared with audio). */
	static Vec3 nearestPoint(VibratingScreenBlockEntity be, Vec3 from) {
		Vec3 start = Vec3.atCenterOf(be.getBlockPos()).add(0, 0.2, 0);
		Vec3 dir = Vec3.atLowerCornerOf(be.front().getNormal());
		double along = MachineSoundMath.clampAlongSegment(from.x, from.y, from.z, start.x, start.y, start.z, dir.x, dir.y, dir.z, Math.max(0, be.getLength() - 1));
		return start.add(dir.scale(along));
	}

	@Override
	protected void renderSafe(VibratingScreenBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
		var state = be.getBlockState();
		var front = be.front();
		var out = buffer.getBuffer(RenderType.cutoutMipped());
		if (((SectionBlock) state.getBlock()).hasShaftTowards(be.getLevel(), be.getBlockPos(), state, front.getClockWise()))
			KineticBlockEntityRenderer.renderRotatingKineticBlock(be, KineticBlockEntityRenderer.shaft(front.getClockWise().getAxis()), ms, out, light);
		if (be.isHead()) FilteringRenderer.renderOnBlockEntity(be, partialTicks, ms, buffer, light, overlay);

		// three shakes to a turn of the shaft, but never so fast that the eye loses them
		float pace = pace(be);
		float beat = beat(be);
		float swing = pace == 0 ? 0 : SHAKE;
		ms.pushPose();
		ms.translate(.5, .5, .5);
		ms.mulPose(Axis.YP.rotationDegrees(-front.toYRot()));
		ms.translate(0, 0, -.5);
		ms.pushPose();
		ms.translate(-.5, -.5 + swing * Mth.sin(beat), swing * Mth.cos(beat));
		CachedBuffers.partial(DECK, state).light(light).renderInto(ms, out);
		ms.popPose();
		if (be.isHead()) {
			var items = Minecraft.getInstance().getItemRenderer();
			int n = 0;
			for (var parcel : be.getParcels()) {
				double at = Math.min(be.getLength(), parcel.at + (be.isBlocked() ? 0 : partialTicks * be.travel()));
				int lit = LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().relative(front, Math.min(be.getLength() - 1, (int) at)).above());
				for (int k = 0; k < Math.min(3, parcel.stack.getCount()); k++) {
					float seed = Mth.frac((float) parcel.luck * 13 + k * .618f);
					float hop = pace == 0 ? 0 : Math.abs(Mth.sin(beat / 2 + seed * Mth.TWO_PI)) * 2.5f / 16;
					ms.pushPose();
					ms.translate((seed - .5f) * .55f, SURFACE - .5f + .04 + hop, at + (k - 1) * .07);
					ms.mulPose(Axis.YP.rotationDegrees(seed * 360));
					ms.mulPose(Axis.XP.rotationDegrees(90 + hop * 160 * (seed - .5f)));
					ms.scale(.4f, .4f, .4f);
					items.renderStatic(parcel.stack, ItemDisplayContext.FIXED, lit, overlay, ms, buffer, be.getLevel(), n++);
					ms.popPose();
				}
			}
		}
		ms.popPose();
	}
}
