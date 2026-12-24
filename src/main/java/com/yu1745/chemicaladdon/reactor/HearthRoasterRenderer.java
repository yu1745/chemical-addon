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
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;

/** Four storeys of open masonry, the arms turning in each, and the ore they push round over glowing hearths. */
public class HearthRoasterRenderer extends SafeBlockEntityRenderer<HearthRoasterBlockEntity> {

	/** storeys from the top, each a block high about the core's column; front = +Z */
	private static final PartialModel TOP = partial("hearth_roaster_top"), MIDDLE = partial("hearth_roaster_middle"), BASE = partial("hearth_roaster_base");
	/** shaft and two arms of one storey, turning about the block's upright axis */
	private static final PartialModel ARMS = partial("hearth_roaster_arms");
	/** the bed of a hearth, dark and alight */
	private static final PartialModel BED = partial("hearth_roaster_bed"), EMBERS = partial("hearth_roaster_embers");
	/** top of the bed, from the middle of its storey */
	private static final float FLOOR = -5 / 16f;
	private static final int GLOW_C = 550;

	private static PartialModel partial(String name) {
		return PartialModel.of(new ResourceLocation(ChemicalAddon.MODID, "block/" + name));
	}

	/** Forces the partials to register before models bake. */
	public static void init() {}

	public HearthRoasterRenderer(BlockEntityRendererProvider.Context context) {}

	/** Central shaft angle in radians (shared with audio). */
	static float turn(HearthRoasterBlockEntity be) {
		return KineticBlockEntityRenderer.getAngleForBe(be, be.getBlockPos(), Direction.Axis.Y);
	}

	/** Point on the 4-storey roaster column nearest to `from` (shared with audio). */
	static Vec3 nearestPoint(HearthRoasterBlockEntity be, Vec3 from) {
		Vec3 start = Vec3.atCenterOf(be.getBlockPos());
		double along = MachineSoundMath.clampAlongSegment(from.x, from.y, from.z, start.x, start.y, start.z, 0, -1, 0, HearthRoasterBlockEntity.HEARTHS - 1);
		return start.add(0, -along, 0);
	}

	@Override
	protected void renderSafe(HearthRoasterBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
		var state = be.getBlockState();
		var out = buffer.getBuffer(RenderType.cutoutMipped());
		boolean hot = be.getTemperature() >= GLOW_C;
		float turn = turn(be);
		int[] lights = new int[HearthRoasterBlockEntity.HEARTHS];
		ms.pushPose();
		ms.translate(.5, .5, .5);
		for (int i = 0; i < lights.length; i++) {
			lights[i] = LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().relative(be.front(), 2).below(i));
			int inside = hot ? LightTexture.pack(12, lights[i] >> 20 & 15) : lights[i];
			ms.pushPose();
			ms.translate(0, -i, 0);
			ms.pushPose();
			ms.mulPose(Axis.YP.rotationDegrees(-be.front().toYRot()));
			CachedBuffers.partial(i == 0 ? TOP : i == lights.length - 1 ? BASE : MIDDLE, state).translate(-.5f, -.5f, -.5f).light(lights[i]).renderInto(ms, out);
			CachedBuffers.partial(hot ? EMBERS : BED, state).translate(-.5f, -.5f, -.5f).light(hot ? LightTexture.FULL_BRIGHT : lights[i]).renderInto(ms, out);
			ms.popPose();
			ms.mulPose(Axis.YP.rotation(turn + i * Mth.HALF_PI / 2)); // arms of the storeys staggered
			CachedBuffers.partial(ARMS, state).translate(-.5f, -.5f, -.5f).light(inside).renderInto(ms, out);
			ms.popPose();
		}
		renderOre(be, partialTicks, turn, hot, ms, buffer, lights, overlay);
		ms.popPose();
	}

	/** Pushed ahead of the arms, outwards on one hearth and inwards on the next. */
	private static void renderOre(HearthRoasterBlockEntity be, float partialTicks, float turn, boolean hot, PoseStack ms, MultiBufferSource buffer, int[] lights, int overlay) {
		var items = Minecraft.getInstance().getItemRenderer();
		int n = 0;
		for (var lump : be.getLumps()) {
			n++;
			if (lump.stack.isEmpty()) continue;
			int hearth = Mth.clamp((int) lump.at, 0, lights.length - 1);
			float across = (float) lump.at - hearth;
			for (int k = 0; k < 4; k++) {
				float way = Mth.clamp(across + k * .06f, 0, 1);
				float radius = Mth.lerp(hearth % 2 == 0 ? way : 1 - way, .4f, 1.12f);
				float angle = turn + hearth * Mth.HALF_PI / 2 + k * Mth.HALF_PI + .25f;
				float drop = across > .93f ? (across - .93f) / .07f : 0;
				ms.pushPose();
				ms.translate(0, -hearth + FLOOR + .08f - drop, 0);
				ms.mulPose(Axis.YP.rotation(angle));
				ms.translate(0, 0, radius);
				ms.mulPose(Axis.YP.rotationDegrees(n * 77 + k * 50));
				ms.mulPose(Axis.XP.rotationDegrees(90));
				ms.scale(.45f, .45f, .45f);
				items.renderStatic(lump.stack, ItemDisplayContext.FIXED, hot ? LightTexture.FULL_BRIGHT : lights[hearth], overlay, ms, buffer, be.getLevel(), n);
				ms.popPose();
			}
		}
	}
}
