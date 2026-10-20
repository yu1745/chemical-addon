package com.yu1745.chemicaladdon.reactor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.yu1745.chemicaladdon.ChemicalAddon;

import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

/** Motion layer for the screw filter press: one leadscrew and one NxN platen. */
public class FilterPressRenderer extends KineticBlockEntityRenderer<FilterPressBlockEntity> {
	private static final PartialModel LEADSCREW = PartialModel.of(
		new ResourceLocation(ChemicalAddon.MODID, "block/filter_press/leadscrew"));
	private static final PartialModel PLATEN = PartialModel.of(
		new ResourceLocation(ChemicalAddon.MODID, "block/filter_press/platen"));

	/** Forces partial registration before Create/Flywheel bakes models. */
	public static void init() {}
	public FilterPressRenderer(BlockEntityRendererProvider.Context context) { super(context); }

	@Override protected void renderSafe(FilterPressBlockEntity be, float partialTicks, PoseStack pose,
		MultiBufferSource buffer, int light, int overlay) {
		// No Flywheel visual is registered for this custom machine. Render only
		// the input shaft kinetically; the housing is already baked in the chunk.
		renderRotatingBuffer(be, CachedBuffers.block(KINETIC_BLOCK, shaft(getRotationAxisOf(be))),
			pose, buffer.getBuffer(RenderType.solid()), light);
		if (!be.isStructureValid() || be.getLevel() == null) return;

		BlockState state = be.getBlockState();
		Direction facing = state.getValue(FilterPressBlock.HORIZONTAL_FACING);
		int filterSize = be.getFilterSize();
		if (filterSize != 1 && filterSize != 3 && filterSize != 5) return;

		// This is the synchronized state-machine output. It remains fixed during
		// HOLD_FILTERING; it deliberately is not a sine/progress-only animation.
		float extension = be.getPlatenExtension(partialTicks);
		float platenZ = .65f + .60f * extension;
		int movingLight = Math.max(light, LevelRenderer.getLightColor(be.getLevel(),
			be.getBlockPos().relative(facing)));

		// Both partials are authored facing south (+Z), so their local Z becomes
		// the machine axis after this rotation for all four horizontal facings.
		pose.pushPose();
		pose.translate(.5f, .5f, .5f);
		pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
		pose.translate(-.5f, -.5f, -.5f);
		renderLeadScrew(extension, state, pose, buffer, movingLight);
		renderPlaten(state, filterSize, platenZ, movingLight, pose, buffer);
		pose.popPose();
	}

	private static void renderLeadScrew(float extension, BlockState state, PoseStack pose,
		MultiBufferSource buffer, int light) {
		SuperByteBuffer screw = CachedBuffers.partial(LEADSCREW, state);
		// Fixed .15 block/revolution lead: four turns for the .60 block stroke.
		// Position is authoritative, so reversing, pausing and saving never jump angle.
		screw.rotateCentered(extension * 8 * (float) Math.PI, Direction.SOUTH).light(light);
		screw.renderInto(pose, buffer.getBuffer(RenderType.solid()));
	}

	private static void renderPlaten(BlockState state, int filterSize, float platenZ, int light,
		PoseStack pose, MultiBufferSource buffer) {
		// Shift the one-cell model before scaling it into a single continuous NxN
		// plate. It is never emitted once per screen block.
		float edge = -(filterSize - 1) * .5f + .025f;
		CachedBuffers.partial(PLATEN, state)
			.translate(edge, edge, platenZ)
			.scale(filterSize - .05f, filterSize - .05f, 1)
			.light(light)
			.renderInto(pose, buffer.getBuffer(RenderType.solid()));
	}

	@Override public boolean shouldRenderOffScreen(FilterPressBlockEntity be) { return true; }
}
