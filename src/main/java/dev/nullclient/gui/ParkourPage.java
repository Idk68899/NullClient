package dev.nullclient.gui;

import dev.nullclient.course.Course;
import dev.nullclient.course.CourseManager;
import net.minecraft.client.Minecraft;

import java.util.List;

/**
 * Parkour courses: drop checkpoints where you stand or where the freecam is aimed, save them by name, then let the
 * AI run the whole course or time yourself. Splits show the difference to your best run.
 */
final class ParkourPage implements Page {
    private final Field name = new Field(24).hint("course name");
    private String note = "";
    private boolean nameSeeded;

    @Override
    public String title() {
        return "Parkour";
    }

    @Override
    public int width() {
        return 336;
    }

    @Override
    public int height() {
        return 440;
    }

    @Override
    public void draw(Ui ui, int x, int y, int w, int h) {
        CourseManager cm = CourseManager.INSTANCE;
        Course c = cm.course();
        Minecraft mc = Minecraft.getInstance();
        if (!nameSeeded) {
            name.text = c.name;
            nameSeeded = true;
        }
        int half = (w - 4) / 2;

        // timer card
        boolean running = cm.running();
        ui.fill(x, y, w, 50, 0x99101826);
        ui.fill(x, y, 3, 50, running ? Theme.GOOD : Theme.accent());
        ui.text(running ? (cm.mode() == CourseManager.Mode.AI ? "AI RUN" : "TIMING") + "  CP "
                + Math.min(cm.nextIndex() + 1, c.points.size()) + "/" + c.points.size() : "READY", x + 10, y + 6,
                running ? Theme.GOOD : Theme.MUTED);
        ui.text(CourseManager.fmt(running ? cm.elapsedMs() : cm.lastTotalMs()), x + 10, y + 20, Theme.TEXT);
        ui.text("BEST  " + CourseManager.fmt(c.bestMs), x + 150, y + 20, Theme.WARN);
        ui.label(running ? "attempts " + cm.attempts() : cm.note().isEmpty() ? "Add checkpoints, then run." : cm.note(),
                x + 10, y + 36, w - 16, cm.newBest() ? Theme.GOOD : Theme.MUTED);
        y += 58;

        ui.button("Run with AI", x, y, half, 24, () -> note = cm.startAi());
        ui.fill(x, y, 3, 24, Theme.GOOD);
        ui.button("Time myself", x + half + 4, y, half, 24, () -> note = cm.startManual());
        y += 28;
        ui.button("Stop", x, y, w, 20, () -> {
            cm.stop("Stopped.");
            note = "Stopped.";
        });
        y += 28;

        ui.text("CHECKPOINTS", x, y, Theme.accent());
        y += 14;
        ui.button("Add here", x, y, half, 21, () -> note = cm.addHere(mc));
        ui.button("Add at crosshair", x + half + 4, y, half, 21, () -> {
            if (FreeCamera.selectLookTarget(mc) && FreeCamera.destination() != null) {
                note = cm.add(FreeCamera.destination());
            } else {
                note = "No block hit. Aim at a visible block (freecam helps).";
            }
        });
        y += 25;
        ui.button("Undo last", x, y, half, 20, () -> note = cm.undo());
        ui.button("Clear all", x + half + 4, y, half, 20, () -> note = cm.clear());
        y += 24;
        ui.button((FreeCamera.active() ? "Disable" : "Enable") + " freecam", x, y, half, 20, () -> FreeCamera.toggle(mc));
        ui.button("3D course: " + (WorldOverlay.course ? "ON" : "OFF"), x + half + 4, y, half, 20,
                () -> WorldOverlay.course = !WorldOverlay.course);
        y += 28;

        if (c.points.isEmpty()) {
            ui.label("No checkpoints yet. Stand on the start and press Add here.", x, y, w, Theme.MUTED);
            y += 14;
        }
        for (int i = 0; i < c.points.size(); i++) {
            Course.Checkpoint p = c.points.get(i);
            boolean done = running && i < cm.nextIndex();
            boolean now = running && i == cm.nextIndex();
            int col = done ? Theme.GOOD : now ? Theme.WARN : Theme.TEXT;
            String split = "";
            if (done && cm.splitMs(i) >= 0) {
                split = "  " + CourseManager.fmt(cm.splitMs(i));
                if (c.bestSplits.length > i && c.bestMs >= 0) {
                    split += "  " + CourseManager.fmtDelta(cm.splitMs(i) - c.bestSplits[i]);
                }
            }
            ui.label((now ? "> " : "  ") + (i + 1) + "  " + p.x + " " + p.y + " " + p.z + split, x, y, w, col);
            y += 12;
        }
        y += 8;

        ui.text("SAVE / LOAD", x, y, Theme.accent());
        y += 14;
        ui.field(name, x, y, w - 56, 21);
        ui.button("Save", x + w - 52, y, 52, 21, () -> {
            cm.setName(name.text);
            note = cm.save();
        });
        y += 27;
        List<String> saved = cm.saved();
        if (saved.isEmpty()) {
            ui.label("No saved courses yet.", x, y, w, Theme.MUTED);
            y += 14;
        }
        for (int i = 0; i < saved.size() && i < 10; i++) {
            String s = saved.get(i);
            ui.button(s, x + (i % 2) * (half + 4), y + (i / 2) * 22, half, 19, () -> {
                note = cm.load(s);
                name.text = cm.course().name;
            });
        }
        y += ((Math.min(saved.size(), 10) + 1) / 2) * 22 + 6;
        ui.label(note, x, y, w, Theme.MUTED);
    }
}
