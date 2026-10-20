package com.yu1745.chemicaladdon.vessel;

/**
 * Coarse lumped heat balance of a vessel (plans/near-term.md, 热与气液粗模型).
 * One body: contents of {@code mB} with water's heat capacity (1 mB ≈ 1 g).
 * Heat in from burners, out through the shell to ambient, and above the boiling
 * point of an open vessel the surplus boils water off instead of heating.
 *
 * <p>Game-tuned numbers: one kindled burner brings a bucket from 20 to 100 °C in
 * about 90 s; a burner cannot push the contents past its own flame temperature.
 */
public final class VesselThermal {

	/** J per mB per °C (water, 1 mB ≈ 1 g). */
	public static final double HEAT_CAPACITY_PER_MB = 4.18;
	/** J per mB of water boiled off (2260 J/g). */
	public static final double LATENT_J_PER_MB = 2260.0;
	/** Shell loss per exposed block face per °C above ambient, before the material factor (W/K). */
	public static final double LOSS_W_PER_FACE_K = 0.2;
	public static final double BOILING_C = 100.0;

	/** Heat delivered by one burner at a given Create heat level (W) and its flame temperature (°C). */
	public enum Burner {
		NONE(0, 0), KINDLED(4000, 500), SEETHING(12000, 900);

		public final double watts;
		public final double flameC;

		Burner(double watts, double flameC) {
			this.watts = watts;
			this.flameC = flameC;
		}
	}

	/**
	 * @param burnerWatts   summed nominal power of every burner under the floor
	 * @param flameC        hottest flame among them (no heating at or above it)
	 * @param lossWPerK     shell loss coefficient (faces × {@link #LOSS_W_PER_FACE_K} × material factor)
	 */
	public record Input(double contentsMb, double tempC, double burnerWatts, double flameC, double lossWPerK,
		double ambientC, boolean open) {}

	/** @param boiledMb water to boil off this step (fractional; the caller accumulates it) */
	public record Result(double tempC, double boiledMb, double netWatts) {}

	private VesselThermal() {}

	public static Result step(Input in, double seconds) {
		if (in.contentsMb() <= 0) {
			return new Result(in.ambientC(), 0, 0);
		}
		double heatCapacity = in.contentsMb() * HEAT_CAPACITY_PER_MB;
		double heating = 0;
		if (in.burnerWatts() > 0 && in.flameC() > in.ambientC() && in.tempC() < in.flameC()) {
			// hot flame, cooler pot: delivery falls off as the contents approach the flame
			heating = in.burnerWatts() * (in.flameC() - in.tempC()) / (in.flameC() - in.ambientC());
		}
		double loss = in.lossWPerK() * (in.tempC() - in.ambientC());
		double net = heating - loss;
		double next = in.tempC() + net * seconds / heatCapacity;
		double boiled = 0;
		if (in.open() && next > BOILING_C) {
			// an open pot pins at the boiling point; everything above it goes into steam
			boiled = (next - BOILING_C) * heatCapacity / LATENT_J_PER_MB;
			next = BOILING_C;
		}
		return new Result(next, boiled, net);
	}

	/** Exposed shell faces of a W×W vessel with {@code rings} interior layers (floor, roof and four walls). */
	public static int shellFaces(int size, int rings) {
		return 2 * size * size + 4 * size * (rings + 2);
	}
}
