package com.yu1745.chemengine.kernel;

import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

public final class ElementInventory {
    private static final Set<String> ELEMENTS = ChemicalBasis.loadDefault().realElements();
    private static final Map<String, Map<String, Double>> POOLS = new TreeMap<>();
    static {
        for (var pool : Curation.load().pseudoElements()) POOLS.put(pool.element, pool.atoms);
    }
    private final Map<String, Double> totals = new TreeMap<>();

    public void add(String formula, double mol) {
        ChemicalBasis.Formula.parse(formula, ELEMENTS)
            .forEach((element, count) -> totals.merge(element, mol * count, Double::sum));
    }

    public void addSolution(String raw) {
        addSolution(raw, 1);
    }

    public void addSolution(String raw, double scale) {
        for (String line : raw.split("\n")) {
            String field = line.trim();
            if (field.startsWith("-total_h ") || field.startsWith("-total_o "))
                add(field.startsWith("-total_h ") ? "H" : "O", Double.parseDouble(field.substring(9).trim()) * scale);
        }
        ChemState.fromDump(raw).totals().forEach((key, mol) -> {
            String component = key.split("\\(", 2)[0];
            if (component.equals("H") || component.equals("O")) return;
            var atoms = POOLS.get(component);
            if (atoms == null) add(component, mol * scale);
            else atoms.forEach((element, count) -> add(element, count * mol * scale));
        });
    }

    public Map<String, Double> all() {
        return new TreeMap<>(totals);
    }

    public Map<String, Double> solutes() {
        var result = all();
        result.remove("H");
        result.remove("O");
        return result;
    }
}
