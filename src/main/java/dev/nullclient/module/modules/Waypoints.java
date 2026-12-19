package dev.nullclient.module.modules;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dev.nullclient.gui.WorldOverlay;
import dev.nullclient.module.Module;
import dev.nullclient.module.Setting;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Named positions shown as beams in the world. Manage with ".ai wp add|del|list|go <name>". A death point is added automatically. */
public final class Waypoints extends Module {
    public static final class Waypoint {
        public String name;
        public int x;
        public int y;
        public int z;
        public String dimension = "";
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final List<Waypoint> LIST = new ArrayList<>();
    private static boolean loaded;

    private final Setting beams = add(Setting.bool("beams", "Draw beams", true));
    private final Setting maxDistance = add(Setting.integer("distance", "Max distance (0 = any)", 0, 0, 5000));
    private final Setting deathPoint = add(Setting.bool("death", "Remember where I died", true));
    private boolean wasAlive = true;

    public Waypoints() {
        super("waypoints", "Waypoints", Category.WORLD, "Beams over saved positions; remembers your death spot.");
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("nullclient").resolve("waypoints.json");
    }

    private static void ensure() {
        if (loaded) {
            return;
        }
        loaded = true;
        try {
            if (Files.exists(file())) {
                List<Waypoint> l = GSON.fromJson(Files.readString(file()), new TypeToken<List<Waypoint>>() { }.getType());
                if (l != null) {
                    LIST.addAll(l);
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // start empty
        }
    }

    private static void save() {
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(LIST));
        } catch (IOException ignored) {
            // convenience only
        }
    }

    public static List<Waypoint> list() {
        ensure();
        return List.copyOf(LIST);
    }

    public static void add(String name, BlockPos pos) {
        ensure();
        LIST.removeIf(w -> w.name.equalsIgnoreCase(name));
        Waypoint w = new Waypoint();
        w.name = name;
        w.x = pos.getX();
        w.y = pos.getY();
        w.z = pos.getZ();
        LIST.add(w);
        save();
    }

    public static boolean remove(String name) {
        ensure();
        boolean r = LIST.removeIf(w -> w.name.equalsIgnoreCase(name));
        if (r) {
            save();
        }
        return r;
    }

    public static Waypoint find(String name) {
        ensure();
        for (Waypoint w : LIST) {
            if (w.name.equalsIgnoreCase(name)) {
                return w;
            }
        }
        return null;
    }

    @Override
    public void tick(Minecraft mc, LocalPlayer p) {
        boolean alive = p.isAlive();
        if (wasAlive && !alive && deathPoint.on()) {
            add("death", p.blockPosition());
        }
        wasAlive = alive;
    }

    @Override
    public void render(Minecraft mc, LocalPlayer p) {
        if (!beams.on()) {
            return;
        }
        ensure();
        int max = maxDistance.asInt();
        for (Waypoint w : LIST) {
            if (max > 0 && p.distanceToSqr(w.x + 0.5, w.y, w.z + 0.5) > (double) max * max) {
                continue;
            }
            int c = w.name.equals("death") ? 0xFFFF4A4A : 0xFF55CCFF;
            WorldOverlay.line(new Vec3(w.x + 0.5, w.y, w.z + 0.5), new Vec3(w.x + 0.5, w.y + 48, w.z + 0.5), c, 2.0f);
            WorldOverlay.box(new AABB(w.x, w.y, w.z, w.x + 1, w.y + 1, w.z + 1), c);
        }
    }
}
