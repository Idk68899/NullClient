package dev.nullclient.course;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.nullclient.NullClient;
import dev.nullclient.ai.AIRuntime;
import dev.nullclient.ai.Say;
import dev.nullclient.core.event.Events;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Parkour checkpoints and run timing. A run is either driven by the AI (it paths to each checkpoint in turn and
 * keeps going through the first one it reaches, so it never stops on a checkpoint) or timed while you run the
 * course yourself. Splits are compared against the best run live; a new best is saved with the course.
 */
public final class CourseManager {
    public enum Mode { IDLE, AI, MANUAL }

    public static final CourseManager INSTANCE = new CourseManager();

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int REISSUE_COOLDOWN = 25;

    private Course course = new Course();
    private Mode mode = Mode.IDLE;
    private int next;
    private long startNanos;
    private long[] splits = new long[0];
    private long lastTotalMs = -1;
    private String note = "";
    private int attempts;
    private long tick;
    private long lastIssue = -1000;
    private int issuedFor = -1;
    private boolean finishedNewBest;

    private CourseManager() {
    }

    // ------------------------------------------------------------------ state

    public Course course() {
        return course;
    }

    public Mode mode() {
        return mode;
    }

    public boolean running() {
        return mode != Mode.IDLE;
    }

    /** Index of the checkpoint being chased (or the number reached when idle after a run). */
    public int nextIndex() {
        return next;
    }

    public int attempts() {
        return attempts;
    }

    public String note() {
        return note;
    }

    public long lastTotalMs() {
        return lastTotalMs;
    }

    public boolean newBest() {
        return finishedNewBest;
    }

    public long elapsedMs() {
        return mode == Mode.IDLE ? 0 : (System.nanoTime() - startNanos) / 1_000_000L;
    }

    public long splitMs(int i) {
        return i >= 0 && i < splits.length ? splits[i] : -1;
    }

    public static String fmt(long ms) {
        if (ms < 0) {
            return "--:--.---";
        }
        long m = ms / 60_000;
        long s = (ms / 1000) % 60;
        return String.format(Locale.ROOT, "%d:%02d.%03d", m, s, ms % 1000);
    }

    public static String fmtDelta(long ms) {
        return (ms <= 0 ? "-" : "+") + String.format(Locale.ROOT, "%.3f", Math.abs(ms) / 1000.0);
    }

    // ------------------------------------------------------------------ editing

