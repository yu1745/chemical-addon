package com.yu1745.chemicaladdon.reactor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.util.Mth;

/** Standing frame, turning drum, and the balls or rods heaving inside it. */
public class DrumMillRenderer extends SafeBlockEntityRenderer<DrumMillBlockEntity> {

	/** eight ring gear teeth 45 degrees apart; three sets make the 24 that mesh with a cogwheel's eight */
	private static final PartialModel TEETH = partial("ring_gear_teeth");
	/** carrying roller lying along Z, centred in the block */
	private static final PartialModel ROLLER = partial("drum_roller");
	/** radius of the tyres that run on the rollers and of the rollers, in model units; the drum lies 18 above their axes */
	static final float TYRE = 21, ROLLER_RADIUS = 4, ROLLER_DROP = 18;
	/** front = +Z; ball mill 0..32 along Z from the core block, rod mill -16..32 about the middle block */
	private static final PartialModel[] BALL = parts("ball_mill"), ROD = parts("rod_mill");

	private static final PartialModel MEDIUM_BALL = partial("mill_ball"), MEDIUM_ROD = partial("mill_rod");
	/** radii of the size classes in tools/gen_mill_charge.py over the radius drawn in the model */
	private static final float[] BALL_SIZES = {1, 2.1f / 2.7f}, ROD_SIZES = {1, 1.35f / 1.7f};
	/** cogwheel speed from which the charge is thrown rather than rolls */
	private static final float FAST_RPM = 48;

	/** where the tyres are along Z in those models */
	private static final float[] BALL_TYRES = {15.5f, 27}, ROD_TYRES = {0, 26};

	private static PartialModel[] parts(String name) {
		return new PartialModel[] {partial(name + "_frame"), partial(name + "_drum")};
	}

	private static PartialModel partial(String name) {
		return PartialModel.of(new ResourceLocation(ChemicalAddon.MODID, "block/" + name));
	}

	/** Forces the partials to register before models bake. */
	public static void init() {}

	public DrumMillRenderer(BlockEntityRendererProvider.Context context) {}

	private static void renderCharge(DrumMillBlockEntity be, boolean fine, float turn, PoseStack ms, VertexConsumer out, int light) {
		float speed = be.getSpeed();
		MillCharge charge = MillCharge.get((fine ? "ball_mill_" : "rod_mill_") + (speed == 0 ? "rest" : Math.abs(speed) < FAST_RPM ? "slow" : "fast"));
		double at = charge.at(AnimationTickHolder.getRenderTime(be.getLevel()), speed);
		// recorded for one sense of rotation, mirrored for the other
		float mirror = speed * be.front().getAxisDirection().getStep() > 0 ? -1 : 1;
		PartialModel model = fine ? MEDIUM_BALL : MEDIUM_ROD;
		float[] place = new float[4];
		for (int body = 0; body < charge.bodies(); body++) {
			charge.sample(at, body, place);
			float size = (fine ? BALL_SIZES : ROD_SIZES)[charge.size(body)];
			ms.pushPose();
			ms.translate(place[0] * mirror, place[1], place[2] + (fine ? .5f : 0));
			if (!fine) ms.mulPose(Axis.ZP.rotation(place[3] * mirror)); // the reflection on a round ball does not turn with it
			ms.scale(size, size, fine ? size : 1);
			CachedBuffers.partial(model, be.getBlockState()).translate(-.5f, -.5f, -.5f).light(light).renderInto(ms, out);
			ms.popPose();
		}
	}

	/** Turn of a drum about its facing in radians, unwrapped: a third of the cogwheel beside it, the other way, tooth in gap. */
	static float turn(KineticBlockEntity be, Direction front) {
		double cog = AnimationTickHolder.getRenderTime(be.getLevel()) * (double) be.getSpeed() * .3
			+ KineticBlockEntityRenderer.getRotationOffsetForPosition(be, be.getBlockPos(), front.getAxis());
		return (float) (-cog / 3 * Math.PI / 180 % (Math.PI * 2000)) * front.getAxisDirection().getStep();
	}

	/** The two rollers a tyre runs on, turning against the drum; origin at the axis of the drum, level, at the tyre. */
	static void renderRollers(BlockState state, PoseStack ms, VertexConsumer out, float turn, int light) {
		float apart = Mth.sqrt(Mth.square(TYRE + ROLLER_RADIUS) - Mth.square(ROLLER_DROP));
		for (int side = -1; side <= 1; side += 2) {
			ms.pushPose();
			ms.translate(side * apart / 16, -ROLLER_DROP / 16, 0);
			ms.mulPose(Axis.ZP.rotation(-turn * TYRE / ROLLER_RADIUS));
			CachedBuffers.partial(ROLLER, state).translate(-.5f, -.5f, -.5f).light(light).renderInto(ms, out);
			ms.popPose();
		}
	}

	/** Teeth round the core block's slice; expects the drum's turn already applied, origin at the axis. */
	static void renderTeeth(BlockState state, PoseStack ms, VertexConsumer out, int light) {
		for (int set = 0; set < 3; set++) {
			ms.pushPose();
			ms.mulPose(Axis.ZP.rotationDegrees(7.5f + 15 * set));
			CachedBuffers.partial(TEETH, state).translate(-.5f, -.5f, -.5f).light(light).renderInto(ms, out);
			ms.popPose();
		}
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
		float turn = turn(be, front);
		ms.pushPose();
		ms.translate(.5, .5, .5);
		ms.mulPose(Axis.YP.rotationDegrees(-front.toYRot()));
		if (!fine) ms.translate(0, 0, 1);
		CachedBuffers.partial(parts[0], state).translate(-.5f, -.5f, -.5f).light(above).renderInto(ms, out);
		for (float tyre : fine ? BALL_TYRES : ROD_TYRES) {
			ms.pushPose();
			ms.translate(0, 0, tyre / 16 - .5f);
			renderRollers(state, ms, out, turn, above);
			ms.popPose();
		}
		renderCharge(be, fine, turn, ms, out, above);
		ms.mulPose(Axis.ZP.rotation(turn));
		CachedBuffers.partial(parts[1], state).translate(-.5f, -.5f, -.5f).light(above).renderInto(ms, out);
		if (!fine) ms.translate(0, 0, -1);
		renderTeeth(state, ms, out, above);
		ms.popPose();
	}
}
