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
    private static volatile boolean instantSteering = true;
    private static volatile boolean parkour = true;
    private static volatile boolean fastMovement = true;
    private static volatile boolean routeHints = true;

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

    public static boolean instantSteering() { return instantSteering; }
    public static boolean parkour() { return parkour; }
    public static void setParkour(boolean value) { parkour = value; }
    public static void setInstantSteering(boolean value) { instantSteering = value; }
    public static boolean fastMovement() { return fastMovement; }
    public static void setFastMovement(boolean value) { fastMovement = value; }
    public static boolean routeHints() { return routeHints; }
    public static void setRouteHints(boolean value) { routeHints = value; }

    public static String[] planningModeLabels() {
        return new String[]{PlanningMode.FASTEST.label(), PlanningMode.SEQUENTIAL.label()};
    }
}
