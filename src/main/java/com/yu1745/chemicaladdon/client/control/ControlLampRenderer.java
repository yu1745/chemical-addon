package com.yu1745.chemicaladdon.client.control;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.fluids.FluidPropagator;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.control.graph.CardType;
import com.yu1745.chemicaladdon.vessel.VesselBlockEntity;

import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Small valve lamp on every part the wiring graph controls: green with an upright handle = open, red and across = shut. */
public final class ControlLampRenderer {

	private static final PartialModel OPEN = partial("open");
	private static final PartialModel CLOSED = partial("closed");

	private ControlLampRenderer() {}

	private static PartialModel partial(String name) {
		return PartialModel.of(new ResourceLocation(ChemicalAddon.MODID, "block/control_lamp_" + name));
	}

	/** Forces partial registration before models are baked. */
	public static void init() {}

	/** Pose at the controller's block origin. */
	public static void render(VesselBlockEntity vessel, PoseStack ms, MultiBufferSource buffer) {
		if (vessel.control() == null || !vessel.isAssembled()) return;
		vessel.control().forEachGate((key, open) -> {
			if (key.type() == CardType.BURNER) return; // no single place; the goggles tell
			BlockPos o = key.pos().subtract(vessel.getBlockPos());
			Direction out = outward(vessel, key.type(), key.pos());
			var lamp = CachedBuffers.partial(open ? OPEN : CLOSED, vessel.getBlockState())
				.translate(o.getX() + 0.5f, o.getY() + 0.5f, o.getZ() + 0.5f);
			if (out.getAxis().isVertical()) lamp.rotateX(out == Direction.UP ? Mth.HALF_PI : -Mth.HALF_PI);
			else lamp.rotateY((180 - out.toYRot()) * Mth.DEG_TO_RAD);
			lamp.translate(-0.5f, -0.5f, -0.5f).light(LightTexture.FULL_BRIGHT).renderInto(ms, buffer.getBuffer(RenderType.solid()));
		});
	}

	private static Direction outward(VesselBlockEntity vessel, CardType type, BlockPos pos) {
		Direction inward = vessel.getInward();
		BlockState state = vessel.getLevel().getBlockState(pos);
		if ((type == CardType.INLET || type == CardType.GAS) && state.hasProperty(BlockStateProperties.FACING)) {
			return state.getValue(BlockStateProperties.FACING).getOpposite();
		}
		if (type == CardType.STIRRER) return Direction.UP;
		if (type == CardType.HOSE) return inward.getOpposite();
		if (type == CardType.PORT) {
			for (Direction d : Direction.values()) {
				var pipe = d == Direction.UP ? null : FluidPropagator.getPipe(vessel.getLevel(), pos.relative(d));
				if (pipe != null && pipe.canHaveFlowToward(vessel.getLevel().getBlockState(pos.relative(d)), d.getOpposite())) return d;
			}
		}
		BlockPos o = pos.subtract(vessel.getBlockPos());
		if (o.getY() < vessel.getInteriorBottomRelY()) return Direction.DOWN;
		if (o.getY() >= vessel.getRoofRelY()) return Direction.UP;
		int depth = o.getX() * inward.getStepX() + o.getZ() * inward.getStepZ();
		if (depth <= 0) return inward.getOpposite();
		if (depth >= vessel.getSize() - 1) return inward;
		Direction right = inward.getClockWise();
		return o.getX() * right.getStepX() + o.getZ() * right.getStepZ() > 0 ? right : right.getOpposite();
	}
}
