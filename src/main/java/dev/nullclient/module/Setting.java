package dev.nullclient.module;

/** One configurable value of a module: on/off, a number, or one of a fixed list of choices. */
public final class Setting {
    public enum Kind { BOOL, INT, DOUBLE, MODE }

    public final String id;
    public final String name;
    public final Kind kind;
    private double value;
    private final double min;
    private final double max;
    private final double step;
    private final String[] modes;

    private Setting(String id, String name, Kind kind, double value, double min, double max, double step, String[] modes) {
        this.id = id;
        this.name = name;
        this.kind = kind;
        this.value = value;
        this.min = min;
        this.max = max;
        this.step = step;
        this.modes = modes;
    }

    public static Setting bool(String id, String name, boolean def) {
        return new Setting(id, name, Kind.BOOL, def ? 1 : 0, 0, 1, 1, null);
    }

    public static Setting integer(String id, String name, int def, int min, int max) {
        return new Setting(id, name, Kind.INT, def, min, max, 1, null);
    }

    public static Setting number(String id, String name, double def, double min, double max, double step) {
        return new Setting(id, name, Kind.DOUBLE, def, min, max, step, null);
    }

    public static Setting mode(String id, String name, int def, String... modes) {
        return new Setting(id, name, Kind.MODE, def, 0, modes.length - 1, 1, modes);
    }

    public boolean on() {
        return value >= 0.5;
    }

    public int asInt() {
        return (int) Math.round(value);
    }

    public double asDouble() {
        return value;
    }

    public String choice() {
        return modes[Math.max(0, Math.min(modes.length - 1, asInt()))];
    }

    /** Raw value used for saving. */
    public double raw() {
        return value;
    }

    public void setRaw(double v) {
        value = Math.max(min, Math.min(max, v));
    }

    /** Moves the value one step: toggles a bool, cycles a mode, nudges a number. */
    public void bump(int direction) {
        switch (kind) {
            case BOOL -> value = on() ? 0 : 1;
            case MODE -> {
                int n = modes.length;
                value = Math.floorMod(asInt() + (direction >= 0 ? 1 : -1), n);
            }
            default -> {
                double v = value + step * (direction >= 0 ? 1 : -1);
                value = Math.max(min, Math.min(max, Math.round(v / step) * step));
            }
        }
    }

    /** Text for the menu. */
    public String display() {
        return switch (kind) {
            case BOOL -> on() ? "ON" : "OFF";
            case INT -> Integer.toString(asInt());
            case DOUBLE -> String.format(java.util.Locale.ROOT, "%.2f", value);
            case MODE -> choice();
        };
    }
}
