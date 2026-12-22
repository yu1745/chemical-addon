package com.yu1745.chemicaladdon.reactor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.reactor.FilterPressBlockEntity.Phase;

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
import net.minecraft.world.level.block.state.BlockState;

/**
 * Animated Create wood-and-brass true vertical filter press (W x 3 x W).
 *
 * The top drive block accepts a vertical Create shaft that connects directly
 * into a single central brass leadscrew. Turning the screw lowers and raises
 * the horizontal platen and stacked filter plates between four corner brass
 * guide columns; the bottom manifold collects filtrate downwards.
 */
public class FilterPressRenderer extends KineticBlockEntityRenderer<FilterPressBlockEntity> {
	private static PartialModel partial(String name) {
		return PartialModel.of(new ResourceLocation(ChemicalAddon.MODID, "block/filter_press/" + name));
	}

	private static final PartialModel LEADSCREW = partial("leadscrew");
	private static final PartialModel PLATEN_FRAME = partial("platen_frame");
	private static final PartialModel PLATEN_HUB = partial("platen_hub");
	private static final PartialModel GUIDE_BUSHING = partial("guide_bushing");
	private static final PartialModel FILTER_PLATE = partial("filter_plate");
	private static final PartialModel CAKE_SLAB = partial("cake_slab");
	private static final PartialModel TIE_BAR = partial("tie_bar");
	private static final PartialModel TIE_COLLAR = partial("tie_collar");
	private static final PartialModel TROUGH = partial("trough");
	private static final PartialModel GAUGE_FACE = partial("gauge_face");
	private static final PartialModel GAUGE_NEEDLE = partial("gauge_needle");
	private static final PartialModel DRIP_STREAM = partial("drip_stream");
	private static final PartialModel GLASS_WALL = partial("glass_wall");
	private static final PartialModel LIQUID_VOLUME = partial("liquid_volume");

	/** Forces partial registration before Create/Flywheel bakes models. */
	public static void init() {}

	public FilterPressRenderer(BlockEntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	protected void renderSafe(FilterPressBlockEntity be, float partialTicks, PoseStack pose,
		MultiBufferSource buffer, int light, int overlay) {
		// Vertical Create drive shaft entering the top face of the drive block
		renderRotatingBuffer(be, CachedBuffers.block(KINETIC_BLOCK, shaft(getRotationAxisOf(be))),
			pose, buffer.getBuffer(RenderType.solid()), light);
		if (!be.isStructureValid() || be.getLevel() == null) return;

		BlockState state = be.getBlockState();
		Direction facing = state.getValue(FilterPressBlock.HORIZONTAL_FACING);
		int filterSize = be.getFilterSize();
		if (filterSize != 1 && filterSize != 3 && filterSize != 5) return;

		float extension = Mth.clamp(be.getPlatenExtension(partialTicks), 0f, 1f);
		float progress = Mth.clamp(be.getProgress(partialTicks), 0f, 1f);
		Phase phase = be.getCyclePhase();
		boolean running = be.isRunning();
		float time = AnimationTickHolder.getRenderTime(be.getLevel());

		// Full outer multiblock cube W x W x W (3x3x3, 5x5x5, 7x7x7) — matching large reactors 1:1!
		int outerSize = filterSize + 2;
		float half = outerSize * 0.5f - 0.08f;
		float chamberTopY = 0.24f;
		float chamberBotY = -(outerSize - 1) + 0.72f;
		int plateCount = filterSize == 1 ? 3 : filterSize == 3 ? 5 : 7;

		float stackThick = plateCount * 0.085f;
		float platenOpenY = -0.02f;
		float platenClosedY = chamberBotY + 0.16f + stackThick;
		float platenY = Mth.lerp(extension, platenOpenY, platenClosedY);

		int innerLight = Math.max(light, LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().below()));
		int frontLight = Math.max(innerLight, LevelRenderer.getLightColor(be.getLevel(),
			FilterPressStructure.at(be.getBlockPos(), facing, 0, (filterSize + 1) / 2 + 1, 1)));
		int cakeColor = be.getCakeColor();
		int filtrateColor = be.getFiltrateColor();
		int slurryColor = be.getSlurryColor();
		float slurryFill = be.getSlurryFill();

		pose.pushPose();
		pose.translate(0.5f, 0.5f, 0.5f);
		pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
		pose.translate(-0.5f, -0.5f, -0.5f);

		renderVerticalGuideColumns(state, half, chamberBotY, chamberTopY, pose, buffer, innerLight);
		renderVerticalLeadScrew(extension, state, outerSize, pose, buffer, innerLight);
		renderHorizontalPlaten(state, outerSize, half, platenY, pose, buffer, innerLight);
		renderHorizontalPlatePack(state, outerSize, plateCount, chamberBotY, platenOpenY, platenClosedY,
			extension, phase, progress, running, time, cakeColor, pose, buffer, innerLight);
		renderTroughAndDrips(state, outerSize, chamberBotY, phase, progress, running, time, filtrateColor, pose, buffer, innerLight);
		renderLiquidVolume(state, outerSize, chamberBotY, platenY, phase, progress, slurryFill, running, time, slurryColor, pose, buffer, innerLight);
		renderGlassSideWalls(state, outerSize, chamberBotY, chamberTopY, pose, buffer, innerLight);
		renderPressureGauge(state, outerSize, phase, extension, progress, running, time, pose, buffer, frontLight);

		pose.popPose();
	}

