package com.yu1745.chemicaladdon.reactor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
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

/** The feed end draws the whole tube: tilted sections, riding rings, glowing lining and the charge inside. */
public class RotaryKilnRenderer extends SafeBlockEntityRenderer<RotaryKilnBlockEntity> {

	/** one-block slices with the axis along Z, front = +Z (south) */
	private static final PartialModel SHELL = partial("rotary_kiln_shell");
	private static final PartialModel RING = partial("rotary_kiln_ring");
	private static final PartialModel LINING = partial("rotary_kiln_lining");
	private static final PartialModel SUPPORT = partial("rotary_kiln_support");
	private static final PartialModel HOT_LINING = partial("rotary_kiln_lining_hot");
	/** ring gear body, on every section a cogwheel drives, or the middle one */
	private static final PartialModel GEAR = partial("rotary_kiln_gear");
	/** feed hood behind and over the first section; it stands still */
	private static final PartialModel FEED = partial("rotary_kiln_feed");
	private static final int GLOW_C = 550;
	private static final float TILT = 2;
	/** inner radius of the tube, in blocks */
	private static final float BORE = 1.08f;

	private static PartialModel partial(String name) {
		return PartialModel.of(new ResourceLocation(ChemicalAddon.MODID, "block/" + name));
	}

	/** Forces the partials to register before models bake. */
	public static void init() {}

	public RotaryKilnRenderer(BlockEntityRendererProvider.Context context) {}

	/** Drum turn in radians (shared with audio). */
	static float turn(RotaryKilnBlockEntity be) {
		return DrumMillRenderer.turn(be, be.front());
	}

	/** Point on the tilted kiln axis nearest to `from` (shared with audio). */
	static Vec3 nearestPoint(RotaryKilnBlockEntity be, Vec3 from) {
		int length = be.getLength();
		double maxDist = Math.max(0, length - 1);
		double middle = maxDist / 2.0;
		Vec3 start = Vec3.atCenterOf(be.getBlockPos());
		Vec3 dir = Vec3.atLowerCornerOf(be.front().getNormal());
		double along = MachineSoundMath.clampAlongSegment(from.x, from.y, from.z, start.x, start.y, start.z, dir.x, dir.y, dir.z, maxDist);
		return start.add(dir.scale(along)).add(0, -(along - middle) * MachineSoundMath.KILN_TILT_SIN, 0);
	}

	static int lumpCount(RotaryKilnBlockEntity.Parcel parcel) {
		return Math.min(4, parcel.stack.getCount() + 1);
	}

	static int lumpSeed(int parcelIndex, int lumpIndex) {
		return parcelIndex * 31 + lumpIndex * 17;
	}

	/** Cycle phase in [0, 1); lumps ride up until 0.7 then roll back down. */
	static float lumpPhase(float turn, int seed) {
		return Mth.frac(Math.abs(turn) * .8f + Mth.frac(seed * .618f));
	}

	@Override
	public boolean shouldRenderOffScreen(RotaryKilnBlockEntity be) {
		return true;
	}

	@Override
	protected void renderSafe(RotaryKilnBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer,
			int light, int overlay) {
		if (!be.isHead()) return;
		var state = be.getBlockState();
		var solid = buffer.getBuffer(RenderType.cutoutMipped());
		Direction front = be.front();
		int length = be.getLength();
		float turn = turn(be);
		ms.pushPose();
		ms.translate(.5, .5, .5);
		ms.mulPose(Axis.YP.rotationDegrees(-front.toYRot()));
		float middle = (length - 1) / 2f;
		boolean[] geared = new boolean[length];
		boolean driven = false;
		for (int i = 0; i < length; i++) driven |= geared[i] = !ring(i, length) && be.section(i) != null && be.section(i).isDriven();
		if (!driven) geared[length / 2] = true;
		int[] lights = new int[length];
		for (int i = 0; i < length; i++) lights[i] = LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().relative(front, i).above(2));
		for (int i = 0; i < length; i++) if (ring(i, length)) { // base and rollers under each tyre
			ms.pushPose();
			ms.translate(-.5, -.5 - (i - middle) * Mth.sin(TILT * Mth.DEG_TO_RAD), i - .5);
			CachedBuffers.partial(SUPPORT, state).light(lights[i]).renderInto(ms, solid);
			ms.translate(.5, .5, .5);
			DrumMillRenderer.renderRollers(state, ms, solid, turn, lights[i]);
			ms.popPose();
		}
		// tilt about the middle, front end down
		ms.translate(0, 0, middle);
		ms.mulPose(Axis.XP.rotationDegrees(TILT));
		ms.translate(0, 0, -middle);
		// the hood leans with the tube, so that its seal lies flat against the end
		ms.pushPose();
		ms.translate(-.5, -.5, -.5 + .15 / 16);
		CachedBuffers.partial(FEED, state).light(lights[0]).renderInto(ms, solid);
		ms.popPose();
		ms.pushPose();
		ms.mulPose(Axis.ZP.rotation(turn));
		int glow = LightTexture.pack(Mth.clamp((be.getTemperature() - 200) / 45, 0, 15), 0);
		for (int i = 0; i < length; i++) {
			ms.pushPose();
			ms.translate(-.5, -.5, i - .5);
			CachedBuffers.partial(SHELL, state).light(lights[i]).renderInto(ms, solid);
			if (ring(i, length)) CachedBuffers.partial(RING, state).light(lights[i]).renderInto(ms, solid);
			if (geared[i]) CachedBuffers.partial(GEAR, state).light(lights[i]).renderInto(ms, solid);
			CachedBuffers.partial(be.getTemperature() >= GLOW_C ? HOT_LINING : LINING, state).light(Math.max(glow, lights[i] & 0xF0)).renderInto(ms, solid);
			ms.popPose();
			if (geared[i]) {
				ms.pushPose();
				ms.translate(0, 0, i);
				DrumMillRenderer.renderTeeth(state, ms, solid, lights[i]);
				ms.popPose();
			}
		}
		ms.popPose();
		renderCharge(be, partialTicks, ms, buffer, turn, glow, overlay);
		ms.popPose();
	}

	private static boolean ring(int section, int length) {
		return section == 1 || section == length - 2 && length > 3;
	}

	/** Lumps ride up the wall with the turn and roll back down. */
	private void renderCharge(RotaryKilnBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer, float turn, int glow, int overlay) {
		var items = Minecraft.getInstance().getItemRenderer();
		int n = 0;
		for (var parcel : be.getParcels()) {
			for (int k = 0; k < lumpCount(parcel); k++) {
				int seed = lumpSeed(n, k);
				float phase = lumpPhase(turn, seed);
				float climb = (phase < .7f ? phase / .7f : (1 - phase) / .3f) * .8f * -Math.signum(be.getSpeed()) * be.front().getAxisDirection().getStep();
				ms.pushPose();
				ms.translate(0, 0, parcel.at - .5 + (k % 2) * .25);
				ms.mulPose(Axis.ZP.rotation(climb));
				ms.translate(0, -BORE + .12, 0);
				ms.mulPose(Axis.ZP.rotation(phase * 6.28f));
				ms.mulPose(Axis.YP.rotation(seed));
				ms.scale(.55f, .55f, .55f);
				items.renderStatic(parcel.stack, ItemDisplayContext.FIXED, Math.max(glow, LightTexture.pack(6, 6)), overlay, ms, buffer, be.getLevel(), seed);
				ms.popPose();
			}
			n++;
		}
	}
}
