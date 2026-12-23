package com.yu1745.chemicaladdon.gametest;

import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

import com.simibubi.create.content.kinetics.belt.BeltBlock;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltPart;
import com.simibubi.create.content.kinetics.belt.BeltSlope;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.yu1745.chemicaladdon.ChemicalAddon;
import com.yu1745.chemicaladdon.composition.parity.Kernel;
import com.yu1745.chemicaladdon.composition.parity.KernelSolutionState;
import com.yu1745.chemicaladdon.fluid.Mixture;
import com.yu1745.chemicaladdon.reactor.ReactorTank;
import com.yu1745.chemicaladdon.reactor.SettlingBasinBlockEntity;
import com.yu1745.chemicaladdon.registry.AllBlocks;
import com.yu1745.chemicaladdon.registry.AllGameplayItems;
import com.yu1745.chemicaladdon.source.SeawaterIntakeBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Long measurement of the sea salt line, not a regression test: does nothing unless
 * run/measure.properties exists (scenarios=..., ticks=..., boost=1). Writes run/measure.csv.
 */
@GameTestHolder(ChemicalAddon.MODID)
@PrefixGameTestTemplate(false)
public class SeaSaltMeasure {

	private static PrintWriter out;
	private static int now;

	private static void log(String fmt, Object... args) {
		out.println(now + "," + String.format(Locale.ROOT, fmt, args));
		out.flush();
	}

	private interface Scenario {
		void tick();
		void report();
	}