	/** Four vertical corner brass guide columns (single Y axis, open 360-degree sightlines). */
	private static void renderVerticalGuideColumns(BlockState state, float half, float botY, float topY,
		PoseStack pose, MultiBufferSource buffer, int light) {
		var solid = buffer.getBuffer(RenderType.solid());
		float height = topY - botY + 0.14f;
		float[] coords = { 0.5f - half, 0.5f + half };
		for (float x : coords) {
			for (float z : coords) {
				CachedBuffers.partial(TIE_BAR, state)
					.translate(x, botY - 0.06f, z)
					.rotateX(-Mth.HALF_PI)
					.scale(1f, 1f, height)
					.translate(-0.5f, -0.5f, 0f)
					.light(light)
					.renderInto(pose, solid);
				CachedBuffers.partial(TIE_COLLAR, state)
					.translate(x, botY - 0.06f, z)
					.rotateX(-Mth.HALF_PI)
					.translate(-0.5f, -0.5f, 0f)
					.light(light)
					.renderInto(pose, solid);
				CachedBuffers.partial(TIE_COLLAR, state)
					.translate(x, topY + 0.08f, z)
					.rotateX(Mth.HALF_PI)
					.translate(-0.5f, -0.5f, 0f)
					.light(light)
					.renderInto(pose, solid);
			}
		}
	}

	/** Single vertical brass leadscrew directly coupled to the top Create shaft. */
	private static void renderVerticalLeadScrew(float extension, BlockState state, int outerSize,
		PoseStack pose, MultiBufferSource buffer, int light) {
		var solid = buffer.getBuffer(RenderType.solid());
		float screwLenScale = outerSize == 3 ? 1.18f : outerSize == 5 ? 2.80f : 4.45f;
		// Upper brass shaft coupling joining the Create shaft straight to the screw
		CachedBuffers.partial(TIE_COLLAR, state)
			.translate(0.5f, 0.14f, 0.5f)
			.rotateX(Mth.HALF_PI)
			.scale(1.65f, 1.65f, 1.35f)
			.translate(-0.5f, -0.5f, 0f)
			.light(light)
			.renderInto(pose, solid);
		// Leadscrew rotates in exact lockstep with vertical platen stroke
		CachedBuffers.partial(LEADSCREW, state)
			.translate(0.5f, 0.12f, 0.5f)
			.rotateY(extension * 8f * (float) Math.PI)
			.rotateX(Mth.HALF_PI)
			.scale(1f, 1f, screwLenScale)
			.translate(-0.5f, -0.5f, -0.375f)
			.light(light)
			.renderInto(pose, solid);
	}

	private static void renderHorizontalPlaten(BlockState state, int outerSize, float half,
		float platenY, PoseStack pose, MultiBufferSource buffer, int light) {
		var solid = buffer.getBuffer(RenderType.solid());
		float s = outerSize - 0.14f;

		CachedBuffers.partial(PLATEN_FRAME, state)
			.translate(0.5f, platenY, 0.5f)
			.rotateX(Mth.HALF_PI)
			.scale(s, s, 0.85f)
			.translate(-0.5f, -0.5f, -0.08f)
			.light(light)
			.renderInto(pose, solid);

		// Unscaled center thrust nut hugging the vertical leadscrew
		CachedBuffers.partial(PLATEN_HUB, state)
			.translate(0.5f, platenY + 0.05f, 0.5f)
			.rotateX(Mth.HALF_PI)
			.translate(-0.5f, -0.5f, -0.04f)
			.light(light)
			.renderInto(pose, solid);

		// Four unscaled corner guide bushings sliding up/down the vertical columns
		float[] coords = { 0.5f - half, 0.5f + half };
		for (float x : coords) {
			for (float z : coords) {
				CachedBuffers.partial(GUIDE_BUSHING, state)
					.translate(x, platenY, z)
					.rotateX(Mth.HALF_PI)
					.translate(-0.5f, -0.5f, -0.06f)
					.light(light)
					.renderInto(pose, solid);
			}
		}
	}

