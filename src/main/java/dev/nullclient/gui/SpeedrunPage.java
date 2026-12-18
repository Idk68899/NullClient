package dev.nullclient.gui;

import dev.nullclient.ai.AIAgent;
import dev.nullclient.ai.AIRuntime;
import dev.nullclient.ai.AISettings;
import dev.nullclient.course.CourseManager;
import dev.nullclient.course.SpeedrunTracker;

/**
 * Speedrun launcher: pick a goal, press Start, and watch a live timer with your personal best. A speedrun is the
 * planner's Fastest mode aimed at one item; it times how long the AI takes to get it.
 */
final class SpeedrunPage implements Page {
    private static final String[][] GOALS = {
            {"Wood pickaxe", "wooden_pickaxe"}, {"Stone pickaxe", "stone_pickaxe"},
            {"Iron pickaxe", "iron_pickaxe"}, {"Diamond pickaxe", "diamond_pickaxe"},
            {"Iron sword", "iron_sword"}, {"Diamond sword", "diamond_sword"},
            {"Bucket", "bucket"}, {"Shield", "shield"},
            {"Furnace", "furnace"}, {"Iron armor", "iron_chestplate"},
            {"Diamond armor", "diamond_chestplate"}, {"Flint and steel", "flint_and_steel"}};

    private final Field custom = new Field(48).hint("or type any item id, e.g. blaze_rod");
    private int selected = 2;
    private int count = 1;
    private String note = "";

    SpeedrunPage() {
        custom.onEnter = this::start;
    }

    @Override
    public String title() {
        return "Speedrun";
    }

    @Override
    public int width() {
        return 336;
    }

    @Override
    public int height() {
        return 420;
    }

    private String item() {
        String typed = custom.text.trim().toLowerCase(java.util.Locale.ROOT).replace("minecraft:", "");
        return typed.isEmpty() ? GOALS[selected][1] : typed;
    }

    private String label() {
        return "speedrun " + item() + " x" + count;
    }

    private void start() {
        if (!AIRuntime.started()) {
            Ui.cmd("start");
        }
        Ui.cmd("speedrun " + item() + (count > 1 ? " " + count : ""));
        note = "Started: " + item() + (count > 1 ? " x" + count : "");
    }

    @Override
    public void draw(Ui ui, int x, int y, int w, int h) {
        SpeedrunTracker st = SpeedrunTracker.INSTANCE;
        boolean active = st.active();

        // live timer card
        ui.fill(x, y, w, 50, 0x99101826);
        ui.fill(x, y, 3, 50, active ? Theme.GOOD : Theme.accent());
        ui.text(active ? "RUNNING  " + st.activeLabel().replace("speedrun ", "") : "READY", x + 10, y + 6, active ? Theme.GOOD : Theme.MUTED);
        ui.text(CourseManager.fmt(active ? st.elapsedMs() : -1), x + 10, y + 20, Theme.TEXT);
        long best = st.best(label());
        ui.text("PB  " + CourseManager.fmt(best), x + 130, y + 20, Theme.WARN);
        AIAgent agent = Ui.nc() == null ? null : Ui.nc().ai().activeAgent();
        ui.label(active && agent != null ? agent.thought() : st.lastResult().isEmpty() ? "Pick a goal and press Start." : "Last: " + st.lastResult(),
                x + 10, y + 36, w - 16, Theme.MUTED);
        y += 58;

        ui.text("GOAL", x, y, Theme.accent());
        y += 13;
        int half = (w - 4) / 2;
        for (int i = 0; i < GOALS.length; i++) {
            int index = i;
            int bx = x + (i % 2) * (half + 4);
            int by = y + (i / 2) * 22;
            boolean on = i == selected && custom.text.isBlank();
            ui.button((on ? "> " : "") + GOALS[i][0], bx, by, half, 19, () -> {
                selected = index;
                custom.text = "";
            });
            if (on) {
                ui.fill(bx, by, 3, 19, Theme.accent());
            }
        }
        y += ((GOALS.length + 1) / 2) * 22 + 4;
        ui.field(custom, x, y, w, 21);
        y += 28;

        ui.text("Count", x, y + 5, Theme.MUTED);
        ui.button("-", x + 50, y, 22, 20, () -> count = Math.max(1, count - 1));
        ui.label(Integer.toString(count), x + 80, y + 6, 30, Theme.TEXT);
        ui.button("+", x + 108, y, 22, 20, () -> count = Math.min(64, count + 1));
        y += 28;

        ui.button(active ? "Restart run" : "Start speedrun", x, y, half, 24, this::start);
        ui.fill(x, y, 3, 24, Theme.GOOD);
        ui.button("Stop", x + half + 4, y, half, 24, () -> {
            Ui.cmd("stop");
            note = "Stopped.";
        });
        y += 32;

        ui.text("SETTINGS", x, y, Theme.accent());
        y += 14;
        ui.button("Planning: " + AISettings.planningMode().label(), x, y, half, 20, () -> AISettings.setPlanningMode(
                AISettings.planningMode() == AISettings.PlanningMode.FASTEST
                        ? AISettings.PlanningMode.SEQUENTIAL : AISettings.PlanningMode.FASTEST));
        ui.button("Fast move: " + (AISettings.fastMovement() ? "ON" : "OFF"), x + half + 4, y, half, 20,
                () -> AISettings.setFastMovement(!AISettings.fastMovement()));
        y += 24;
        ui.button("Instant turn: " + (AISettings.instantSteering() ? "ON" : "OFF"), x, y, half, 20,
                () -> AISettings.setInstantSteering(!AISettings.instantSteering()));
        ui.button("3D route: " + (WorldOverlay.route ? "ON" : "OFF"), x + half + 4, y, half, 20,
                () -> WorldOverlay.route = !WorldOverlay.route);
        y += 30;

        ui.text("RECENT", x, y, Theme.accent());
        y += 14;
        java.util.List<String> recent = st.recent();
        if (recent.isEmpty()) {
            ui.label("No finished runs yet.", x, y, w, Theme.MUTED);
            y += 12;
        }
        for (String line : recent) {
            ui.label(line, x, y, w, line.endsWith("PB") ? Theme.WARN : Theme.TEXT);
            y += 12;
        }
        y += 6;
        ui.label(note, x, y, w, Theme.MUTED);
    }
}
