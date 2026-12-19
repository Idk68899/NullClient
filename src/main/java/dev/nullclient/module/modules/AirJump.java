package dev.nullclient.module.modules;

import dev.nullclient.module.Module;
import dev.nullclient.module.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

/** Jump again in mid-air. Each press of jump gives one extra hop, with a cooldown and an optional cap per fall. */
public final class AirJump extends Module {
    private final Setting cooldown = add(Setting.integer("cooldown", "Cooldown (ticks)", 6, 0, 20));
    private final Setting maxJumps = add(Setting.integer("max", "Max air jumps (0 = unlimited)", 0, 0, 10));
    private final Setting power = add(Setting.number("power", "Jump power", 0.42, 0.2, 0.8, 0.02));
    private boolean wasDown;
    private int wait;
    private int used;

    public AirJump() {
        super("air-jump", "AirJump", Category.MOVEMENT, "Jump again in mid-air.");
    }

    @Override
    public void tick(Minecraft mc, LocalPlayer p) {
        boolean down = mc.options.keyJump.isDown();
        if (p.onGround() || p.isInWater() || p.onClimbable()) {
            used = 0;
        }
        if (wait > 0) {
            wait--;
        }
        boolean fresh = down && !wasDown;
        wasDown = down;
        if (!fresh || p.onGround() || p.isInWater() || p.getAbilities().flying || p.isPassenger() || wait > 0) {
            return;
        }
        int cap = maxJumps.asInt();
        if (cap > 0 && used >= cap) {
            return;
        }
        Vec3 d = p.getDeltaMovement();
        p.setDeltaMovement(d.x, power.asDouble(), d.z);
        p.fallDistance = 0.0;
        used++;
        wait = cooldown.asInt();
    }
}