	private static void renderHorizontalPlatePack(BlockState state, int outerSize, int plateCount,
		float botY, float platenOpenY, float platenClosedY, float extension, Phase phase,
		float progress, boolean running, float time, int cakeColor,
		PoseStack pose, MultiBufferSource buffer, int light) {
		var solid = buffer.getBuffer(RenderType.solid());
		float s = outerSize - 0.24f;

		float[] plateYs = new float[plateCount];
		for (int i = 0; i < plateCount; i++) {
			float t = (i + 1f) / (plateCount + 1f);
			float openY = Mth.lerp(t, botY + 0.08f, platenOpenY - 0.10f);
			float closedY = Mth.lerp(t, botY + 0.04f, platenClosedY - 0.08f);
			float lag = t * 0.18f;
			float localExt = Mth.clamp((extension - lag) / (1f - lag), 0f, 1f);
			float y = Mth.lerp(localExt, openY, closedY);

			if (phase == Phase.DISCHARGING && running) {
				y += Mth.sin(time * 0.95f + i * 1.4f) * 0.015f * (1f - progress * 0.7f);
			}
			plateYs[i] = y;

			CachedBuffers.partial(FILTER_PLATE, state)
				.translate(0.5f, y, 0.5f)
				.rotateX(Mth.HALF_PI)
				.scale(s, s, 0.72f)
				.translate(-0.5f, -0.5f, -0.04f)
				.light(light)
				.renderInto(pose, solid);
		}

		boolean showCake = (phase == Phase.HOLD_FILTERING && progress > 0.02f)
			|| phase == Phase.OPENING
			|| (phase == Phase.DISCHARGING && progress < 0.98f);
		if (!showCake) return;

		float thickness = switch (phase) {
			case HOLD_FILTERING -> Mth.lerp(progress, 0.012f, 0.056f);
			case OPENING, DISCHARGING -> 0.056f;
			default -> 0f;
		};
		if (thickness <= 0.005f) return;

		for (int i = 0; i < plateCount - 1; i++) {
			float midY = (plateYs[i] + plateYs[i + 1]) * 0.5f;
			if (phase == Phase.DISCHARGING) {
				float delay = i * 0.09f;
				float localP = Mth.clamp((progress - delay) / (1f - delay), 0f, 1f);
				if (localP >= 0.99f) continue;
				float dropY = localP * localP * 1.05f;
				float slideZ = localP * 0.30f;
				float tilt = localP * (14f + (i % 3) * 5f);
				float shrink = 1f - localP * 0.36f;

				CachedBuffers.partial(CAKE_SLAB, state)
					.translate(0.5f, midY - dropY, 0.5f + slideZ)
					.rotateX(Mth.HALF_PI + tilt * Mth.DEG_TO_RAD)
					.scale(s * shrink, s * shrink, thickness)
					.translate(-0.5f, -0.5f, -0.5f)
					.color(cakeColor)
					.light(light)
					.renderInto(pose, solid);
			} else {
				CachedBuffers.partial(CAKE_SLAB, state)
					.translate(0.5f, midY, 0.5f)
					.rotateX(Mth.HALF_PI)
					.scale(s, s, thickness)
					.translate(-0.5f, -0.5f, -0.5f)
					.color(cakeColor)
					.light(light)
					.renderInto(pose, solid);
			}
		}
	}

	private static void renderTroughAndDrips(BlockState state, int outerSize, float botY,
		Phase phase, float progress, boolean running, float time, int filtrateColor,
		PoseStack pose, MultiBufferSource buffer, int light) {
		var solid = buffer.getBuffer(RenderType.solid());
		float edgeX = -(outerSize - 1) * 0.5f;
		float frontZ = 0.5f + outerSize * 0.5f - 0.20f;

		CachedBuffers.partial(TROUGH, state)
			.translate(edgeX, botY - 0.22f, frontZ - 0.5f)
			.scale(outerSize, 1f, 0.45f)
			.light(light)
			.renderInto(pose, solid);

		if (phase == Phase.HOLD_FILTERING && running) {
			var trans = buffer.getBuffer(RenderType.translucent());
			float flow = Mth.clamp(progress * 2.2f, 0.35f, 1.0f);
			float halfSpan = (outerSize - 0.35f) * 0.5f;
			int drips = outerSize <= 3 ? 3 : outerSize == 5 ? 5 : 7;
			for (int i = 0; i < drips; i++) {
				float frac = i / (drips - 1f);
				float x = Mth.lerp(frac, 0.5f - halfSpan * 0.78f, 0.5f + halfSpan * 0.78f);
				float pulse = 0.72f + 0.28f * Mth.sin(time * 0.65f + i * 1.6f);
				CachedBuffers.partial(DRIP_STREAM, state)
					.translate(x - 0.5f, botY - 0.16f, frontZ - 0.5f)
					.scale(0.55f * flow * pulse, 0.26f, 0.55f * flow)
					.color(filtrateColor)
					.light(light)
					.renderInto(pose, trans);
			}
		}
	}

