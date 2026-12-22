package com.yu1745.chemengine.kernel;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;

public final class KineticScenario {
    private static final Curation CURATION = Curation.load();

    private KineticScenario() {}

    public static IPhreeqc.RunResult active(String solution, Set<String> routes, String output,
                                             String phases, double... times) {
        double[] durations = times.clone();
        for (int index = 1; index < times.length; index++) {
            durations[index] -= times[index - 1];
            if (durations[index] <= 0) throw new IllegalArgumentException("Expected increasing sample times");
        }
        try (var kernel = IPhreeqc.create()) {
            var result = kernel.run(solution + "\nEND\n" + CURATION.ratesBlock()
                    + "USE solution 1\nINCREMENTAL_REACTIONS true\n"
                    + CURATION.kineticsBlock(routes, null, durations) + phases + output + "\nEND\n");
            assertEquals(times.length, result.rowCount());
            for (int index = 0; index < times.length; index++) {
                assertEquals(times[index], result.row(index).d("time"), 1e-8, "sample " + index);
            }
            return result;
        }
    }

    public static IPhreeqc.RunResult.Row baseline(String solution, String output, String phases) {
        try (var kernel = IPhreeqc.create()) {
            return lastRow(kernel.run(solution + "\nEND\nUSE solution 1\n" + phases
                    + "REACTION 1\n H2O 1\n 1e-9 moles in 1 step\n" + output + "\nEND\n"));
        }
    }

    public static IPhreeqc.RunResult.Row lastRow(IPhreeqc.RunResult result) {
        return result.row(result.rowCount() - 1);
    }

    public static double mol(IPhreeqc.RunResult.Row row, String column) {
        return row.d(column) * row.d("mass_H2O");
    }
}
