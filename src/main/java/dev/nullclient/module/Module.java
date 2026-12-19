package dev.nullclient.module;

import dev.nullclient.ai.Say;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;

import java.util.ArrayList;
import java.util.List;

/** A toggleable feature with settings and an optional key bind. */
public abstract class Module {
    public enum Category {
        MOVEMENT("Movement"), COMBAT("Combat"), PLAYER("Player"), RENDER("Render"), WORLD("World");

        public final String label;

        Category(String label) {
            this.label = label;
        }
    }

    public final String id;
    public final String name;
    public final String description;
    public final Category category;
    private final List<Setting> settings = new ArrayList<>();
    private boolean enabled;
    private int bind = -1;

    protected Module(String id, String name, Category category, String description) {
        this.id = id;
        this.name = name;
        this.category = category;
        this.description = description;
    }

    protected Setting add(Setting s) {
        settings.add(s);
        return s;
    }

    public List<Setting> settings() {
        return settings;
    }

    public Setting setting(String sid) {
        for (Setting s : settings) {
            if (s.id.equals(sid)) {
                return s;
            }
        }
        throw new IllegalArgumentException(sid);
    }

    public boolean enabled() {
        return enabled;
    }

    public int bind() {
        return bind;
    }

    public void setBind(int key) {
        bind = key;
        ModuleManager.INSTANCE.save();
    }

    /** Restores state when loading config; does not announce. */
    void restore(boolean on, int key) {
        bind = key;
        if (on && !enabled) {
            enabled = true;
            onEnable();
        }
    }

    public void setEnabled(boolean on) {
        if (on == enabled) {
            return;
        }
        enabled = on;
        if (on) {
            onEnable();
        } else {
            onDisable();
        }
        Say.talk(name + (on ? " on" : " off"));
        ModuleManager.INSTANCE.save();
    }

    public void toggle() {
        setEnabled(!enabled);
    }

    protected void onEnable() {
    }

    protected void onDisable() {
    }

    /** Called every client tick while enabled and in a world. */
    public void tick(Minecraft mc, LocalPlayer p) {
    }

    /** May change the keys the player is pressing this tick. Called every tick while enabled. */
    public Input modifyInput(Input in, LocalPlayer p) {
        return in;
    }

    /** Draw lines and boxes with {@link dev.nullclient.gui.WorldOverlay}. Called every client tick while enabled. */
    public void render(Minecraft mc, LocalPlayer p) {
    }
}
