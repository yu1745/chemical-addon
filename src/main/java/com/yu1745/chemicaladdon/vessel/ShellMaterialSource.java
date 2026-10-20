package com.yu1745.chemicaladdon.vessel;

/** A shell block that contributes a casing material to the vessel's {@link ShellMaterial.Profile}. */
public interface ShellMaterialSource {
	ShellMaterial shellMaterial();
}
