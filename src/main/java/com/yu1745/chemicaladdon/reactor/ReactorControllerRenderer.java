package com.yu1745.chemicaladdon.reactor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.foundation.blockEntity.renderer.SmartBlockEntityRenderer;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.fluid.Mixture;
import com.yu1745.chemicaladdon.fluid.Miscibility;

import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.animation.AnimationTickHolder;
import net.createmod.catnip.math.VecHelper;
import net.createmod.catnip.platform.ForgeCatnipServices;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fluids.FluidStack;

/**
 * Renders the vessel interior: the fluid surface (a semi-transparent "pot of
 * soup" — liquids layered upward from the floor, gases hanging from the top)
 * and the item buffer floating ON the surface, half-submerged with a gentle
 * bobbing. Handles any n x n x n shell size (interior (n-2)^3). Fluid rendering
 * reuses Create's catnip FluidRenderHelper, animated by a client-side LerpedFloat
 * chasing the synced ABSOLUTE surface height (fill × interior height, so a
 * capacity change with the amount unchanged never twitches the surface).
 */
public class ReactorControllerRenderer extends SmartBlockEntityRenderer<ReactorControllerBlockEntity> {

	/** Global speed multiplier for item drift / bob / roll (lower = slower, lazier motion). */
	private static final float MOTION_SPEED = 0.2f;

	private static PartialModel hardware(String name) {
		return PartialModel.of(new ResourceLocation(ChemicalAddon.MODID, "block/vessel_hardware/" + name));
	}

	private static final PartialModel RIM_SEGMENT = hardware("rim_segment");
	private static final PartialModel HOOP_SEGMENT = hardware("hoop_segment");
	private static final PartialModel BASE_SKIRT = hardware("base_skirt");
	private static final PartialModel CORNER_STRAP = hardware("corner_strap");
	private static final PartialModel LID_SLAB = hardware("lid_slab");
	private static final PartialModel LID_CHAMFER = hardware("lid_chamfer");
	private static final PartialModel LID_HUB = hardware("lid_hub");
	private static final PartialModel LID_EDGE = hardware("lid_edge");
	private static final PartialModel RELIEF_VENT = hardware("relief_vent");
	private static final PartialModel REACTOR_CONSOLE = hardware("reactor_console");

	/** Forces partial registration before Create/Flywheel bakes models. */
	public static void init() {}

