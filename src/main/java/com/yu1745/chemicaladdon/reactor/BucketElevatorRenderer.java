package com.yu1745.chemicaladdon.reactor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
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
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Chain of buckets: up at the back, over the top wheel, down at the front. */
public class BucketElevatorRenderer extends SafeBlockEntityRenderer<BucketElevatorBlockEntity> {

	/** on the rising side: centred in the block, mouth up, chain on its +Z side, half a block of chain long */
	private static final PartialModel BUCKET = partial("bucket_elevator_bucket");
	/** centred in the block, axle along X */
	private static final PartialModel SPROCKET = partial("bucket_elevator_sprocket");
	/** from the axles to the middle of the buckets, in blocks */
	private static final float RADIUS = 4 / 16f;
	private static final float SPACING = .5f;

	private static PartialModel partial(String name) {
		return PartialModel.of(new ResourceLocation(ChemicalAddon.MODID, "block/" + name));
	}

	/** Forces the partials to register before models bake. */
	public static void init() {}

	public BucketElevatorRenderer(BlockEntityRendererProvider.Context context) {}

	/** Point on the vertical elevator column nearest to `from` (shared with audio). */
	static Vec3 nearestPoint(BucketElevatorBlockEntity be, Vec3 from) {
		Vec3 start = Vec3.atCenterOf(be.getBlockPos());
		double along = MachineSoundMath.clampAlongSegment(from.x, from.y, from.z, start.x, start.y, start.z, 0, 1, 0, Math.max(0, be.getLength() - 1));
		return start.add(0, along, 0);
	}

	/** Normalized bucket-pass phase in [0, 1) tied to the actual chain position (shared with audio). */
	static float chainPhase(BucketElevatorBlockEntity be) {
		int length = be.getLength();
		if (length < 2) return 0f;
		float height = length - 1, loop = 2 * height + 2 * Mth.PI * RADIUS;
		int buckets = Math.round(loop / SPACING);
		float apart = loop / buckets;
		double travelled = AnimationTickHolder.getRenderTime(be.getLevel()) * be.travel();
		return (float) (travelled % apart) / apart;
	}

	@Override
	protected void renderSafe(BucketElevatorBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
		var state = be.getBlockState();
		var out = buffer.getBuffer(RenderType.cutoutMipped());
		if (((SectionBlock) state.getBlock()).hasShaftTowards(be.getLevel(), be.getBlockPos(), state, be.front().getClockWise()))
			KineticBlockEntityRenderer.renderRotatingKineticBlock(be, KineticBlockEntityRenderer.shaft(be.front().getClockWise().getAxis()), ms, out, light);
		int length = be.getLength();
		if (!be.isHead() || length < 2) return;

		int[] lights = new int[length];
		for (int i = 0; i < length; i++) lights[i] = LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().above(i));
		float height = length - 1, loop = 2 * height + 2 * Mth.PI * RADIUS;
		int buckets = Math.round(loop / SPACING);
		float apart = loop / buckets;
		double travelled = AnimationTickHolder.getRenderTime(be.getLevel()) * be.travel();
		float phase = (float) (travelled % apart);

		// which bucket holds what; parcels move with the chain, so they stay in theirs
		ItemStack[] load = new ItemStack[buckets];
		for (var parcel : be.getParcels()) {
			double at = Math.min(height, parcel.at + (be.isBlocked() ? 0 : partialTicks * be.travel()));
			load[Math.floorMod(Math.round((float) ((at - phase) / apart)), buckets)] = parcel.stack;
		}

		ms.pushPose();
		ms.translate(.5, .5, .5);
		ms.mulPose(Axis.YP.rotationDegrees(-be.front().toYRot()));
		float wheel = (float) (travelled / RADIUS % Mth.TWO_PI);
		for (int end = 0; end < 2; end++) {
			ms.pushPose();
			ms.translate(0, end * height, 0);
			ms.mulPose(Axis.XP.rotation(wheel));
			CachedBuffers.partial(SPROCKET, state).translate(-.5f, -.5f, -.5f).light(lights[end * (length - 1)]).renderInto(ms, out);
			ms.popPose();
		}
		for (int i = 0; i < buckets; i++) {
			float s = i * apart + phase, half = Mth.PI * RADIUS;
			// place on the loop: centre of turning, and angle turned from the rising side
			float y, angle;
			if (s < height) { y = s; angle = 0; }
			else if (s < height + half) { y = height; angle = (s - height) / RADIUS; }
			else if (s < 2 * height + half) { y = 2 * height + half - s; angle = Mth.PI; }
			else { y = 0; angle = Mth.PI + (s - 2 * height - half) / RADIUS; }
			int lit = lights[Mth.clamp(Math.round(y), 0, length - 1)];
			ms.pushPose();
			ms.translate(0, y, 0);
			ms.mulPose(Axis.XP.rotation(angle));
			ms.translate(0, 0, -RADIUS);
			CachedBuffers.partial(BUCKET, state).translate(-.5f, -.5f, -.5f).light(lit).renderInto(ms, out);
			if (load[i] != null) {
				ms.translate(0, 2 / 16f, -.5 / 16f);
				ms.mulPose(Axis.YP.rotationDegrees(i * 67));
				ms.scale(.35f, .35f, .35f);
				Minecraft.getInstance().getItemRenderer().renderStatic(load[i], ItemDisplayContext.FIXED, lit, overlay, ms, buffer, be.getLevel(), i);
				out = buffer.getBuffer(RenderType.cutoutMipped());
			}
			ms.popPose();
		}
		ms.popPose();
	}
}
