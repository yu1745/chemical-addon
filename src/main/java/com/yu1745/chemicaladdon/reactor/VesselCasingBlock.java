package com.yu1745.chemicaladdon.reactor;

import com.yu1745.chemicaladdon.vessel.ShellMaterial;
import com.yu1745.chemicaladdon.vessel.ShellMaterialSource;

/**
 * Opaque casing block of the vessel shell, one registration per
 * {@link ShellMaterial}. Behaves exactly like the other shell blocks; the vessel
 * rates itself by the weakest casing it is built from. Glass, gauges and ports
 * are shell blocks too but carry no casing material.
 */
public class VesselCasingBlock extends ChemicalBrickBlock implements ShellMaterialSource {

	private final ShellMaterial material;

	public VesselCasingBlock(Properties properties, ShellMaterial material) {
		super(properties);
		this.material = material;
	}

	@Override
	public ShellMaterial shellMaterial() {
		return material;
	}
}
