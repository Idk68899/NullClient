package dev.nullclient.module;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.nullclient.module.modules.AirJump;
import dev.nullclient.module.modules.AirPlace;
import dev.nullclient.module.modules.AutoArmor;
import dev.nullclient.module.modules.AutoRespawn;
import dev.nullclient.module.modules.AutoSprint;
import dev.nullclient.module.modules.AutoTotem;
import dev.nullclient.module.modules.HoleEsp;
import dev.nullclient.module.modules.KillAura;
import dev.nullclient.module.modules.SafeWalk;
import dev.nullclient.module.modules.Scaffold;
import dev.nullclient.module.modules.Surround;
import dev.nullclient.module.modules.Trajectories;
import dev.nullclient.module.modules.Waypoints;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Owns every module: registration, ticking, key binds and saving. */
public final class ModuleManager {
    public static final ModuleManager INSTANCE = new ModuleManager();

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Map<String, Module> modules = new LinkedHashMap<>();
    private final boolean[] keyDown = new boolean[GLFW.GLFW_KEY_LAST + 1];
    private boolean loaded;
    private boolean saving;
    private Module listening;
    private boolean listenArmed;

    private ModuleManager() {
        register(new SafeWalk());
        register(new AirJump());
        register(new AutoSprint());
        register(new Scaffold());
        register(new Surround());
        register(new AirPlace());
        register(new AutoTotem());
        register(new AutoArmor());
        register(new AutoRespawn());
        register(new KillAura());
        register(new Trajectories());
        register(new HoleEsp());
        register(new Waypoints());
    }

    private void register(Module m) {
        modules.put(m.id, m);
    }

    public List<Module> all() {
        return new ArrayList<>(modules.values());
    }

    public List<Module> in(Module.Category c) {
        List<Module> out = new ArrayList<>();
        for (Module m : modules.values()) {
            if (m.category == c) {
                out.add(m);
            }
        }
        return out;
    }

    public Module get(String idOrName) {
        String k = idOrName.toLowerCase(java.util.Locale.ROOT).replace(" ", "-");
        Module m = modules.get(k);
        if (m != null) {
            return m;
        }
        for (Module x : modules.values()) {
            if (x.name.equalsIgnoreCase(idOrName)) {
                return x;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ binds

    public Module listening() {
        return listening;
    }

    /** The next key pressed becomes this module's bind (Escape clears it). */
    public void listenFor(Module m) {
        listening = m;
        listenArmed = false;
    }

    private static boolean canBind(Minecraft mc) {
        return mc.player != null && (mc.gui.screen() == null);
    }

    // ------------------------------------------------------------------ per tick

    public void tick(Minecraft mc) {
        if (!loaded) {
            loaded = true;
            load();
        }
        long window = GLFW.glfwGetCurrentContext();
        if (window != 0L) {
            pollKeys(mc, window);
        }
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) {
            return;
        }
        for (Module m : modules.values()) {
            if (m.enabled()) {
                try {
                    m.tick(mc, p);
                } catch (RuntimeException e) {
                    m.setEnabled(false);
                    dev.nullclient.ai.Say.talk(m.name + " turned itself off after an error: " + e);
                }
            }
        }
    }

    private void pollKeys(Minecraft mc, long window) {
        if (listening != null) {
            // wait until everything is released once so the click that started listening is not the bind
            boolean any = false;
            int pressed = -1;
            for (int k = GLFW.GLFW_KEY_SPACE; k <= GLFW.GLFW_KEY_LAST; k++) {
                if (GLFW.glfwGetKey(window, k) == GLFW.GLFW_PRESS) {
                    any = true;
                    pressed = k;
                    break;
                }
            }
            if (!any) {
                listenArmed = true;
            } else if (listenArmed) {
                listening.setBind(pressed == GLFW.GLFW_KEY_ESCAPE ? -1 : pressed);
                listening = null;
            }
            return;
        }
        for (Module m : modules.values()) {
            int key = m.bind();
            if (key < 0 || key > GLFW.GLFW_KEY_LAST) {
                continue;
            }
            boolean down = GLFW.glfwGetKey(window, key) == GLFW.GLFW_PRESS;
            if (down && !keyDown[key] && canBind(mc) && !dev.nullclient.gui.MenuScreen.typing()) {
                m.toggle();
            }
            keyDown[key] = down;
        }
    }

    /** Lets enabled modules change what the player is pressing. */
    public Input modifyInput(Input in, LocalPlayer p) {
        Input cur = in;
        for (Module m : modules.values()) {
            if (m.enabled()) {
                cur = m.modifyInput(cur, p);
            }
        }
        return cur;
    }

    public void render(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) {
            return;
        }
        for (Module m : modules.values()) {
            if (m.enabled()) {
                m.render(mc, p);
            }
        }
    }

    public static String keyName(int key) {
        if (key < 0) {
            return "none";
        }
        String n = GLFW.glfwGetKeyName(key, 0);
        if (n != null) {
            return n.toUpperCase(java.util.Locale.ROOT);
        }
        return switch (key) {
            case GLFW.GLFW_KEY_SPACE -> "SPACE";
            case GLFW.GLFW_KEY_LEFT_SHIFT -> "L-SHIFT";
            case GLFW.GLFW_KEY_RIGHT_SHIFT -> "R-SHIFT";
            case GLFW.GLFW_KEY_RIGHT_CONTROL -> "R-CTRL";
            case GLFW.GLFW_KEY_LEFT_CONTROL -> "L-CTRL";
            case GLFW.GLFW_KEY_LEFT_ALT -> "L-ALT";
            case GLFW.GLFW_KEY_TAB -> "TAB";
            default -> key >= GLFW.GLFW_KEY_F1 && key <= GLFW.GLFW_KEY_F25 ? "F" + (key - GLFW.GLFW_KEY_F1 + 1) : "KEY " + key;
        };
    }

    // ------------------------------------------------------------------ files

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("nullclient").resolve("modules.json");
    }

    public void save() {
        if (!loaded || saving) {
            return;
        }
        saving = true;
        try {
            JsonObject root = new JsonObject();
            for (Module m : modules.values()) {
                JsonObject o = new JsonObject();
                o.addProperty("enabled", m.enabled());
                o.addProperty("bind", m.bind());
                JsonObject s = new JsonObject();
                for (Setting st : m.settings()) {
                    s.addProperty(st.id, st.raw());
                }
                o.add("settings", s);
                root.add(m.id, o);
            }
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(root));
        } catch (IOException ignored) {
            // settings are a convenience
        } finally {
            saving = false;
        }
    }

    private void load() {
        try {
            if (!Files.exists(file())) {
                return;
            }
            JsonObject root = JsonParser.parseString(Files.readString(file())).getAsJsonObject();
            for (Module m : modules.values()) {
                if (!root.has(m.id)) {
                    continue;
                }
                JsonObject o = root.getAsJsonObject(m.id);
                if (o.has("settings")) {
                    JsonObject s = o.getAsJsonObject("settings");
                    for (Setting st : m.settings()) {
                        if (s.has(st.id)) {
                            st.setRaw(s.get(st.id).getAsDouble());
                        }
                    }
                }
                m.restore(o.has("enabled") && o.get("enabled").getAsBoolean(), o.has("bind") ? o.get("bind").getAsInt() : -1);
            }
        } catch (IOException | RuntimeException ignored) {
            // a damaged file just means defaults
        }
    }
}
