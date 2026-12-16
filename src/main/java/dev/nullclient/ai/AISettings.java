package dev.nullclient.ai;

/**
 * Shared AI behavior preferences. FASTEST is greedy and re-evaluates the nearest low-cost target;
 * SEQUENTIAL completes the current planned step before selecting the next one.
 */
public final class AISettings {
    public enum PlanningMode {
        FASTEST("Fastest"),
        SEQUENTIAL("Sequential");

        private final String label;

        PlanningMode(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    private static volatile PlanningMode planningMode = PlanningMode.FASTEST;

    private AISettings() {
    }

    public static PlanningMode planningMode() {
        return planningMode;
    }

    public static void setPlanningMode(PlanningMode mode) {
        if (mode != null) {
            planningMode = mode;
        }
    }

    public static String[] planningModeLabels() {
        return new String[]{PlanningMode.FASTEST.label(), PlanningMode.SEQUENTIAL.label()};
    }
}