	public ReactorControllerRenderer(BlockEntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	protected void renderSafe(ReactorControllerBlockEntity reactor, float partialTicks, PoseStack ms,
		MultiBufferSource buffer, int light, int overlay) {
		super.renderSafe(reactor, partialTicks, ms, buffer, light, overlay);

		Direction inward = reactor.getInward();
		if (inward == null) {
			return; // client hasn't received the structure yet
		}
		// §C: while the vessel is de-assembled (a wall brick broke) the remaining
		// lower shell still stands — keep rendering the residual surface at its
		// lowered level. Empty vessels (or a client that hasn't learned of the
		// residual yet) skip.
		if (!reactor.isAssembled() && reactor.getTank().getTotalAmount() <= 0) {
			return;
		}
		int size = reactor.getSize();
		int height = reactor.getHeight();

		// interior footprint in controller-local coordinates (the (n-2)^2 hollow core)
		Direction side = inward.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
		int half = (size - 1) / 2;
		int sMin = -half + 1;
		int sMax = -half + size - 2;
		Vec3 c1 = new Vec3(side.getStepX() * sMin + inward.getStepX(), 0,
			side.getStepZ() * sMin + inward.getStepZ());
		Vec3 c2 = new Vec3(side.getStepX() * sMax + inward.getStepX() * (size - 2), 0,
			side.getStepZ() * sMax + inward.getStepZ() * (size - 2));
		float x1 = (float) Math.min(c1.x, c2.x);
		float x2 = (float) Math.max(c1.x, c2.x) + 1;
		float z1 = (float) Math.min(c1.z, c2.z);
		float z2 = (float) Math.max(c1.z, c2.z) + 1;
		float cx = (x1 + x2) / 2f;
		float cz = (z1 + z2) / 2f;

		// light is sampled at the vessel interior (the controller block sits in
		// the wall and is nearly unlit — contents must use the light of the spot
		// they actually occupy: open vessels get full skylight, sealed ones go dark)
		BlockPos centerPos = reactor.getBlockPos().offset((int) cx,
			reactor.getInteriorBottomRelY() + height / 2, (int) cz);
		light = LightTexture.pack(reactor.getLevel().getBrightness(LightLayer.BLOCK, centerPos),
			reactor.getLevel().getBrightness(LightLayer.SKY, centerPos));

		// Emit the complete B1 shaft and impeller from this controller BER. Both the
		// air-exposed and submerged shaft sections must precede the coordinated fluid
		// translucent pass; normal depth testing still prevents visibility through walls.
		renderStirringAssemblies(reactor, partialTicks, ms, buffer, inward, side, half);

		// Everything below (floating items + the fluid body) renders relative to
		// the interior FLOOR, which sits ringLayer below the controller's own
		// layer — the controller may be mounted on ANY ring, and measuring from
		// its own layer would float the whole contents ringLayer blocks too high.
		float floorY = reactor.getInteriorBottomRelY();

		// Outer Create brass-and-bronze vessel silhouette (flanged top rim, hoops,
		// stepped base skirt, chamfered corner straps, and autoclave dome when sealed).
		if (reactor.isAssembled()) {
			int outerLight = Math.max(light, LevelRenderer.getLightColor(reactor.getLevel(),
				reactor.getBlockPos().relative(inward.getOpposite())));
			renderOuterVesselHardware(reactor, size, height, floorY, cx, cz, ms, buffer, outerLight);
			renderControllerConsole(reactor, inward, ms, buffer, outerLight);
		}

		ms.pushPose();
		ms.translate(0, floorY, 0);

		float renderTime = AnimationTickHolder.getRenderTime(reactor.getLevel());
		// motion (drift / bob / roll / pitch rock) runs on a scaled clock so the whole
		// animation can be sped up or slowed down from one constant (MOTION_SPEED)
		float t = renderTime * MOTION_SPEED;

		// --- fluid-surface height: compute WITHOUT drawing yet. Items must render
		// before the fluid so their submerged parts show through the translucent
		// fluid (the fluid writes depth; rendering it first would depth-cull every
		// item fragment behind its front faces). getRenderedLevel is already the
		// ABSOLUTE surface height in blocks — the vessel's height/capacity may
		// change (brick break/place) while the amount stays put, and an animated
		// fraction × an instantly-new height would twitch the surface. ---
		float levelHeight = reactor.getRenderedLevel(partialTicks);
		float liquidSurface = liquidSurfaceHeight(reactor, levelHeight);

		// --- item pass: float on the fluid surface, half-submerged, bobbing ---
		int itemCount = 0;
		for (int i = 0; i < reactor.getItems().getSlots(); i++) {
			if (!reactor.getItems().getStackInSlot(i).isEmpty()) {
				itemCount++;
			}
		}

		// surface the items float on (below any gas layer); empty vessel -> near the floor
		float surfaceY = Math.max(liquidSurface, 0.125f);
		boolean floating = reactor.getFillState() > 0;

		if (itemCount > 0) {
			// Free-drift positions roam the WHOLE interior footprint (two sines per
			// axis, large amplitude) — not a small pocket. A lightweight pairwise
			// repulsion (O(n^2), n <= 4) then separates any items that drift too
			// close, so they share the vessel without overlapping. Everything is a
			// pure function of time -> no per-item state, deterministic per frame.
			float interiorR = Math.max(0.1f, (size - 2) * 0.5f - 0.35f);
			float[] posX = new float[itemCount];
			float[] posZ = new float[itemCount];
			float[] velX = new float[itemCount];
			float[] velZ = new float[itemCount];

			int idx = 0;
			for (int slot = 0; slot < reactor.getItems().getSlots(); slot++) {
				if (reactor.getItems().getStackInSlot(slot).isEmpty()) {
					continue;
				}
				if (floating) {
					// roam the full footprint; the two periods are incommensurate so the
					// path never retraces (an organic Lissajous wander)
					float ax = t / 9.1f + slot * 2.3f;
					float az = t / 11.7f + slot * 3.7f;
					posX[idx] = Mth.sin(ax) * interiorR;
					posZ[idx] = Mth.cos(az) * interiorR;
					// analytic velocity (derivative of position) -> heading of motion
					velX[idx] = Mth.cos(ax) / 9.1f * interiorR;
					velZ[idx] = -Mth.sin(az) / 11.7f * interiorR;
				} else {
					// dry vessel: rest at a fixed ring anchor near the floor, no motion
					float a = itemCount == 1 ? 0 : idx * (float) (2.0 * Math.PI / itemCount);
					float ar = itemCount == 1 ? 0 : interiorR;
					posX[idx] = (float) Math.cos(a) * ar;
					posZ[idx] = (float) Math.sin(a) * ar;
				}
				idx++;
			}

			// pairwise repulsion: nudge apart any pair closer than minDist (a few
			// relaxation passes), then clamp back inside the footprint.
			float minDist = 0.55f;
			for (int iter = 0; iter < 3 && itemCount > 1; iter++) {
				for (int i = 0; i < itemCount; i++) {
					for (int j = i + 1; j < itemCount; j++) {
						float ddx = posX[i] - posX[j];
						float ddz = posZ[i] - posZ[j];
						float d = (float) Math.sqrt(ddx * ddx + ddz * ddz);
						float overlap = minDist - d;
						if (overlap > 0 && d > 1e-4f) {
							float nx = ddx / d * overlap * 0.5f;
							float nz = ddz / d * overlap * 0.5f;
							posX[i] += nx; posZ[i] += nz;
							posX[j] -= nx; posZ[j] -= nz;
						}
					}
				}
			}
			for (int i = 0; i < itemCount; i++) {
				posX[i] = Math.max(-interiorR, Math.min(interiorR, posX[i]));
				posZ[i] = Math.max(-interiorR, Math.min(interiorR, posZ[i]));
			}

			RandomSource rng = RandomSource.create(reactor.getBlockPos().hashCode());
			ms.pushPose();
			ms.translate(cx, surfaceY - 0.1f, cz);

			idx = 0;
			for (int slot = 0; slot < reactor.getItems().getSlots(); slot++) {
				ItemStack stack = reactor.getItems().getStackInSlot(slot);
				if (stack.isEmpty()) {
					continue;
				}
				float px = posX[idx], pz = posZ[idx];

				// vertical bob: sum of two incommensurate sines (gentle, never metronomic)
				float bob = 0;
				if (floating) {
					bob = (Mth.sin(t / 12f + slot) + 0.5f * Mth.sin(t / 7.3f + slot * 1.7f)) * 1 / 32f;
				}

				ms.pushPose();
				ms.translate(px, bob, pz);

				// orientation: face the direction of travel (heading), barrel-roll about
				// the side axis so the item tumbles as it drifts, plus a gentle pitch
				// rock. Nothing is locked — items turn and roll with their motion.
				float yawDeg;
				float rollDeg;
				float pitchDeg;
				if (floating) {
					float speed = (float) Math.sqrt(velX[idx] * velX[idx] + velZ[idx] * velZ[idx]);
					yawDeg = speed > 1e-3f
						? (float) Math.toDegrees(Math.atan2(velZ[idx], velX[idx]))
						: slot * 47 + 35; // near-stationary: stable fallback heading
					rollDeg = (t * 1.5f + slot * 60f) % 360f;            // slow continuous barrel roll
					pitchDeg = 65 + 6 * Mth.sin(t / 8.3f + slot * 2.1f); // lay flat + gentle rock
				} else {
					yawDeg = slot * 47 + 35;
					rollDeg = 0;
					pitchDeg = 65;
				}
				ms.mulPose(Axis.YP.rotationDegrees(yawDeg));
				ms.mulPose(Axis.ZP.rotationDegrees(rollDeg));
				ms.mulPose(Axis.XP.rotationDegrees(pitchDeg));

				// a small heap per stack (visible even at low counts); tight scatter
				// keeps the pile at this item's position, clear of the others.
				int copies = 1 + stack.getCount() / 4;
				for (int i = 0; i < copies; i++) {
					ms.pushPose();
					Vec3 scatter = VecHelper.offsetRandomly(Vec3.ZERO, rng, 1 / 24f);
					ms.translate(scatter.x, scatter.y, scatter.z);
					Minecraft.getInstance().getItemRenderer()
						.renderStatic(stack, ItemDisplayContext.GROUND, light, overlay, ms, buffer,
							Minecraft.getInstance().level, 0);
					ms.popPose();
				}
				ms.popPose();
				idx++;
			}
			ms.popPose();
		}

		// Bubble geometry is submitted before the translucent fluid, exactly like
		// submerged items. The later fluid pass blends over it; a normal particle
		// batch drawn after the fluid would fail its depth test and disappear.
		renderGasBubbles(reactor, floorY, liquidSurface, renderTime, ms, buffer, light);

		// --- fluid pass: drawn AFTER the items. Because the fluid renders in the
		// translucent pass (which writes depth) and is flushed after the item
		// geometry, the submerged item fragments — already in the framebuffer —
		// show through the translucent fluid instead of being depth-culled. ---
		if (levelHeight > 1 / 1024f) {
			VesselFluidRenderer.render(reactor, x1, z1, x2, z2, levelHeight, ms, buffer, light);
		}
		if (reactor instanceof TowerControllerBlockEntity tower) {
			// upper stages: each its own contents, from the tray below it up
			var stages = tower.getStages();
			for (int i = 1; i < stages.size(); i++) {
				var stage = stages.get(i);
				int capacity = stage.tank.getTankCapacity(0);
				if (capacity <= 0 || stage.tank.getTotalAmount() <= 0) {
					continue;
				}
				ms.pushPose();
				ms.translate(0, stage.bottomRing, 0);
				VesselFluidRenderer.render(stage.tank, x1, z1, x2, z2,
					stage.rings * Math.min(1f, stage.tank.getTotalAmount() / (float) capacity), ms, buffer, light);
				ms.popPose();
			}
		}
		ms.popPose();
	}

	private void renderGasBubbles(ReactorControllerBlockEntity reactor, float floorY, float liquidSurface,
		float renderTime, PoseStack ms, MultiBufferSource buffer, int light) {
		if (!reactor.isAssembled() || liquidSurface <= 0f) {
			return;
		}
		Direction inward = reactor.getInward();
		Direction side = inward.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
		BlockPos origin = reactor.getBlockPos();
		int half = (reactor.getSize() - 1) / 2;
		int floorRel = reactor.getInteriorBottomRelY() - 1;
		int roofRel = reactor.getRoofRelY();
		for (int s = -half; s <= half; s++) {
			for (int d = 0; d < reactor.getSize(); d++) {
				for (int y = floorRel; y <= roofRel; y++) {
					boolean shell = y == floorRel || y == roofRel || s == -half || s == half
						|| d == 0 || d == reactor.getSize() - 1;
					if (!shell) {
						continue;
					}
					BlockPos pos = origin.offset(side.getStepX() * s + inward.getStepX() * d, y,
						side.getStepZ() * s + inward.getStepZ() * d);
					BlockEntity entity = reactor.getLevel().getBlockEntity(pos);
					if (!(entity instanceof GasDistributorBlockEntity distributor) || !distributor.hasRecentFlow()) {
						continue;
					}
					Direction facing = distributor.getBlockState().getValue(GasDistributorBlock.FACING);
					double outletX = pos.getX() - origin.getX() + 0.5d + facing.getStepX() * 0.55d;
					double outletY = pos.getY() - origin.getY() - floorY + 0.5d + facing.getStepY() * 0.55d;
					double outletZ = pos.getZ() - origin.getZ() + 0.5d + facing.getStepZ() * 0.55d;
					if (outletY >= liquidSurface) {
						continue;
					}
					int count = Mth.ceil(GasDistributorMath.particleRate(distributor.getRecentFlowMb()) * 4d);
					RandomSource random = RandomSource.create(pos.asLong());
					for (int i = 0; i < count; i++) {
						float phaseSeed = random.nextFloat();
						float phase = Mth.frac(renderTime * 0.055f + phaseSeed);
						float radius = 0.035f + random.nextFloat() * 0.035f;
						double driftX = Mth.sin(phase * Mth.TWO_PI + i) * 0.08d;
						double driftZ = Mth.cos(phase * Mth.TWO_PI + i * 1.7f) * 0.08d;
						float bx = (float) (outletX + driftX);
						float by = (float) Mth.lerp(phase, outletY, liquidSurface - radius);
						float bz = (float) (outletZ + driftZ);
						renderTintedBox(0xB0FFFFFF, bx - radius, by - radius, bz - radius,
							bx + radius, by + radius, bz + radius, ms, buffer, light);
					}
				}
			}
		}
	}

	/**
	 * Render all roof-plane stirring heads through the controller's solid pass.
	 * The head BER remains responsible for the shaft, but the impeller is emitted
	 * here so its depth relationship with this vessel's translucent body is fixed
	 * by the vanilla BER pass order rather than by the iteration order of two BEs.
	 */
	private void renderStirringAssemblies(ReactorControllerBlockEntity reactor, float partialTicks, PoseStack ms,
		MultiBufferSource buffer, Direction inward, Direction side, int half) {
		if (!reactor.isAssembled() || reactor.getLevel() == null) {
			return;
		}

		BlockPos origin = reactor.getBlockPos();
		int roofY = reactor.getRoofRelY();
		VertexConsumer vb = null;
		for (int s = -half; s <= half; s++) {
			for (int d = 0; d < reactor.getSize(); d++) {
				BlockPos headPos = origin.offset(side.getStepX() * s + inward.getStepX() * d,
					roofY, side.getStepZ() * s + inward.getStepZ() * d);
				BlockEntity entity = reactor.getLevel().getBlockEntity(headPos);
				if (!(entity instanceof StirringHeadBlockEntity head) || !head.isOnRoofPlane()) {
					continue;
				}
				if (vb == null) {
					vb = buffer.getBuffer(RenderType.solid());
				}
				ms.pushPose();
				ms.translate(headPos.getX() - origin.getX(), headPos.getY() - origin.getY(),
					headPos.getZ() - origin.getZ());
				StirringHeadRenderer.renderAssembly(head, partialTicks, ms, vb);
				ms.popPose();
			}
		}
	}

	/**
	 * Renders the octagonal brass-and-bronze silhouette hardware hugging the assembled
	 * vessel's chamfered footprint: overhanging bolted top rim (沿), horizontal boiler
	 * hoops, stepped base skirt, corner edge straps, and — for closed/sealed vessels —
	 * a stepped autoclave dome with central boss and dual pressure relief vents.
	 */
	private void renderOuterVesselHardware(ReactorControllerBlockEntity reactor, int size, int height,
		float floorY, float cx, float cz, PoseStack ms, MultiBufferSource buffer, int light) {
		var solid = buffer.getBuffer(RenderType.solid());
		var state = reactor.getBlockState();
		float baseY = floorY - 1.0f;
		float topY = baseY + height;
		float half = size * 0.5f;
		float flatLen = Math.max(0.5f, size - 2f);
		float chamferOffset = half - 0.5f;
		float chamferLen = (float) Math.sqrt(2.0);
		float chamferRadius = (half - 0.5f) * (float) Math.sqrt(2.0) - 0.01f;

		// Top bolted flange rim (沿) & stepped base skirt around all 4 flat sides + 4 chamfers
		float rimY = topY - 0.78f;
		for (int i = 0; i < 4; i++) {
			float yaw = i * Mth.HALF_PI;
			// Flat face segments
			CachedBuffers.partial(RIM_SEGMENT, state)
				.translate(cx, rimY, cz).rotateY(yaw).translate(-flatLen * 0.5f, 0f, half)
				.scale(flatLen, 1f, 1f).light(light).renderInto(ms, solid);
			CachedBuffers.partial(BASE_SKIRT, state)
				.translate(cx, baseY, cz).rotateY(yaw).translate(-flatLen * 0.5f, 0f, half)
				.scale(flatLen, 1f, 1f).light(light).renderInto(ms, solid);

			// 45° chamfered corner bevel segments
			float cyaw = yaw + Mth.HALF_PI * 0.5f;
			CachedBuffers.partial(RIM_SEGMENT, state)
				.translate(cx, rimY, cz).rotateY(cyaw).translate(-chamferLen * 0.5f, 0f, chamferRadius)
				.scale(chamferLen, 1f, 1f).light(light).renderInto(ms, solid);
			CachedBuffers.partial(BASE_SKIRT, state)
				.translate(cx, baseY, cz).rotateY(cyaw).translate(-chamferLen * 0.5f, 0f, chamferRadius)
				.scale(chamferLen, 1f, 1f).light(light).renderInto(ms, solid);

			// Vertical brass corner straps seated flush at the exact flat-to-chamfer miter seams
			for (int edgeSide = -1; edgeSide <= 1; edgeSide += 2) {
				CachedBuffers.partial(CORNER_STRAP, state)
					.translate(cx, baseY, cz).rotateY(yaw)
					.translate(edgeSide * flatLen * 0.5f - 0.5f, 0f, half - 0.48f)
					.scale(1f, height, 1f).light(light).renderInto(ms, solid);
			}
		}

		// Sparse, understated horizontal tension bands (0 on 3-tall, 1 on 4..5-tall, 2 on 6..7-tall)
		int hoopCount = height <= 3 ? 0 : height <= 5 ? 1 : 2;
		for (int h = 1; h <= hoopCount; h++) {
			float hy = baseY + height * (h / (float) (hoopCount + 1)) - 0.5f;
			for (int i = 0; i < 4; i++) {
				float yaw = i * Mth.HALF_PI;
				float cyaw = yaw + Mth.HALF_PI * 0.5f;
				CachedBuffers.partial(HOOP_SEGMENT, state)
					.translate(cx, hy, cz).rotateY(yaw).translate(-flatLen * 0.5f, 0f, half)
					.scale(flatLen, 1f, 1f).light(light).renderInto(ms, solid);
				CachedBuffers.partial(HOOP_SEGMENT, state)
					.translate(cx, hy, cz).rotateY(cyaw).translate(-chamferLen * 0.5f, 0f, chamferRadius)
					.scale(chamferLen, 1f, 1f).light(light).renderInto(ms, solid);
			}
		}

		// Closed / sealed vessel: exact octagonal chamfered lid matching the 45° shell + Create flywheel
		if (!reactor.isOpen()) {
			float lidY = topY - 0.02f;
			float lidSy = 0.65f;
			// Non-overlapping center square + 4 cardinal wings filling the octagonal flat interior
			CachedBuffers.partial(LID_SLAB, state)
				.translate(cx - flatLen * 0.5f, lidY, cz - flatLen * 0.5f)
				.scale(flatLen, lidSy, flatLen).light(light).renderInto(ms, solid);
			for (int i = 0; i < 4; i++) {
				float yaw = i * Mth.HALF_PI;
				CachedBuffers.partial(LID_SLAB, state)
					.translate(cx, lidY, cz).rotateY(yaw)
					.translate(-flatLen * 0.5f, 0f, half - 1.0f)
					.scale(flatLen, lidSy, 1.0f).light(light).renderInto(ms, solid);
				// Exact 45° triangular lid corner matching vessel_chamfer.obj
				float cyaw = yaw;
				float ox = (i == 0 || i == 1) ? (half - 1.0f) : -half;
				float oz = (i == 0 || i == 3) ? (half - 1.0f) : -half;
				// Rotate each SE (+X,+Z) corner triangle into its matching quadrant
				CachedBuffers.partial(LID_CHAMFER, state)
					.translate(cx + ox + 0.5f, lidY, cz + oz + 0.5f)
					.rotateY(cyaw)
					.translate(-0.5f, 0f, -0.5f)
					.scale(1.0f, lidSy, 1.0f).light(light).renderInto(ms, solid);
				// Flush dark-bronze outer lip on both flat & chamfered top edges
				CachedBuffers.partial(LID_EDGE, state)
					.translate(cx, lidY, cz).rotateY(yaw)
					.translate(-flatLen * 0.5f, 0f, half - 0.0875f)
					.scale(flatLen, lidSy, 1.0f).light(light).renderInto(ms, solid);
				float edgeCyaw = yaw + Mth.HALF_PI * 0.5f;
				CachedBuffers.partial(LID_EDGE, state)
					.translate(cx, lidY, cz).rotateY(edgeCyaw)
					.translate(-chamferLen * 0.5f, 0f, chamferRadius - 0.0875f)
					.scale(chamferLen, lidSy, 1.0f).light(light).renderInto(ms, solid);
			}
			// Central radial ribs & stuffing-box collar
			float hubW = size - 0.40f;
			CachedBuffers.partial(LID_HUB, state)
				.translate(cx - hubW * 0.5f, lidY, cz - hubW * 0.5f)
				.scale(hubW, lidSy, hubW).light(light).renderInto(ms, solid);

			// Create's built-in brass flywheel raised cleanly above the lid, connected by Create's shaft
			float wheelScale = size == 3 ? 0.62f : size == 5 ? 0.96f : 1.28f;
			CachedBuffers.partial(AllPartialModels.SHAFT, state)
				.translate(cx, topY + 0.18f, cz)
				.scale(1.0f, 0.72f, 1.0f)
				.translate(-0.5f, 0f, -0.5f)
				.light(light).renderInto(ms, solid);
			CachedBuffers.partial(AllPartialModels.FLYWHEEL, state)
				.translate(cx, topY + 0.78f, cz)
				.scale(wheelScale, 0.55f, wheelScale)
				.translate(-0.5f, -0.5f, -0.5f)
				.light(light).renderInto(ms, solid);

			float ventOff = Math.max(0.72f, size * 0.28f);
			CachedBuffers.partial(RELIEF_VENT, state)
				.translate(cx + ventOff, topY + 0.14f, cz - ventOff * 0.35f)
				.rotateY(Mth.HALF_PI)
				.scale(0.82f, 0.82f, 0.82f)
				.translate(-0.5f, 0f, -0.5f)
				.light(light).renderInto(ms, solid);
		}
	}

	/** Outward-projecting 3D wall-mounted reactor control console with recessed screen & tactile buttons. */
	private void renderControllerConsole(ReactorControllerBlockEntity reactor, Direction inward,
		PoseStack ms, MultiBufferSource buffer, int light) {
		Direction outward = inward.getOpposite();
		float yaw = -outward.toYRot();
		CachedBuffers.partial(REACTOR_CONSOLE, reactor.getBlockState())
			.translate(0.5f, 0.5f, 0.5f)
			.rotateY(yaw * Mth.DEG_TO_RAD)
			.translate(-0.5f, -0.5f, 0.48f)
			.light(light)
			.renderInto(ms, buffer.getBuffer(RenderType.solid()));
	}

	/**
	 * Height of the top of the non-gas (liquid) region — the surface items float on
	 * (gases hang above it). Computed without drawing so the item pass can run
	 * before the fluid pass (items must render first to show through the fluid).
	 */
	private float liquidSurfaceHeight(ReactorControllerBlockEntity reactor, float levelHeight) {
		if (levelHeight <= 1 / 1024f) {
			return 0;
		}
		List<FluidStack> fluids = reactor.getTank().getFluids();
		int total = reactor.getTank().getTotalAmount();
		if (fluids.isEmpty() || total <= 0) {
			return 0;
		}
		int liquidAmount = 0;
		for (FluidStack f : fluids) {
			if (!isGas(f)) {
				liquidAmount += f.getAmount();
			}
		}
		return levelHeight * liquidAmount / total;
	}

	/** Render a neutral-texture box tinted by {@code color} (decolorised texture × tint). */
	private void renderTintedBox(int color, float x1, float y1, float z1, float x2, float y2, float z2,
		PoseStack ms, MultiBufferSource buffer, int light) {
		FluidStack render = new FluidStack(Mixture.fluid(), 1000);
		render.getOrCreateTag().putInt(Mixture.KEY_COLOR, color);
		ForgeCatnipServices.FLUID_RENDERER.renderFluidBox(render, x1, y1, z1, x2, y2, z2, buffer, ms, light, false, false);
	}

	private static boolean isGas(FluidStack fluid) {
		return Miscibility.isGas(fluid);
	}

	@Override
	public boolean shouldRenderOffScreen(ReactorControllerBlockEntity reactor) {
		// the interior (fluid + items) can extend up to 7 blocks from the controller
		// block, beyond the default per-block render culling
		return true;
	}
}
