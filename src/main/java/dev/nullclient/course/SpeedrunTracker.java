package dev.nullclient.course;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.nullclient.core.event.Events;
import dev.nullclient.core.event.Subscribe;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Times "speedrun <item>" tasks and remembers personal bests and recent runs. */
public final class SpeedrunTracker {
    public static final SpeedrunTracker INSTANCE = new SpeedrunTracker();

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final class Data {
        Map<String, Long> best = new LinkedHashMap<>();
        List<String> recent = new ArrayList<>();
    }

    private Data data;
    private long startNanos;
    private String running;
    private String lastResult = "";

    private SpeedrunTracker() {
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("nullclient").resolve("speedruns.json");
    }

    private Data d() {
        if (data == null) {
            try {
                if (Files.exists(file())) {
                    data = GSON.fromJson(Files.readString(file()), Data.class);
                }
            } catch (IOException | RuntimeException ignored) {
                data = null;
            }
            if (data == null) {
                data = new Data();
            }
            if (data.best == null) {
                data.best = new LinkedHashMap<>();
            }
            if (data.recent == null) {
                data.recent = new ArrayList<>();
            }
        }
        return data;
    }

    private void save() {
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(d()));
        } catch (IOException ignored) {
            // timings are a convenience; never break the game over them
        }
    }

    private static boolean isSpeedrun(String label) {
        return label != null && label.startsWith("speedrun ");
    }

    @Subscribe
    public void onTask(Events.AITaskState e) {
        String label = e.agent().label();
        if (!isSpeedrun(label)) {
            return;
        }
        switch (e.kind()) {
            case STARTED -> {
                running = label;
                startNanos = System.nanoTime();
                lastResult = "";
            }
            case SUCCEEDED -> {
                if (running == null) {
                    return;
                }
                long ms = elapsedMs();
                Long old = d().best.get(label);
                boolean pb = old == null || ms < old;
                if (pb) {
                    d().best.put(label, ms);
                }
                d().recent.add(0, label + "  " + CourseManager.fmt(ms) + (pb ? "  PB" : ""));
                while (d().recent.size() > 8) {
                    d().recent.remove(d().recent.size() - 1);
                }
                lastResult = CourseManager.fmt(ms) + (pb ? "  new personal best" : "");
                running = null;
                save();
            }
            case FAILED, CANCELLED -> {
                if (running != null) {
                    lastResult = e.kind() == Events.AITaskState.Kind.FAILED ? "failed: " + e.message() : "cancelled";
                }
                running = null;
            }
            default -> {
            }
        }
    }

    public boolean active() {
        return running != null;
    }

    public String activeLabel() {
        return running;
    }

    public long elapsedMs() {
        return running == null ? 0 : (System.nanoTime() - startNanos) / 1_000_000L;
    }

    public String lastResult() {
        return lastResult;
    }

    /** Best time for the label "speedrun item xN", or -1. */
    public long best(String label) {
        Long v = d().best.get(label);
        return v == null ? -1 : v;
    }

    public List<String> recent() {
        return List.copyOf(d().recent);
    }
}