	/** Real translucent slurry liquid surface that drains downward as the platen compresses, exposing the cake. */
	private static void renderLiquidVolume(BlockState state, int outerSize, float botY, float platenY,
		Phase phase, float progress, float slurryFill, boolean running, float time, int slurryColor,
		PoseStack pose, MultiBufferSource buffer, int light) {
		float effectiveFill = switch (phase) {
			case IDLE, CLOSING -> slurryFill;
			case HOLD_FILTERING -> Math.max(0.04f, slurryFill * (1f - progress * 0.90f));
			case OPENING -> Math.max(0f, slurryFill * 0.08f * (1f - progress));
			case DISCHARGING -> 0f;
		};
		if (effectiveFill <= 0.01f) return;

		float maxTop = Math.min(-0.04f, platenY - 0.02f);
		float maxH = Math.max(0.04f, maxTop - botY);
		float wobble = running ? Mth.sin(time * 0.25f) * 0.008f : 0f;
		float h = Mth.clamp(maxH * effectiveFill + wobble, 0.02f, maxH);
		float s = outerSize - 0.12f;

		CachedBuffers.partial(LIQUID_VOLUME, state)
			.translate(0.5f, botY, 0.5f)
			.scale(s, h, s)
			.translate(-0.5f, 0f, -0.5f)
			.color(slurryColor)
			.light(light)
			.renderInto(pose, buffer.getBuffer(RenderType.translucent()));
	}

	/** Framed industrial glass walls forming the true outer shell flush with the side nozzles. */
	private static void renderGlassSideWalls(BlockState state, int outerSize, float botY, float topY,
		PoseStack pose, MultiBufferSource buffer, int light) {
		var trans = buffer.getBuffer(RenderType.translucent());
		float h = topY - botY;
		float span = outerSize - 0.02f;
		float dist = outerSize * 0.5f - 0.01f;
		for (int i = 0; i < 4; i++) {
			float yaw = i * Mth.HALF_PI;
			CachedBuffers.partial(GLASS_WALL, state)
				.translate(0.5f, botY, 0.5f)
				.rotateY(yaw)
				.translate(0f, 0f, dist)
				.scale(span, h, 1f)
				.translate(-0.5f, 0f, -0.5f)
				.light(light)
				.renderInto(pose, trans);
		}
	}

	/** Pressure gauge mounted cleanly on the front upper glass edge (zero plate occlusion). */
	private static void renderPressureGauge(BlockState state, int outerSize, Phase phase, float extension,
		float progress, boolean running, float time, PoseStack pose, MultiBufferSource buffer, int light) {
		var cutout = buffer.getBuffer(RenderType.cutout());
		var solid = buffer.getBuffer(RenderType.solid());

		float pressure = switch (phase) {
			case IDLE -> 0f;
			case CLOSING -> extension * extension * 0.45f;
			case HOLD_FILTERING -> {
				float base = Mth.lerp(progress, 0.48f, 0.92f);
				float microPulse = running ? Mth.sin(time * 0.42f) * 0.025f : 0f;
				yield Mth.clamp(base + microPulse, 0f, 1f);
			}
			case OPENING -> Math.max(0f, (1f - progress) * 0.5f);
			case DISCHARGING -> 0f;
		};

		float gx = 0.5f;
		float gy = 0.16f;
		float gz = 0.5f + outerSize * 0.5f + 0.01f;
		float gScale = 0.92f;

		CachedBuffers.partial(GAUGE_FACE, state)
			.translate(gx - 0.5f * gScale, gy - 0.5f * gScale, gz)
			.scale(gScale, gScale, 1f)
			.light(light)
			.renderInto(pose, cutout);

		float needleDeg = Mth.lerp(pressure, 135f, -135f);
		CachedBuffers.partial(GAUGE_NEEDLE, state)
			.translate(gx, gy, gz + 0.055f)
			.rotateZ(needleDeg * Mth.DEG_TO_RAD)
			.scale(gScale, gScale, 1f)
			.translate(-0.5f, -0.5f, 0f)
			.light(light)
			.renderInto(pose, solid);
	}

	@Override
	public boolean shouldRenderOffScreen(FilterPressBlockEntity be) {
		return true;
	}
}
