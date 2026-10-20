package com.yu1745.chemicaladdon.vessel;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import com.yu1745.chemicaladdon.vessel.ShellMaterial.Hazard;

/**
 * Which corrosive media a vessel's contents present, and how far its shell has
 * been attacked (plans/near-term.md, 壳体材质). Detection reads only derived display
 * concentrations and the published pH — it never feeds back into chemistry.
 * Thresholds are game-tuned, not literature values.
 */
public final class ShellCorrosion {

	/** Corrosion points per hit on one casing (one point per attacking medium per 0.5 s step). */
	public static final int HIT_EVERY = 60;
	/** Worst visible corrosion stage of a casing; one more hit perforates it. */
	public static final int MAX_STAGE = 3;
	/** Shell material dissolved into the contents per hit (mol, game-tuned). */
	public static final double DISSOLVED_PER_HIT_MOL = 0.005;

	/** Per-mille of target units over water units (same scale as the test-paper detector). */
	static final double AMMONIA_PERMILLE = 5;
	static final double CHLORINE_PERMILLE = 1;
	static final double HYPOCHLORITE_PERMILLE = 5;
	static final double PERMANGANATE_PERMILLE = 1;
	static final double NITRATE_PERMILLE = 50;

	private ShellCorrosion() {}

	/**
	 * @param ph         published pH of this vessel, or NaN when no valid reading
	 * @param temperatureC current temperature
	 * @param permille   ion / molecule key → units per 1000 water units
	 */
	public static Set<Hazard> detect(double ph, int temperatureC, Map<String, Double> permille) {
		Set<Hazard> found = EnumSet.noneOf(Hazard.class);
		boolean phKnown = Double.isFinite(ph);
		if (phKnown && ph < 4) {
			found.add(Hazard.ACID);
		}
		if (phKnown && ph > 12 && temperatureC >= 60) {
			found.add(Hazard.ALKALI); // hot strong alkali
		}
		double ammonia = permille.getOrDefault("NH4+1", 0d) + permille.getOrDefault("NH3", 0d);
		if (phKnown && ph > 9 && ammonia > AMMONIA_PERMILLE) {
			found.add(Hazard.AMMONIA); // free ammonia only once the solution is alkaline
		}
		if (permille.getOrDefault("Cl2", 0d) > CHLORINE_PERMILLE
			|| permille.getOrDefault("ClO-1", 0d) > HYPOCHLORITE_PERMILLE) {
			found.add(Hazard.CHLORINE);
		}
		if (permille.getOrDefault("MnO4-1", 0d) > PERMANGANATE_PERMILLE
			|| (phKnown && ph < 2 && permille.getOrDefault("NO3-1", 0d) > NITRATE_PERMILLE)) {
			found.add(Hazard.OXIDIZER); // permanganate, or nitric acid
		}
		return found;
	}

	/** Media present that the given shell is actually vulnerable to. */
	public static Set<Hazard> attacking(ShellMaterial.Profile shell, Set<Hazard> present) {
		Set<Hazard> out = EnumSet.noneOf(Hazard.class);
		for (Hazard h : present) {
			if (shell.vulnerableTo(h)) {
				out.add(h);
			}
		}
		return out;
	}

	/** Accumulator after one step, and how many casing hits it released. */
	public record Advance(int accumulator, int hits) {}

	public static Advance advance(int accumulator, Set<Hazard> attacking) {
		int next = accumulator + attacking.size();
		return new Advance(next % HIT_EVERY, next / HIT_EVERY);
	}

	/** Neutral formula a corroded casing of this material sheds into the contents. */
	public static String dissolvedFormula(ShellMaterial material) {
		return switch (material) {
			case COPPER -> "CuO";
			case STEEL -> "FeO";
			case ACID_BRICK -> "SiO2";
		};
	}
}
