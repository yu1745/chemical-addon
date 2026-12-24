package com.yu1745.chemicaladdon.control;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

import javax.annotation.Nullable;

import com.simibubi.create.content.fluids.FluidPropagator;
import com.simibubi.create.content.fluids.FluidTransportBehaviour;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock;
import com.yu1745.chemicaladdon.control.graph.Card;
import com.yu1745.chemicaladdon.control.graph.CardType;
import com.yu1745.chemicaladdon.control.graph.Signal;
import com.yu1745.chemicaladdon.reactor.AbstractBaumeGaugeBlockEntity;
import com.yu1745.chemicaladdon.reactor.AbstractLiquidLevelGaugeBlockEntity;
import com.yu1745.chemicaladdon.reactor.AbstractPhGaugeBlockEntity;
import com.yu1745.chemicaladdon.reactor.AbstractPressureGaugeBlockEntity;
import com.yu1745.chemicaladdon.reactor.AbstractThermometerBlockEntity;
import com.yu1745.chemicaladdon.reactor.AbstractTurbidityGaugeBlockEntity;
import com.yu1745.chemicaladdon.reactor.AbstractVesselGaugeBlockEntity;
import com.yu1745.chemicaladdon.reactor.CatalystTrayBlockEntity;
import com.yu1745.chemicaladdon.reactor.ChemicalBrickBlockEntity;
import com.yu1745.chemicaladdon.reactor.DecantHoseBlockEntity;
import com.yu1745.chemicaladdon.reactor.DecantPortBlockEntity;
import com.yu1745.chemicaladdon.reactor.GasDistributorBlockEntity;
import com.yu1745.chemicaladdon.reactor.MeteringInletBlockEntity;
import com.yu1745.chemicaladdon.reactor.StirringHeadBlockEntity;
import com.yu1745.chemicaladdon.vessel.IMasterBound;
import com.yu1745.chemicaladdon.vessel.IShellPartEntity;
import com.yu1745.chemicaladdon.vessel.VesselBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** What is mounted on a vessel, and what it reads right now (values the parts already hold; no chemistry is run). */
final class VesselParts {

	/** A part a card can stand for; {@code cell} is null for the burners, which share one card. */
	record Part(CardType type, @Nullable Card.Cell cell) {}

	private static final int HOSE_REACH = 32;

	private VesselParts() {}

	static Set<Part> scan(VesselBlockEntity vessel) {
		Set<Part> found = new LinkedHashSet<>();
		Level level = vessel.getLevel();
		if (level == null || !vessel.isAssembled()) return found;
		Set<BlockPos> shell = new HashSet<>();
		vessel.forEachShellPosition(p -> shell.add(p.immutable()));
		shell.add(vessel.getBlockPos());
		for (BlockPos p : shell.stream().sorted().toList()) {
			CardType part = partType(level.getBlockEntity(p));
			if (part != null) found.add(new Part(part, cellOf(vessel, p)));
			if (hasPipe(vessel, p)) found.add(new Part(CardType.PORT, cellOf(vessel, p)));
			for (Direction d : Direction.values()) {
				BlockPos n = p.relative(d);
				if (!shell.contains(n) && level.getBlockEntity(n) instanceof AbstractVesselGaugeBlockEntity gauge
					&& gauge.reads(vessel)) {
					CardType type = gaugeType(gauge);
					if (type != null) found.add(new Part(type, cellOf(vessel, n)));
				}
			}
		}
		if (vessel.isOpen()) {
			vessel.forEachInteriorTop(top -> {
				for (int i = 0; i < HOSE_REACH; i++) {
					if (level.getBlockEntity(top.above(i)) instanceof DecantHoseBlockEntity) {
						found.add(new Part(CardType.HOSE, cellOf(vessel, top.above(i))));
						return;
					}
				}
			});
		}
		if (hasBurner(vessel)) found.add(new Part(CardType.BURNER, null));
		return found;
	}

	static BlockPos posOf(VesselBlockEntity vessel, Card.Cell cell) {
		return vessel.getBlockPos().offset(cell.x(), cell.y(), cell.z());
	}

	static Card.Cell cellOf(VesselBlockEntity vessel, BlockPos p) {
		BlockPos o = vessel.getBlockPos();
		return new Card.Cell(p.getX() - o.getX(), p.getY() - o.getY(), p.getZ() - o.getZ());
	}

	/** Whether the part this card stands for is in place. */
	static boolean isPresent(VesselBlockEntity vessel, Card card) {
		Level level = vessel.getLevel();
		if (level == null || !vessel.isAssembled()) return false;
		if (card.type() == CardType.BURNER) return hasBurner(vessel);
		BlockPos pos = posOf(vessel, card.cell());
		if (!level.isLoaded(pos)) return false;
		return switch (card.type()) {
			case PORT -> hasPipe(vessel, pos);
			case HOSE -> level.getBlockEntity(pos) instanceof DecantHoseBlockEntity
				&& DecantHoseBlockEntity.findReactorBelow(level, pos) == vessel;
			default -> {
				BlockEntity be = level.getBlockEntity(pos);
				if (be instanceof AbstractVesselGaugeBlockEntity gauge) {
					yield gaugeType(gauge) == card.type() && gauge.reads(vessel);
				}
				yield partType(be) == card.type() && be instanceof IMasterBound bound
					&& vessel.getBlockPos().equals(bound.getMasterPos());
			}
		};
	}

