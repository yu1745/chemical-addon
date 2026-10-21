package com.yu1745.chemicaladdon.gametest;

import static com.yu1745.chemicaladdon.gametest.GameTestFixtures.declared;

import java.util.Map;

import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.reactor.ReactorControllerBlockEntity;
import com.yu1745.chemicaladdon.registry.AllBlocks;
import com.yu1745.chemicaladdon.vessel.VesselPerf;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Performance baseline (docs/progress.md, 性能): N loaded 3x3x3 copper reactors
 * holding brine with soda ash and a little CaCl2 (calcite precipitates), timed through {@link VesselPerf}. Optional
 * and in their own batches so nothing else ticks alongside; the numbers are logged
 * ("[perf]") rather than asserted.
 */
@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class PerfGameTests {

	private static final int WARMUP = 40;
	private static final int MEASURE = 400;

	@GameTest(template = "empty_15", batch = "perf_1", required = false, timeoutTicks = WARMUP + MEASURE + 40)
	public static void perfOneReactor(GameTestHelper helper) {
		run(helper, 1);
	}

	@GameTest(template = "empty_15", batch = "perf_10", required = false, timeoutTicks = WARMUP + MEASURE + 40)
	public static void perfTenReactors(GameTestHelper helper) {
		run(helper, 10);
	}

	@GameTest(template = "empty_15", batch = "perf_27", required = false, timeoutTicks = WARMUP + MEASURE + 40)
	public static void perfTwentySevenReactors(GameTestHelper helper) {
		run(helper, 27);
	}

	private static void run(GameTestHelper helper, int count) {
		if (!Boolean.getBoolean("chemicaladdon.perf")) {
			helper.succeed(); // opt-in: ./gradlew runGameTestServer -Pperf
			return;
		}
		BlockState copper = AllBlocks.VESSEL_COPPER.get().defaultBlockState();
		int built = 0;
		for (int y = 1; y <= 9 && built < count; y += 4) {
			for (int x = 0; x <= 8 && built < count; x += 4) {
				for (int z = 1; z <= 9 && built < count; z += 4) {
					ReactorControllerBlockEntity be = buildSmall(helper, new BlockPos(x, y, z), copper);
					be.getTank().fill(declared(0.9, Map.of("NaCl", 2.0, "Na2CO3", 0.3, "CaCl2", 0.1), 1000),
						FluidAction.EXECUTE);
					built++;
				}
			}
		}
		final int vessels = built;
		helper.runAfterDelay(WARMUP, VesselPerf::reset);
		long[] wall = new long[1];
		helper.runAfterDelay(WARMUP, () -> wall[0] = System.nanoTime());
		helper.runAfterDelay(WARMUP + MEASURE, () -> {
			long ticks = VesselPerf.TICKS.get();
			long steps = VesselPerf.KERNEL_STEPS.get();
			double vesselMsPerServerTick = VesselPerf.TICK_NANOS.get() / 1e6 / MEASURE;
			double kernelMsPerStep = steps == 0 ? 0 : VesselPerf.KERNEL_NANOS.get() / 1e6 / steps;
			double wallMsPerTick = (System.nanoTime() - wall[0]) / 1e6 / MEASURE;
			ChemicalAddon.LOGGER.info(
				"[perf] vessels={} tickingControllers={} vesselTicks={} vessel-ms/server-tick={} kernel-steps={} skipped={} kernel-ms/step={} wall-ms/tick={}",
				vessels, VesselPerf.TICKED.size(), ticks, String.format("%.3f", vesselMsPerServerTick), steps,
				VesselPerf.KERNEL_SKIPS.get(), String.format("%.3f", kernelMsPerStep), String.format("%.2f", wallMsPerTick));
			helper.succeed();
		});
	}

	/** 3x3x3 shell with the controller in the middle of the north wall; interior is one block. */
	private static ReactorControllerBlockEntity buildSmall(GameTestHelper helper, BlockPos o, BlockState casing) {
		for (int dx = 0; dx < 3; dx++) for (int dy = 0; dy < 3; dy++) for (int dz = 0; dz < 3; dz++) {
			boolean interior = dx == 1 && dy == 1 && dz == 1;
			helper.setBlock(o.offset(dx, dy, dz), interior ? Blocks.AIR.defaultBlockState() : casing);
		}
		BlockPos controller = o.offset(1, 1, 0);
		helper.setBlock(controller, AllBlocks.REACTOR_CONTROLLER.get().defaultBlockState());
		ReactorControllerBlockEntity be = (ReactorControllerBlockEntity) helper.getBlockEntity(controller);
		helper.assertTrue(be.tryAssemble().ok(), "perf reactor at " + o + " should assemble");
		return be;
	}
}
