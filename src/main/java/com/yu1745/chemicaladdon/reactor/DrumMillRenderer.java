package com.yu1745.chemicaladdon.reactor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.yu1745.chemicaladdon.ChemicalAddon;

import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.animation.AnimationTickHolder;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Standing frame, turning drum, and the balls or rods heaving inside it. */
public class DrumMillRenderer extends SafeBlockEntityRenderer<DrumMillBlockEntity> {

	/** drum turns per turn of the shaft */
	static final float GEARING = 1 / 6f;
	/** front = +Z; ball mill 0..32 along Z from the core block, rod mill -16..32 about the middle block */
	private static final PartialModel[] BALL = parts("ball_mill"), ROD = parts("rod_mill");

	private static PartialModel[] parts(String name) {
		return new PartialModel[] {partial(name + "_frame"), partial(name + "_drum"), partial(name + "_charge")};
	}

	private static PartialModel partial(String name) {
		return PartialModel.of(new ResourceLocation(ChemicalAddon.MODID, "block/" + name));
	}

	/** Forces the partials to register before models bake. */
	public static void init() {}

	public DrumMillRenderer(BlockEntityRendererProvider.Context context) {}

	/** Turn about the facing, in radians, unwrapped. */
	static float turn(float speed, Direction front, float gearing, net.minecraft.world.level.Level level) {
		return (float) ((double) AnimationTickHolder.getRenderTime(level) * speed * .3 * gearing * Math.PI / 180 * front.getAxisDirection().getStep() % (Math.PI * 2000));
	}

	@Override
	protected void renderSafe(DrumMillBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer,
			int light, int overlay) {
		var state = be.getBlockState();
		boolean fine = ((DrumMillBlock) state.getBlock()).isFine();
		PartialModel[] parts = fine ? BALL : ROD;
		Direction front = be.front();
		var out = buffer.getBuffer(RenderType.cutoutMipped());
		int above = LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().above(2));
		float turn = turn(be.getSpeed(), front, GEARING, be.getLevel());
		ms.pushPose();
		ms.translate(.5, .5, .5);
		ms.mulPose(Axis.YP.rotationDegrees(-front.toYRot()));
		if (!fine) ms.translate(0, 0, 1);
		CachedBuffers.partial(parts[0], state).translate(-.5f, -.5f, -.5f).light(above).renderInto(ms, out);
		// the heap climbs the rising wall and slumps back
		float climb = be.getSpeed() == 0 ? 0 : Math.signum(turn) * (.45f + .12f * Mth.sin(Math.abs(turn) * 5) + .05f * Mth.sin(Math.abs(turn) * 13));
		ms.pushPose();
		ms.mulPose(Axis.ZP.rotation(climb));
		CachedBuffers.partial(parts[2], state).translate(-.5f, -.5f, -.5f).light(above).renderInto(ms, out);
		ms.popPose();
		ms.mulPose(Axis.ZP.rotation(turn));
		CachedBuffers.partial(parts[1], state).translate(-.5f, -.5f, -.5f).light(above).renderInto(ms, out);
		ms.popPose();
	}
}