    public String addHere(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) {
            return "Join a world first.";
        }
        BlockPos feet = new dev.nullclient.ai.nav.WorldView(mc.level).feetCell(p.position());
        return add(feet);
    }

    public String add(BlockPos pos) {
        if (running()) {
            return "Stop the run before editing the course.";
        }
        course.points.add(new Course.Checkpoint(pos.getX(), pos.getY(), pos.getZ()));
        course.bestMs = -1;
        course.bestSplits = new long[0];
        return "Checkpoint " + course.points.size() + " at " + pos.toShortString();
    }

    public String undo() {
        if (running()) {
            return "Stop the run before editing the course.";
        }
        if (course.points.isEmpty()) {
            return "No checkpoints.";
        }
        course.points.remove(course.points.size() - 1);
        course.bestMs = -1;
        course.bestSplits = new long[0];
        return "Removed the last checkpoint.";
    }

    public String clear() {
        if (running()) {
            return "Stop the run before editing the course.";
        }
        course.points.clear();
        course.bestMs = -1;
        course.bestSplits = new long[0];
        return "Course cleared.";
    }

    public void setName(String name) {
        String n = sanitize(name);
        if (!n.isEmpty()) {
            course.name = n;
        }
    }

    // ------------------------------------------------------------------ runs

    public String startAi() {
        String err = canStart();
        if (err != null) {
            return err;
        }
        begin(Mode.AI);
        Say.line("course \"" + course.name + "\": AI run started, " + course.points.size() + " checkpoints");
        issue(Minecraft.getInstance());
        return "AI run started.";
    }

    public String startManual() {
        String err = canStart();
        if (err != null) {
            return err;
        }
        begin(Mode.MANUAL);
        Say.line("course \"" + course.name + "\": timer started - go!");
        return "Timer started.";
    }

    private String canStart() {
        if (Minecraft.getInstance().player == null) {
            return "Join a world first.";
        }
        if (course.points.isEmpty()) {
            return "Add at least one checkpoint first.";
        }
        return null;
    }

    private void begin(Mode m) {
        mode = m;
        next = 0;
        splits = new long[course.points.size()];
        startNanos = System.nanoTime();
        attempts = 0;
        issuedFor = -1;
        lastIssue = -1000;
        finishedNewBest = false;
        lastTotalMs = -1;
        note = "";
    }

    public void stop(String why) {
        if (mode == Mode.AI) {
            post(".ai stop");
        }
        if (mode != Mode.IDLE) {
            note = why;
        }
        mode = Mode.IDLE;
    }

    private static void post(String chat) {
        NullClient nc = NullClient.get();
        if (nc != null) {
            nc.bus().post(new Events.ChatSend(chat));
        }
    }

    private void issue(Minecraft mc) {
        if (next >= course.points.size()) {
            return;
        }
        Course.Checkpoint c = course.points.get(next);
        if (!AIRuntime.started()) {
            post(".ai start");
        }
        post(".ai goto " + c.x + " " + c.y + " " + c.z);
        issuedFor = next;
        lastIssue = tick;
    }

    /** Called every client tick. */
    public void tick(Minecraft mc) {
        tick++;
        if (mode == Mode.IDLE) {
            return;
        }
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) {
            mode = Mode.IDLE;
            return;
        }
        if (!p.isAlive()) {
            return;
        }
        Course.Checkpoint c = course.points.get(next);
        double dx = p.getX() - (c.x + 0.5);
        double dz = p.getZ() - (c.z + 0.5);
        boolean here = Math.hypot(dx, dz) <= c.radius && Math.abs(p.getY() - c.y) <= 1.6;
        if (here) {
            reached(mc);
            return;
        }
        if (mode == Mode.AI) {
            boolean live = NullClient.get() != null && NullClient.get().ai().activeAgent() != null;
            if (!live && tick - lastIssue > REISSUE_COOLDOWN) {
                attempts++;
                issue(mc);
            }
        } else if (tick % 2 == 0) {
            p.sendOverlayMessage(Component.literal(hud()));
        }
    }

    private void reached(Minecraft mc) {
        long t = elapsedMs();
        splits[next] = t;
        int total = course.points.size();
        String delta = "";
        if (course.bestSplits.length == total && course.bestMs >= 0) {
            delta = "  (" + fmtDelta(t - course.bestSplits[next]) + ")";
        }
        Say.line("checkpoint " + (next + 1) + "/" + total + "  " + fmt(t) + delta);
        next++;
        if (next >= total) {
            finish(t);
            return;
        }
        if (mode == Mode.AI) {
            issue(mc);
        }
    }

    private void finish(long total) {
        Mode was = mode;
        mode = Mode.IDLE;
        if (was == Mode.AI) {
            post(".ai stop");
        }
        lastTotalMs = total;
        course.runs++;
        finishedNewBest = course.bestMs < 0 || total < course.bestMs;
        if (finishedNewBest) {
            course.bestMs = total;
            course.bestSplits = splits.clone();
            Say.line("course complete " + fmt(total) + "  NEW BEST");
        } else {
            Say.line("course complete " + fmt(total) + "  (best " + fmt(course.bestMs) + ")");
        }
        note = finishedNewBest ? "New best." : "Finished.";
        save();
    }

    public String hud() {
        Course.Checkpoint c = next < course.points.size() ? course.points.get(next) : null;
        return "[" + course.name + "] " + fmt(elapsedMs()) + "  CP " + Math.min(next + 1, course.points.size())
                + "/" + course.points.size() + (c == null ? "" : "  -> " + c.x + " " + c.y + " " + c.z);
    }

    // ------------------------------------------------------------------ files

    private static String sanitize(String s) {
        return s == null ? "" : s.trim().replaceAll("[^A-Za-z0-9_\\-]", "_");
    }

    private static Path dir() {
        return FabricLoader.getInstance().getConfigDir().resolve("nullclient").resolve("courses");
    }

    public String save() {
        try {
            Files.createDirectories(dir());
            Files.writeString(dir().resolve(sanitize(course.name) + ".json"), GSON.toJson(course));
            return "Saved \"" + course.name + "\".";
        } catch (IOException e) {
            return "Could not save: " + e.getMessage();
        }
    }

    public String load(String name) {
        if (running()) {
            return "Stop the run first.";
        }
        try {
            Course c = GSON.fromJson(Files.readString(dir().resolve(sanitize(name) + ".json")), Course.class);
            if (c == null || c.points == null) {
                return "That file is empty.";
            }
            if (c.bestSplits == null) {
                c.bestSplits = new long[0];
            }
            course = c;
            return "Loaded \"" + c.name + "\" (" + c.points.size() + " checkpoints).";
        } catch (IOException | RuntimeException e) {
            return "Could not load \"" + name + "\".";
        }
    }

    public List<String> saved() {
        List<String> out = new ArrayList<>();
        try (Stream<Path> s = Files.list(dir())) {
            s.map(f -> f.getFileName().toString()).filter(f -> f.endsWith(".json"))
                    .map(f -> f.substring(0, f.length() - 5)).sorted().forEach(out::add);
        } catch (IOException ignored) {
            // no courses saved yet
        }
        return out;
    }
}
