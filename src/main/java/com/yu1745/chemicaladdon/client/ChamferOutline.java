package com.yu1745.chemicaladdon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yu1745.chemicaladdon.reactor.VesselCasingBlock;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderHighlightEvent;

/**
 * Selection outline of a chamfered shell corner. Its shape is a 1 px staircase
 * approximating the diagonal, and the vanilla outline would trace every step, a
 * dense comb of lines standing proud of the slanted face. This draws the nine
 * edges of the real triangular prism (tools/gen_chamfer_obj.py) instead.
 */
public final class ChamferOutline {

	private ChamferOutline() {
	}

	public static void onRenderHighlight(RenderHighlightEvent.Block event) {
		var level = net.minecraft.client.Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		BlockPos pos = event.getTarget().getBlockPos();
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof VesselCasingBlock) || state.getValue(VesselCasingBlock.CHAMFER) == 0) {
			return;
		}
		event.setCanceled(true);
		// corner 1 (outer corner south-east) keeps the triangle (0,0) (1,0) (0,1) in (x, z);
		// the others are quarter turns clockwise seen from above, as the blockstate rotates the model
		double[][] tri = { { 0, 0 }, { 1, 0 }, { 0, 1 } };
		for (int turn = 1; turn < state.getValue(VesselCasingBlock.CHAMFER); turn++) {
			for (double[] p : tri) {
				double x = p[0];
				p[0] = 1 - p[1];
				p[1] = x;
			}
		}
		Vec3 cam = event.getCamera().getPosition();
		PoseStack.Pose pose = event.getPoseStack().last();
		VertexConsumer lines = event.getMultiBufferSource().getBuffer(RenderType.lines());
		double ox = pos.getX() - cam.x, oy = pos.getY() - cam.y, oz = pos.getZ() - cam.z;
		for (int i = 0; i < 3; i++) {
			double[] a = tri[i], b = tri[(i + 1) % 3];
			line(pose, lines, ox + a[0], oy, oz + a[1], ox + b[0], oy, oz + b[1]);         // bottom
			line(pose, lines, ox + a[0], oy + 1, oz + a[1], ox + b[0], oy + 1, oz + b[1]); // top
			line(pose, lines, ox + a[0], oy, oz + a[1], ox + a[0], oy + 1, oz + a[1]);     // upright
		}
	}

	/** One outline segment, in the vanilla hit-outline colour (LevelRenderer#renderShape). */
	private static void line(PoseStack.Pose pose, VertexConsumer lines, double x1, double y1, double z1,
		double x2, double y2, double z2) {
		float dx = (float) (x2 - x1), dy = (float) (y2 - y1), dz = (float) (z2 - z1);
		float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
		dx /= len;
		dy /= len;
		dz /= len;
		lines.vertex(pose.pose(), (float) x1, (float) y1, (float) z1).color(0f, 0f, 0f, 0.4f)
			.normal(pose.normal(), dx, dy, dz).endVertex();
		lines.vertex(pose.pose(), (float) x2, (float) y2, (float) z2).color(0f, 0f, 0f, 0.4f)
			.normal(pose.normal(), dx, dy, dz).endVertex();
	}
}
