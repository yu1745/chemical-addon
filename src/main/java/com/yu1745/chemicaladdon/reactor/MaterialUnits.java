package com.yu1745.chemicaladdon.reactor;

/** Item, slurry and evaporation constants shared by the vessels and separation machines. */
public final class MaterialUnits {

	/** mB of a solid per item (filter press output, solid-item dissolution input). */
	public static final int MB_PER_ITEM = 1000;

	/** Grains per item: the small denomination for seeding and dosing (Create crushing makes 1 item into 16). */
	public static final int GRAINS_PER_ITEM = 16;

	/** Raw salt lumps per item: what a rake breaks the bed into. Washing keeps the size, crushing makes 2 grains of each. */
	public static final int RAW_SALT_PER_ITEM = 8;

	/** Pore fraction of a settled or filtered solid mass that stays full of mother liquor. */
	public static final double CAKE_LIQUOR_FRACTION = 0.3;

	/** Water's boiling point (°C), the open-vessel evaporation threshold. */
	static final int WATER_BOILING_C = 100;

	/** mB of water vented per reaction step in a boiling open vessel. */
	static final int EVAPORATION_RATE_MB = 50;

	private MaterialUnits() {}
}