	/** Output {@code pin} of a part that is present. */
	static double read(VesselBlockEntity vessel, Card card, int pin) {
		if (card.cell() == null) return Signal.NONE;
		BlockEntity be = vessel.getLevel().getBlockEntity(posOf(vessel, card.cell()));
		if (be instanceof AbstractVesselGaugeBlockEntity gauge) {
			if (!gauge.isAttached()) return Signal.NONE;
			return pin == 0 ? gauge.getValue() : Signal.of(gauge.getValue() == 0);
		}
		if (be instanceof CatalystTrayBlockEntity tray) return Signal.of(tray.isPartEffective());
		if (be instanceof MeteringInletBlockEntity inlet) return Signal.of(inlet.doneSignal() > 0);
		return Signal.NONE;
	}

	@Nullable
	private static CardType partType(@Nullable BlockEntity be) {
		if (be instanceof DecantPortBlockEntity) return CardType.DECANT_PORT;
		if (be instanceof MeteringInletBlockEntity) return CardType.INLET;
		if (be instanceof GasDistributorBlockEntity) return CardType.GAS;
		if (be instanceof StirringHeadBlockEntity head) return head.isOnRoofPlane() ? CardType.STIRRER : null;
		if (be instanceof CatalystTrayBlockEntity) return CardType.CATALYST;
		return null;
	}

	@Nullable
	private static CardType gaugeType(AbstractVesselGaugeBlockEntity gauge) {
		if (gauge instanceof AbstractThermometerBlockEntity) return CardType.THERMOMETER;
		if (gauge instanceof AbstractPressureGaugeBlockEntity) return CardType.PRESSURE;
		if (gauge instanceof AbstractPhGaugeBlockEntity) return CardType.PH;
		if (gauge instanceof AbstractBaumeGaugeBlockEntity) return CardType.BAUME;
		if (gauge instanceof AbstractLiquidLevelGaugeBlockEntity) return CardType.LEVEL;
		if (gauge instanceof AbstractTurbidityGaugeBlockEntity) return CardType.TURBIDITY;
		return null;
	}

	/** A shell cell that hands the tank to a Create pipe connected to one of its outer faces. */
	private static boolean hasPipe(VesselBlockEntity vessel, BlockPos cell) {
		Level level = vessel.getLevel();
		BlockEntity be = level.getBlockEntity(cell);
		boolean proxies = be == vessel || (be instanceof ChemicalBrickBlockEntity && !(be instanceof DecantPortBlockEntity)
			|| be instanceof StirringHeadBlockEntity) && vessel.getBlockPos().equals(((IMasterBound) be).getMasterPos());
		if (!proxies) return false;
		for (Direction d : Direction.values()) {
			if (d == Direction.UP) continue; // the top face never accepts a pipe
			BlockPos n = cell.relative(d);
			FluidTransportBehaviour pipe = FluidPropagator.getPipe(level, n);
			if (pipe != null && pipe.canHaveFlowToward(level.getBlockState(n), d.getOpposite())) return true;
		}
		return false;
	}

	private static boolean hasBurner(VesselBlockEntity vessel) {
		boolean[] any = new boolean[1];
		vessel.forEachUnderFloor(p -> any[0] |= vessel.getLevel().getBlockState(p).getBlock() instanceof BlazeBurnerBlock);
		return any[0];
	}

	/**
	 * Redstone arriving at the controller: from its front (unless the graph uses
	 * the front as an output), and through the casings next to it. The vessel's
	 * own instruments are left out: they have cards.
	 */
	static int redstone(VesselBlockEntity vessel, boolean frontIsOutput) {
		Level level = vessel.getLevel();
		Direction inward = vessel.getInward();
		if (level == null || inward == null) return 0;
		BlockPos at = vessel.getBlockPos();
		int best = 0;
		for (Direction d : Direction.values()) {
			if (d == inward) continue;
			BlockPos n = at.relative(d);
			BlockState state = level.getBlockState(n);
			if (d == inward.getOpposite()) {
				if (!frontIsOutput && !isInstrument(level, n)) best = Math.max(best, level.getSignal(n, d));
				continue;
			}
			if (!state.isRedstoneConductor(level, n)) continue;
			for (Direction f : Direction.values()) {
				BlockPos q = n.relative(f);
				if (f == d.getOpposite() || isInstrument(level, q) || frontIsOutput && q.equals(at.relative(inward.getOpposite()))) continue;
				best = Math.max(best, level.getDirectSignal(q, f));
			}
		}
		return best;
	}

	private static boolean isInstrument(Level level, BlockPos pos) {
		BlockEntity be = level.getBlockEntity(pos);
		return be instanceof AbstractVesselGaugeBlockEntity || be instanceof IShellPartEntity;
	}
}