	@GameTest(template = "empty_15", timeoutTicks = 20_000_000)
	public static void measureSeaSaltLine(GameTestHelper helper) {
		Path config = Path.of("measure.properties");
		if (!Files.exists(config)) {
			helper.succeed();
			return;
		}
		Properties p = new Properties();
		try (var in = Files.newBufferedReader(config)) {
			p.load(in);
			out = new PrintWriter(Files.newBufferedWriter(Path.of(p.getProperty("out", "measure.csv"))));
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
		int ticks = Integer.parseInt(p.getProperty("ticks"));
		int every = Integer.parseInt(p.getProperty("every", "1200"));
		double boost = Double.parseDouble(p.getProperty("boost", "1"));
		helper.getLevel().setDayTime(1000);
		helper.getLevel().setWeatherParameters(20_000_000, 0, false, false);
		helper.getLevel().getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING).set(false, null);
		helper.getLevel().getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_RANDOMTICKING).set(0, null);
		int day = 0;
		for (int t = 0; t < 24000; t += 10) {
			helper.getLevel().setDayTime(t);
			helper.getLevel().updateSkyBrightness();
			if (helper.getLevel().isDay()) day += 10;
		}
		helper.getLevel().setDayTime(1000);
		helper.getLevel().updateSkyBrightness();
		log("daylight,isDay for %d of 24000 ticks", day);
		List<Scenario> all = new ArrayList<>();
		int z = 20;
		for (String s : p.getProperty("scenarios").split(",")) {
			BlockPos o = new BlockPos(4, 0, z);
			z += 64;
			for (int cx = -1; cx <= (s.contains("tail") ? 1 : 2); cx++) for (int cz = -1; cz <= (s.contains("tail") ? 4 : 1); cz++) {
				BlockPos at = helper.absolutePos(o).offset(cx * 16, 0, cz * 16);
				helper.getLevel().setChunkForced(at.getX() >> 4, at.getZ() >> 4, true);
			}
			int dirt = 0;
			BlockPos sample = null;
			for (BlockPos q : BlockPos.betweenClosed(o.offset(-5, 0, -4), o.offset(45, 14, 60))) {
				int qx = q.getX() - o.getX(), qy = q.getY(), qz = q.getZ() - o.getZ();
				if (qx == -5 || qx == 45 || qy == 0 || qy == 14 || qz == -4 || qz == 60) {
					// the arena is cut out of natural ground: keep gravel, water and lava out
					helper.getLevel().setBlock(helper.absolutePos(q), Blocks.GLASS.defaultBlockState(), 2);
					continue;
				}
				if (helper.getBlockState(q).isAir()) continue;
				dirt++;
				if (sample == null) sample = q.immutable();
				helper.getLevel().setBlock(helper.absolutePos(q), Blocks.AIR.defaultBlockState(), 2);
			}
			log("clear,%s,%d blocks, first %s at y=%d", s, dirt, sample, helper.absolutePos(o).getY());
			String[] a = s.trim().split(":");
			all.add(switch (a[0]) {
				case "pond" -> new Line(helper, s.trim(), o, Integer.parseInt(a[1]), 0, boost, s.contains("+sludge"), true, s.contains("+nofeed"));
				case "line" -> new Line(helper, s.trim(), o, Integer.parseInt(a[1]), Integer.parseInt(a[2]), boost, s.contains("+sludge"), !s.contains("+keepbittern"), false);
				case "tail" -> new Tail(helper, s.trim(), o, a[1]);
				default -> throw new IllegalArgumentException(s);
			});
		}
		long[] worst = new long[3];
		long[] wall = {System.nanoTime()};
		// not onEachTick: that queues one entry per tick up to the timeout
		helper.startSequence().thenWaitUntil(() -> {
			now++;
			long spent = System.nanoTime() - worst[2]; // one whole server tick, measuring included
			worst[2] = System.nanoTime();
			if (now == 1) spent = 0;
			if (spent > worst[0]) worst[0] = spent;
			if (spent > 50_000_000) worst[1]++;
			all.forEach(Scenario::tick);
			if (now % every == 0) {
				all.forEach(Scenario::report);
				log("wall,ms_per_tick,%.3f,worst server tick %.0f ms,%d ticks over 50 ms", (System.nanoTime() - wall[0]) / 1e6 / every, worst[0] / 1e6, worst[1]);
				worst[0] = worst[1] = 0;
				wall[0] = System.nanoTime();
			}
			if (now < ticks) throw new net.minecraft.gametest.framework.GameTestAssertException("measuring");
			out.close();
		}).thenSucceed();
	}

	// ------------------------------------------------------------------ helpers

	private static Object peek(Object target, String field) {
		try {
			Field f = SettlingBasinBlockEntity.class.getDeclaredField(field);
			f.setAccessible(true);
			return f.get(target);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Dissolved element totals and solids ("s:" suspended / "b:" bed) of a stack, in mol. */
	private static void inventory(FluidStack stack, Map<String, Double> into) {
		KernelSolutionState state = stack.isEmpty() ? null : Mixture.engineSolution(stack);
		if (state == null) return;
		double factor = (double) stack.getAmount() / state.referenceMb();
		boolean totals = false;
		for (String line : state.raw().split("\n")) {
			String t = line.trim();
			if (t.startsWith("-totals")) {
				totals = true;
			} else if (totals) {
				String[] kv = t.split("\\s+");
				if (kv.length != 2 || t.startsWith("-")) break;
				into.merge(kv[0].replaceAll("\\(.*", ""), Double.parseDouble(kv[1]) * factor, Double::sum);
			}
		}
		for (var solid : state.solids()) {
			String name = solid.speciesId().substring(solid.speciesId().indexOf(':') + 1);
			into.merge((solid.location() == KernelSolutionState.SolidLocation.SEDIMENT ? "b:" : "s:") + name, solid.mol() * factor, Double::sum);
		}
	}

	private static Map<String, Double> inventory(SettlingBasinBlockEntity pond) {
		Map<String, Double> map = new TreeMap<>();
		pond.getTank().getFluids().forEach(f -> inventory(f, map));
		inventory(pond.getClearLayer(), map);
		inventory((FluidStack) peek(pond, "sludge"), map);
		return map;
	}

	private static double sodium(Map<String, Double> inv) {
		return inv.getOrDefault("Na", 0d) + inv.getOrDefault("b:rock_salt", 0d) + inv.getOrDefault("s:rock_salt", 0d);
	}

	private static String show(Map<String, Double> inv) {
		StringBuilder b = new StringBuilder();
		inv.forEach((k, v) -> { if (v > 1e-4 && !k.equals("H") && !k.equals("O")) b.append(String.format(Locale.ROOT, "%s=%.4g ", k, v)); });
		return b.toString().trim();
	}

	private static void motor(GameTestHelper h, BlockPos p, Direction facing, int rpm) {
		h.setBlock(p, com.simibubi.create.AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(BlockStateProperties.FACING, facing));
		speed(h, p, rpm);
	}

	private static void speed(GameTestHelper h, BlockPos p, int rpm) {
		((SmartBlockEntity) h.getBlockEntity(p)).getBehaviour(ScrollValueBehaviour.TYPE).setValue(rpm);
	}

	/** Eastward pump, cogwheel on top, motor east of the cogwheel. */
	private static void pump(GameTestHelper h, BlockPos p) {
		h.setBlock(p, com.simibubi.create.AllBlocks.MECHANICAL_PUMP.getDefaultState().setValue(BlockStateProperties.FACING, Direction.EAST));
		h.setBlock(p.above(), com.simibubi.create.AllBlocks.COGWHEEL.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
		motor(h, p.above().east(), Direction.WEST, 256);
	}

	private static void gauge(GameTestHelper h, BlockPos p, int baume) {
		h.setBlock(p, AllBlocks.BAUME_GAUGE_PANEL.get().defaultBlockState().setValue(DirectionalBlock.FACING, Direction.NORTH));
		((SmartBlockEntity) h.getBlockEntity(p)).getBehaviour(ScrollValueBehaviour.TYPE).setValue(baume / 2);
	}

	private static int take(GameTestHelper h, AABB area, Item item) {
		int n = 0;
		for (ItemEntity e : h.getLevel().getEntitiesOfClass(ItemEntity.class, area)) {
			if (!e.getItem().is(item)) continue;
			n += e.getItem().getCount();
			e.discard();
		}
		return n;
	}

	/** Piston-driven beam of rakes across a pond whose first interior cell is {@code first}, heading east. */
	private static class Rake {
		final GameTestHelper h;
		final BlockPos motor;
		final int rpm, stroke;

		/** At 32 rpm the first movement step already leaves the parked column, which then is never swept; 16 rpm sweeps it. */
		Rake(GameTestHelper h, BlockPos first, int width, int rpm) {
			this.h = h;
			this.rpm = rpm;
			stroke = rpm > 16 ? 150 : 200;
			int mid = width / 2;
			for (int i = 0; i < width; i++) {
				h.setBlock(first.offset(0, 1, i), com.simibubi.create.AllBlocks.ANDESITE_CASING.getDefaultState());
				h.setBlock(first.offset(0, 0, i), AllBlocks.SALT_RAKE.getDefaultState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
			}
			var beam = new AABB(h.absolutePos(first.above())).minmax(new AABB(h.absolutePos(first.offset(0, 1, width - 1))));
			h.getLevel().addFreshEntity(new com.simibubi.create.content.contraptions.glue.SuperGlueEntity(h.getLevel(), beam));
			for (int i = 1; i < width; i++) {
				h.setBlock(first.offset(-1 - i, 1, mid), com.simibubi.create.AllBlocks.PISTON_EXTENSION_POLE.getDefaultState()
					.setValue(BlockStateProperties.FACING, Direction.EAST));
			}
			BlockState piston = com.simibubi.create.AllBlocks.STICKY_MECHANICAL_PISTON.getDefaultState().setValue(BlockStateProperties.FACING, Direction.EAST);
			for (boolean along : new boolean[] {true, false}) {
				var tried = piston.setValue(com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE, along);
				if (((com.simibubi.create.content.kinetics.base.IRotate) tried.getBlock()).getRotationAxis(tried) == Direction.Axis.Z) piston = tried;
			}
			h.setBlock(first.offset(-1, 1, mid), piston);
			motor = first.offset(-1, 1, mid + 1);
			motor(h, motor, Direction.NORTH, rpm);
		}

		/** @return true at the start of a forward sweep */
		boolean tick() {
			if (now % stroke != 0) return false;
			boolean forward = now % (2 * stroke) == 0;
			speed(h, motor, forward ? rpm : -rpm);
			return forward;
		}
	}

	// ------------------------------------------------------------ ponds and lines

	/** intake → pump → concentrator (24 °Bé) → pump → crystalliser (34 °Bé) → rake. */
	private static class Line implements Scenario {
		final GameTestHelper h;
		final String name;
		final SettlingBasinBlockEntity conc, crys;
		final Rake rake;
		/** Same rates as the real pumps, but moved in one lump every 10 ticks (the pond settles every 10): far fewer mixing solves. */
		final boolean lump, noFeed;
		/** Release batches as plans/processes.md says, where the shipped code does not (see {@link #releaseAsPlanned}). */
		final boolean planned;
		final int feedPer10;
		final boolean sludgeDrain, bitternDrain;
		final IFluidHandler concSide, concBottom, crysSide;
		final AABB area;
		int lastConc, lastCrys, layerA, layerB, prevFeedReport;
		long fed, evapA, evapB, moved, sunk, bittern, sludgeMb;
		final Map<String, Double> sunkInv = new TreeMap<>(), bitternInv = new TreeMap<>(), sludgeInv = new TreeMap<>();
		long raked, lastRaked;
		int batchesA, batchesB, lastReleaseA;
		final int until;

		Line(GameTestHelper h, String name, BlockPos o, int w, int w2, double boost, boolean sludge, boolean bittern, boolean noFeed) {
			this.h = h;
			this.name = name;
			this.noFeed = noFeed;
			lump = name.contains("+lump");
			until = name.contains("+until=") ? Integer.parseInt(name.replaceAll(".*\\+until=(\\d+).*", "$1")) : Integer.MAX_VALUE;
			planned = name.contains("+planned");
			feedPer10 = name.contains("+feed=") ? Integer.parseInt(name.replaceAll(".*\\+feed=(\\d+).*", "$1")) * 10 : 500;
			sludgeDrain = sludge;
			bitternDrain = bittern;
			int mid = 1 + (w - 1) / 2;
			conc = GameTestFixtures.buildBasin(h, o, w, 1);
			conc.openSkyForTest(boost);
			gauge(h, o.offset(mid + 2, 2, 0), 24);
			BlockPos intake = o.offset(-1, 2, mid);
			if (noFeed) {
				conc.getTank().fill(SeawaterIntakeBlockEntity.seawater(1_000_000), FluidAction.EXECUTE);
			} else if (!lump) {
				for (Direction d : Direction.Plane.HORIZONTAL) h.setBlock(intake.below().relative(d), Blocks.STONE.defaultBlockState());
				h.setBlock(intake.below(), Blocks.WATER.defaultBlockState());
				BlockPos at = h.absolutePos(intake);
				var server = h.getLevel().getServer();
				server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withLevel(h.getLevel()).withSuppressedOutput(),
					"fillbiome " + (at.getX() - 6) + " " + (at.getY() - 6) + " " + (at.getZ() - 6) + " "
						+ (at.getX() + 6) + " " + (at.getY() + 6) + " " + (at.getZ() + 6) + " minecraft:ocean");
				h.setBlock(intake, AllBlocks.SEAWATER_INTAKE.get().defaultBlockState());
				pump(h, intake.east());
			}
			concSide = conc.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH).orElseThrow(IllegalStateException::new);
			concBottom = conc.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.DOWN).orElseThrow(IllegalStateException::new);
			if (w2 > 0) {
				BlockPos c = o.offset(w + 1, 0, mid - (1 + (w2 - 1) / 2));
				crys = GameTestFixtures.buildBasin(h, c, w2, 1);
				crys.openSkyForTest(boost);
				gauge(h, c.offset(1 + (w2 - 1) / 2 + 2, 2, 0), 34);
				if (!lump) pump(h, c.offset(0, 2, 2));
				rake = new Rake(h, c.offset(2, 2, 2), w2 - 2, name.contains("+rpm32") ? 32 : 16);
				crysSide = crys.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH).orElseThrow(IllegalStateException::new);
			} else {
				crys = null;
				rake = null;
				crysSide = null;
			}
			lastConc = conc.getContentsMb();
			fed = lastConc;
			area = new AABB(h.absolutePos(o)).inflate(30, 6, 30);
		}

		private static int evaporated(SettlingBasinBlockEntity pond) {
			return (int) peek(pond, "tickCounter") % SettlingBasinBlockEntity.SOLAR_INTERVAL == 0 && pond.getSun() == SettlingBasinBlockEntity.Sun.SUNNY
				? (int) peek(pond, "solarMbPerStep") : 0;
		}

		@Override
		public void tick() {
			if (now >= until) {
				if (now == until) { // stop costing time: an empty pond neither evaporates nor solves
					report();
					for (var pond : new SettlingBasinBlockEntity[] {conc, crys}) {
						if (pond == null) continue;
						pond.getTank().clear();
						h.getLevel().removeBlock(pond.getBlockPos(), false);
					}
				}
				return;
			}
			int out = 0;
			if (planned && now % 10 == 0) {
				releaseAsPlanned(conc, 24);
				if (crys != null) releaseAsPlanned(crys, 34);
			}
			if (lump && now % 10 == 0) {
				if (!noFeed) concSide.fill(SeawaterIntakeBlockEntity.seawater(feedPer10), FluidAction.EXECUTE);
				if (crys != null) {
					FluidStack offer = concSide.drain(1280, FluidAction.SIMULATE);
					int room = offer.isEmpty() ? 0 : crysSide.fill(offer, FluidAction.SIMULATE);
					if (room > 0) crysSide.fill(concSide.drain(room, FluidAction.EXECUTE), FluidAction.EXECUTE);
				}
			}
			if (crys != null) {
				rake.tick();
				int e = evaporated(crys), c = crys.getContentsMb();
				evapB += e;
				out = c - lastCrys + e;
				moved += out;
				lastCrys = c;
				int layer = crys.getClearLayer().getAmount();
				if (layer > 0 && layerB == 0) {
					batchesB++;
					Map<String, Double> inv = new TreeMap<>();
					inventory(crys.getClearLayer(), inv);
					if (batchesB <= 40) log("%s,RELEASE_B,#%d mb=%d Be=%d %s", name, batchesB, layer, trueBaume(crys.getClearLayer()), show(inv));
				}
				if (bitternDrain && layer > 0) {
					FluidStack got = crysSide.drain(128, FluidAction.EXECUTE);
					bittern += got.getAmount();
					inventory(got, bitternInv);
					lastCrys = crys.getContentsMb();
					layer = crys.getClearLayer().getAmount();
					if (layer == 0 && batchesB <= 40) log("%s,BITTERN_GONE,total_mb=%d", name, bittern);
				}
				layerB = layer;
				if (now % 20 == 0) raked += take(h, area, AllGameplayItems.RAW_SALT.get());
			}
			int e = evaporated(conc), a = conc.getContentsMb();
			evapA += e;
			fed += a - lastConc + e + out;
			lastConc = a;
			int layer = conc.getClearLayer().getAmount();
			if (layer > layerA) release(layer);
			if (crys == null && layer > 0) {
				FluidStack got = concSide.drain(128, FluidAction.EXECUTE);
				sunk += got.getAmount();
				inventory(got, sunkInv);
				layer = conc.getClearLayer().getAmount();
			}
			if (layer == 0 && layerA > 0 && batchesA <= 40) log("%s,LAYER_EMPTY,tank=%d", name, conc.getTank().getTotalAmount());
			layerA = layer;
			if (sludgeDrain) {
				FluidStack got = concBottom.drain(128, FluidAction.EXECUTE);
				sludgeMb += got.getAmount();
				inventory(got, sludgeInv);
			}
			lastConc = conc.getContentsMb();
		}

		/**
		 * What-if, test only: the pond's own release never fires when it is full (every solar step marks the whole pond
		 * unsettled again) or holds over ~215 mol of one ion (the Baumé reading saturates). Split the batch off here once
		 * the unsaturated reading reaches the setpoint and the crystals fit the bed.
		 */
		private static void releaseAsPlanned(SettlingBasinBlockEntity pond, int setpoint) {
			ReactorTank tank = pond.getTank();
			if (!pond.worksInBatches() || !pond.getClearLayer().isEmpty() || trueBaume(tank) < setpoint
				|| pond.sedimentMb() + pond.suspendedMb() > pond.sludgeCapacityMb()) return;
			tank.settleSuspended(Long.MAX_VALUE, FluidAction.EXECUTE);
			FluidStack batch = tank.decantClear(tank.clearLiquidAvailable(), FluidAction.EXECUTE);
			if (batch.isEmpty()) return;
			try {
				var set = SettlingBasinBlockEntity.class.getDeclaredMethod("setClearLayer", FluidStack.class);
				set.setAccessible(true);
				set.invoke(pond, batch);
				for (String f : new String[] {"observedTankMb", "unclarifiedMb"}) {
					Field field = SettlingBasinBlockEntity.class.getDeclaredField(f);
					field.setAccessible(true);
					field.setInt(pond, f.startsWith("o") ? tank.getTotalAmount() : 0);
				}
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		}

		/** The pond's own Baumé formula on a one-bucket sample, where its int units cannot saturate. */
		static int trueBaume(ReactorTank tank) {
			for (FluidStack f : tank.getFluids()) if (Mixture.isMixture(f)) return trueBaume(f);
			return 0;
		}

		static int trueBaume(FluidStack stack) {
			if (stack.isEmpty()) return 0;
			FluidStack sample = stack.copy();
			sample.setAmount(Math.min(1000, stack.getAmount()));
			return Mixture.baume(sample);
		}

		private void release(int layer) {
			batchesA++;
			if (batchesA > 40) return;
			Map<String, Double> inv = new TreeMap<>();
			inventory(conc.getClearLayer(), inv);
			log("%s,RELEASE_A,#%d gap=%d mb=%d Be=%d %s | tank left %d mb: %s", name, batchesA, now - lastReleaseA, layer,
				trueBaume(conc.getClearLayer()), show(inv), conc.getTank().getTotalAmount(), show(tankOnly(conc.getTank())));
			lastReleaseA = now;
			if (batchesA > 2) return;
			// what the bottom outlet could take right now, on a detached copy: dry, then after a refill with seawater
			ReactorTank copy = new ReactorTank(1_000_000, () -> {});
			copy.deserializeNBT(conc.getTank().serializeNBT());
			log("%s,DESLUDGE_DRY,%s", name, desludge(copy));
			ReactorTank refilled = new ReactorTank(1_000_000, () -> {});
			refilled.deserializeNBT(conc.getTank().serializeNBT());
			refilled.fill(SeawaterIntakeBlockEntity.seawater(2000), FluidAction.EXECUTE);
			log("%s,DESLUDGE_PLUS_2000MB_SEAWATER,%s", name, desludge(refilled));
		}

		private static String desludge(ReactorTank tank) {
			int before = tank.getTotalAmount(), taken = 0, rounds = 0;
			for (; rounds < 50; rounds++) {
				FluidStack got = tank.drainThickenedUnderflow(4000, .5, FluidAction.EXECUTE);
				if (got.isEmpty()) break;
				taken += got.getAmount();
			}
			return String.format(Locale.ROOT, "start=%d mb taken=%d mb in %d batches, left %d mb: %s", before, taken, rounds,
				tank.getTotalAmount(), show(tankOnly(tank)));
		}

		private static Map<String, Double> tankOnly(ReactorTank tank) {
			Map<String, Double> map = new TreeMap<>();
			tank.getFluids().forEach(f -> inventory(f, map));
			return map;
		}

		@Override
		public void report() {
			if (now > until) return;
			var a = inventory(conc);
			double naIn = fed / 1000d * (0.469 + 0.002);
			log("%s,A,Be=%d true=%d sun=%s tank=%d layer=%d sludge=%d susp=%d bed=%d unclar=%s | fed=%d evap=%d | %s", name, conc.getBaume(), trueBaume(conc.getTank()), conc.getSun(),
				conc.getTank().getTotalAmount(), conc.getClearLayer().getAmount(), ((FluidStack) peek(conc, "sludge")).getAmount(),
				conc.suspendedMb(), conc.sedimentMb(), peek(conc, "unclarifiedMb"), fed, evapA, show(a));
			double naOut = sodium(a) + sodium(sunkInv) + sodium(sludgeInv);
			if (crys != null) {
				var b = inventory(crys);
				var bed = crys.getTank().dominantSediment(SettlingBasinBlockEntity.HARVEST_PURITY);
				log("%s,B,Be=%d true=%d sun=%s tank=%d layer=%d bed=%d dominant=%s | in=%d evap=%d bittern=%d | raked=%d (+%d) | %s", name, crys.getBaume(), trueBaume(crys.getTank()),
					crys.getSun(), crys.getTank().getTotalAmount(), crys.getClearLayer().getAmount(), crys.sedimentMb(),
					bed == null ? "MIXED" : bed.getKey(), moved, evapB, bittern, raked, raked - lastRaked, show(b));
				lastRaked = raked;
				naOut += sodium(b) + sodium(bitternInv) + raked / 8d;
			}
			log("%s,BALANCE,Na in %.3f mol, accounted %.3f mol (%.3f%%)", name, naIn, naOut, 100 * naOut / naIn);
			if (now % 24000 == 0) log("%s,OUT,sunk=%d %s | sludge=%d %s | bittern=%d %s", name, sunk, show(sunkInv), sludgeMb, show(sludgeInv), bittern, show(bitternInv));
		}
	}

	// ----------------------------------------------------------------- tail

	/** Real rake throwing onto a belt → fan washing → crushing wheels. "tail:150/300/...": raw salt per minute, 6000 ticks each. */
	private static class Tail implements Scenario {
		static final int STAGE = 6000;
		final GameTestHelper h;
		final String name;
		final int[] rates;
		final SettlingBasinBlockEntity pond;
		final Rake rake;
		final BlockPos o;
		final int x;
		final AABB area, end;
		double thrownMol;
		long injected, grains;
		int traced;
		boolean done;

		Tail(GameTestHelper h, String name, BlockPos o, String rates) {
			this.h = h;
			this.name = name;
			this.o = o;
			this.rates = java.util.Arrays.stream(rates.split("/")).mapToInt(Integer::parseInt).toArray();
			pond = GameTestFixtures.buildBasin(h, o, 9, 1);
			rake = new Rake(h, o.offset(2, 2, 2), 7, name.contains("+rpm32") ? 32 : 16);
			x = 10;
			belt(0, 12, 2, 0);
			belt(13, 19, 2, 1);
			belt(20, 46, 8, 0);
			belt(45, 52, 4, 0);
			motor(h, o.offset(x + 1, 2, 0), Direction.WEST, -64);
			motor(h, o.offset(x + 1, 8, 19), Direction.WEST, -64);
			motor(h, o.offset(x + 1, 8, 20), Direction.WEST, name.contains("+slowwash") ? -32 : -64);
			motor(h, o.offset(x + 1, 4, 45), Direction.WEST, -128);
			fan(20, 19, 18, Direction.SOUTH);
			fan(48, 49, 50, Direction.NORTH);
			for (BlockPos g : List.of(new BlockPos(x, 8, 48), new BlockPos(x, 7, 48), new BlockPos(x - 1, 8, 47), new BlockPos(x + 1, 8, 47)))
				h.setBlock(o.offset(g), Blocks.GLASS.defaultBlockState());
			var wheel = com.simibubi.create.AllBlocks.CRUSHING_WHEEL.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z);
			h.setBlock(o.offset(x - 1, 7, 47), wheel);
			h.setBlock(o.offset(x + 1, 7, 47), wheel);
			motor(h, o.offset(x - 1, 7, 48), Direction.NORTH, 256);
			motor(h, o.offset(x + 1, 7, 48), Direction.NORTH, -256);
			for (int fx = x - 3; fx <= x + 3; fx++) for (int fz = 53; fz <= 59; fz++) h.setBlock(o.offset(fx, 1, fz), Blocks.STONE.defaultBlockState());
			area = new AABB(h.absolutePos(o)).expandTowards(16, 14, 62).inflate(4, 2, 4);
			end = new AABB(h.absolutePos(o.offset(x - 4, 1, 53))).expandTowards(9, 5, 9);
		}

		private void belt(int z0, int z1, int y, int rise) {
			for (int z = z0; z <= z1; z++) {
				h.setBlock(o.offset(x, y + rise * (z - z0), z), com.simibubi.create.AllBlocks.BELT.getDefaultState()
					.setValue(BeltBlock.HORIZONTAL_FACING, Direction.SOUTH)
					.setValue(BeltBlock.PART, z == z0 ? BeltPart.START : z == z1 ? BeltPart.END : BeltPart.MIDDLE)
					.setValue(BeltBlock.SLOPE, rise == 0 ? BeltSlope.HORIZONTAL : BeltSlope.UPWARD));
			}
		}

		private void fan(int leaves, int fan, int motor, Direction blow) {
			h.setBlock(o.offset(x, 9, leaves), Blocks.AZALEA_LEAVES.defaultBlockState()
				.setValue(BlockStateProperties.PERSISTENT, true).setValue(BlockStateProperties.WATERLOGGED, true));
			h.setBlock(o.offset(x, 9, fan), com.simibubi.create.AllBlocks.ENCASED_FAN.getDefaultState().setValue(BlockStateProperties.FACING, blow));
			motor(h, o.offset(x, 9, motor), blow, blow == Direction.SOUTH ? 256 : -256);
		}

		@Override
		public void tick() {
			if (done) return;
			if (now > (rates.length + 1) * STAGE) { // one more stage to clear the backlog, then stop costing time
				report();
				done = true;
				for (int cx = -1; cx <= 1; cx++) for (int cz = -1; cz <= 4; cz++) {
					BlockPos at = h.absolutePos(o).offset(cx * 16, 0, cz * 16);
					h.getLevel().setChunkForced(at.getX() >> 4, at.getZ() >> 4, false);
				}
				return;
			}
			trace();
			if (now <= 3000 && now % 200 == 199) crust();
			int stage = Math.min(rates.length - 1, (now - 1) / STAGE);
			if (rake.tick() && now / STAGE < rates.length) {
				double mol = rates[stage] / 1200d * 2 * rake.stroke / 8;
				// saturated brine carrying the crystals; its liquor is drawn off again so the pond never fills up
				pond.getTank().decantClear(Integer.MAX_VALUE, FluidAction.EXECUTE);
				pond.getTank().fill(GameTestFixtures.declaredSolid(1, Map.of("NaCl", 6.0), 1000, "chemicaladdon:rock_salt", mol,
					KernelSolutionState.SolidLocation.SEDIMENT), FluidAction.EXECUTE);
				injected += Math.round(mol * 8);
			}
			if (now % 10 == 0) grains += take(h, end, com.yu1745.chemicaladdon.registry.AllItems.ROCK_SALT_GRAIN.get());
		}

		/** Salt (mol) on each column of the floor, from the parked rake towards the far wall. */
		private void crust() {
			float[] c = pond.getCrust();
			StringBuilder b = new StringBuilder();
			for (int cx = 0; cx < 7 && c.length == 49; cx++) {
				double sum = 0;
				for (int cz = 0; cz < 7; cz++) sum += c[cx + cz * 7];
				b.append(String.format(Locale.ROOT, "%.3f ", sum));
			}
			log("%s,CRUST,bed=%.3f mol columns %s", name, pond.sedimentMb() / 1000d, b);
		}

		/** Flight of the first few lumps thrown, tick by tick. */
		private void trace() {
			if (traced > 400) return;
			for (ItemEntity e : h.getLevel().getEntitiesOfClass(ItemEntity.class, area)) {
				if (!e.getItem().is(AllGameplayItems.RAW_SALT.get()) || e.getAge() > 30) continue;
				var at = e.position().subtract(net.minecraft.world.phys.Vec3.atLowerCornerOf(h.absolutePos(o)));
				log("%s,TRACE,id=%d age=%d n=%d x=%.2f y=%.2f z=%.2f vx=%.3f", name, e.getId(), e.getAge(), e.getItem().getCount(), at.x, at.y, at.z, e.getDeltaMovement().x);
				traced++;
			}
		}

		private static String zone(double x, double y, double z) {
			if (z >= 1 && z < 10 && x >= 1 && x < 10) return y >= 2.9 ? "rim/above_pond" : "in_pond";
			if (x >= 10 && x < 11 && y >= 2) return z < 13 ? "over_belt1" : z < 20 ? "over_slope" : z < 47 ? "over_wash" : "at_crusher";
			return "ground";
		}

		private String beltLoad(int z0, int y) {
			int raw = 0, washed = 0, grain = 0, stacks = 0;
			if (h.getBlockEntity(o.offset(x, y, z0)) instanceof BeltBlockEntity b && b.isController() && b.getInventory() != null) {
				for (var t : b.getInventory().getTransportedItems()) {
					stacks++;
					if (t.stack.is(AllGameplayItems.RAW_SALT.get())) raw += t.stack.getCount();
					else if (t.stack.is(AllGameplayItems.WASHED_SALT.get())) washed += t.stack.getCount();
					else grain += t.stack.getCount();
				}
			} else return "NO_BELT";
			return stacks + "st raw" + raw + "/washed" + washed + "/grain" + grain;
		}

		@Override
		public void report() {
			if (done) return;
			int loose = 0, maxStack = 0;
			Map<String, Integer> where = new TreeMap<>();
			BlockPos base = h.absolutePos(o);
			for (ItemEntity e : h.getLevel().getEntitiesOfClass(ItemEntity.class, area)) {
				loose += e.getItem().getCount();
				maxStack = Math.max(maxStack, e.getItem().getCount());
				if (!e.getItem().is(AllGameplayItems.RAW_SALT.get()) && !e.getItem().is(AllGameplayItems.WASHED_SALT.get())) continue;
				where.merge(e.getItem().getItem() + "@" + zone(e.getX() - base.getX(), e.getY() - base.getY(), e.getZ() - base.getZ()),
					e.getItem().getCount(), Integer::sum);
			}
			log("%s,TAIL,rate=%d/min injected=%d grains=%d(=%d salt) bed=%d | belt1 %s | slope %s | wash %s | out %s | crusher %s | loose %d max %d %s", name,
				now > rates.length * STAGE ? 0 : rates[Math.min(rates.length - 1, (now - 1) / STAGE)], injected, grains, grains / 2, pond.sedimentMb(),
				beltLoad(0, 2), beltLoad(13, 2), beltLoad(20, 8), beltLoad(45, 4), h.getBlockState(o.offset(x, 7, 47)), loose, maxStack, where);
		}
	}
}
