package com.yu1745.chemicaladdon.reactor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.blockEntity.renderer.SmartBlockEntityRenderer;

import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

/** Fluid and sludge-bed contents renderer for the open settling basin. */
public class SettlingBasinRenderer extends SmartBlockEntityRenderer<SettlingBasinBlockEntity> {

	public SettlingBasinRenderer(BlockEntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	protected void renderSafe(SettlingBasinBlockEntity basin, float partialTicks, PoseStack ms,
			MultiBufferSource buffer, int light, int overlay) {
		Direction inward = basin.getInward();
		if (inward == null || basin.getContentsMb() <= 0) return;
		Direction side = inward.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
		int size = basin.getSize(), half = (size - 1) / 2;
		int sMin = -half + 1, sMax = -half + size - 2;
		Vec3 c1 = new Vec3(side.getStepX() * sMin + inward.getStepX(), 0,
			side.getStepZ() * sMin + inward.getStepZ());
		Vec3 c2 = new Vec3(side.getStepX() * sMax + inward.getStepX() * (size - 2), 0,
			side.getStepZ() * sMax + inward.getStepZ() * (size - 2));
		float x1 = (float) Math.min(c1.x, c2.x), x2 = (float) Math.max(c1.x, c2.x) + 1;
		float z1 = (float) Math.min(c1.z, c2.z), z2 = (float) Math.max(c1.z, c2.z) + 1;
		BlockPos center = basin.getBlockPos().offset((int) ((x1 + x2) / 2),
			basin.getInteriorBottomRelY() + basin.getHeight() / 2, (int) ((z1 + z2) / 2));
		light = LightTexture.pack(basin.getLevel().getBrightness(LightLayer.BLOCK, center),
			basin.getLevel().getBrightness(LightLayer.SKY, center));

		ms.pushPose();
		ms.translate(0, basin.getInteriorBottomRelY(), 0);
		float top = basin.getRenderedLevel(partialTicks);
		float workingTop = top * (basin.getContentsMb() - basin.getClearLayer().getAmount()) / basin.getContentsMb();
		boolean crust = renderCrust(basin, x1, z1, x2, z2, ms, buffer, light);
		VesselFluidRenderer.render(basin.getTank(), x1, z1, x2, z2, workingTop, !crust, ms, buffer, light);
		if (!basin.getClearLayer().isEmpty() && top > workingTop) { // the finished batch floats on top
			VesselFluidRenderer.renderFluid(basin.getClearLayer(), x1 + 1 / 32f, workingTop, z1 + 1 / 32f,
				x2 - 1 / 32f, top, z2 - 1 / 32f, ms, buffer, light);
		}
		ms.popPose();
	}

	/** Salt heap height (blocks) for the mol lying on one cell: heaps flatten out as they grow. */
	private static float heapHeight(float mol) {
		return 1.25f * (1 - (float) Math.exp(-mol * 1.1f));
	}

	/** The salt bed as a relief that rakes push around. */
	private static boolean renderCrust(SettlingBasinBlockEntity basin, float x1, float z1, float x2, float z2,
			PoseStack ms, MultiBufferSource buffer, int light) {
		float[] target = basin.getCrust();
		int w = basin.getSize() - 2;
		if (target.length != w * w) return false;
		if (basin.shownCrust.length != target.length) basin.shownCrust = target.clone();
		float[] h = new float[target.length];
		float ease = 1 - (float) Math.exp(-net.minecraft.client.Minecraft.getInstance().getDeltaFrameTime() * 0.25f);
		boolean any = false;
		for (int i = 0; i < h.length; i++) {
			basin.shownCrust[i] += (target[i] - basin.shownCrust[i]) * ease;
			h[i] = heapHeight(basin.shownCrust[i]);
			any |= h[i] > 0.01f;
		}
		if (!any) return false;
		var sprite = net.minecraft.client.Minecraft.getInstance()
			.getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS)
			.apply(new net.minecraft.resources.ResourceLocation("block/calcite"));
		var out = buffer.getBuffer(net.minecraft.client.renderer.RenderType.solid());
		// a grid of half cells: cell centres carry their own height, edges and corners the mean of their neighbours
		int n = 2 * w;
		float[][] y = new float[n + 1][n + 1];
		for (int gx = 0; gx <= n; gx++) for (int gz = 0; gz <= n; gz++) {
			float sum = 0;
			int count = 0;
			for (int cx = (gx + 1) / 2 - 1; cx <= gx / 2; cx++) for (int cz = (gz + 1) / 2 - 1; cz <= gz / 2; cz++) {
				if (cx < 0 || cz < 0 || cx >= w || cz >= w) continue;
				sum += h[cx + cz * w];
				count++;
			}
			y[gx][gz] = count == 0 ? 0 : sum / count + 0.005f;
		}
		var pose = ms.last();
		for (int gx = 0; gx < n; gx++) for (int gz = 0; gz < n; gz++) {
			float[] c = {y[gx][gz], y[gx][gz + 1], y[gx + 1][gz + 1], y[gx + 1][gz]};
			if (Math.max(Math.max(c[0], c[1]), Math.max(c[2], c[3])) < 0.01f) continue;
			float nx = (c[0] + c[1] - c[2] - c[3]), nz = (c[0] + c[3] - c[1] - c[2]);
			float len = (float) Math.sqrt(nx * nx + nz * nz + 1);
			// light the slopes by hand, solid blocks get this from their baked quads
			int shade = (int) (255 * Math.max(0.6f, Math.min(1f, 1 / len + 0.25f * nx / len)));
			for (int k = 0; k < 4; k++) {
				int ox = k >= 2 ? 1 : 0, oz = k == 1 || k == 2 ? 1 : 0;
				out.vertex(pose.pose(), x1 + (gx + ox) / 2f, c[k], z1 + (gz + oz) / 2f)
					.color(shade, shade, shade, 255)
					.uv(sprite.getU((gx % 2 + ox) * 8), sprite.getV((gz % 2 + oz) * 8))
					.uv2(light).normal(pose.normal(), nx / len, 1 / len, nz / len).endVertex();
			}
		}
		return true;
	}

	@Override
	public boolean shouldRenderOffScreen(SettlingBasinBlockEntity basin) {
		return true;
	}
}
