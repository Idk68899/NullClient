package dev.nullclient.module.modules;

import dev.nullclient.module.Module;
import dev.nullclient.module.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.player.LocalPlayer;

/** Respawns for you after a short delay. */
public final class AutoRespawn extends Module {
    private final Setting delay = add(Setting.integer("delay", "Delay (ticks)", 10, 0, 100));
    private int waited;

    public AutoRespawn() {
        super("auto-respawn", "AutoRespawn", Category.PLAYER, "Respawns automatically when you die.");
    }

    @Override
    public void tick(Minecraft mc, LocalPlayer p) {
        if (mc.gui.screen() instanceof DeathScreen) {
            if (++waited >= delay.asInt()) {
                p.respawn();
                waited = 0;
            }
        } else {
            waited = 0;
        }
    }
}
