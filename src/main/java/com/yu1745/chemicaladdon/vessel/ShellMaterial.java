package com.yu1745.chemicaladdon.vessel;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Shell material of a vessel casing block (plans/near-term.md, 壳体材质). Each material
 * carries only three gameplay properties — a temperature ceiling, whether it is
 * pressure rated, and the media it is vulnerable to — plus a heat-transfer factor
 * that distinguishes copper. A mixed shell is rated by its weakest block
 * ({@link Profile#of}); glass and shell parts do not contribute.
 */
public enum ShellMaterial {
	COPPER("copper", 300, false, 2.0f, EnumSet.of(Hazard.AMMONIA, Hazard.OXIDIZER, Hazard.CHLORINE)),
	ACID_BRICK("acid_brick", 800, false, 0.5f, EnumSet.of(Hazard.ALKALI)),
	STEEL("steel", 600, true, 1.0f, EnumSet.of(Hazard.ACID, Hazard.CHLORINE));

	/** Media a shell material can be attacked by. */
	public enum Hazard {
		ACID, ALKALI, AMMONIA, CHLORINE, OXIDIZER;

		public String langKey() {
			return "shell.chemicaladdon.hazard." + name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	private final String id;
	private final int maxTemperatureC;
	private final boolean pressureRated;
	private final float heatTransfer;
	private final Set<Hazard> weaknesses;

	ShellMaterial(String id, int maxTemperatureC, boolean pressureRated, float heatTransfer, Set<Hazard> weaknesses) {
		this.id = id;
		this.maxTemperatureC = maxTemperatureC;
		this.pressureRated = pressureRated;
		this.heatTransfer = heatTransfer;
		this.weaknesses = Collections.unmodifiableSet(weaknesses);
	}

	public String id() { return id; }
	public int maxTemperatureC() { return maxTemperatureC; }
	public boolean pressureRated() { return pressureRated; }
	/** Relative heat-transfer factor (steel = 1). */
	public float heatTransfer() { return heatTransfer; }
	public Set<Hazard> weaknesses() { return weaknesses; }

	public String langKey() {
		return "shell.chemicaladdon.material." + id;
	}

	/** Effective rating of a whole shell: the weakest value of every material present. */
	public record Profile(Set<ShellMaterial> materials, int maxTemperatureC, boolean pressureRated,
		float heatTransfer, Set<Hazard> weaknesses) {

		public static final Profile NONE = new Profile(Set.of(), 0, false, 0f, Set.of());

		public static Profile of(Collection<ShellMaterial> present) {
			if (present.isEmpty()) {
				return NONE;
			}
			EnumSet<ShellMaterial> materials = EnumSet.copyOf(present);
			int maxTemp = Integer.MAX_VALUE;
			boolean pressure = true;
			float heat = Float.MAX_VALUE;
			EnumSet<Hazard> weak = EnumSet.noneOf(Hazard.class);
			for (ShellMaterial m : materials) {
				maxTemp = Math.min(maxTemp, m.maxTemperatureC);
				pressure &= m.pressureRated;
				heat = Math.min(heat, m.heatTransfer);
				weak.addAll(m.weaknesses);
			}
			return new Profile(Collections.unmodifiableSet(materials), maxTemp, pressure, heat,
				Collections.unmodifiableSet(weak));
		}

		public boolean isEmpty() {
			return materials.isEmpty();
		}

		public boolean vulnerableTo(Hazard hazard) {
			return weaknesses.contains(hazard);
		}
	}
}
