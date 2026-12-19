package dev.nullclient.module.modules;

import dev.nullclient.module.Module;
import dev.nullclient.module.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Sneaks automatically at ledges so you never walk off one. Probe geometry follows Autism Client's SafeWalk. */
public final class SafeWalk extends Module {
    private static final double DROP_DEPTH = 0.55;
    private static final double INSET = 0.05;
    private static final int RELEASE_TICKS = 3;

    private final Setting edge = add(Setting.number("edge", "Edge distance", 0.30, 0.15, 1.5, 0.05));
    private final Setting lookDown = add(Setting.integer("look-down", "Only when looking down (deg)", 0, 0, 90));
    private final Setting holdTicks = add(Setting.integer("hold", "Hold sneak (ticks)", 3, 0, 10));
    private int hold;
    private int clear;

    public SafeWalk() {
        super("safe-walk", "SafeWalk", Category.MOVEMENT, "Sneaks at ledges so you do not fall off.");
    }

    @Override
    protected void onDisable() {
        hold = 0;
        clear = 0;
    }

    @Override
    public Input modifyInput(Input in, LocalPlayer p) {
        if (in.shift()) {
            return in;
        }
        boolean at = atEdge(p);
        clear = at ? 0 : clear + 1;
        if (at) {
            hold = holdTicks.asInt();
        }
        boolean sneak = at || hold > 0 || clear < RELEASE_TICKS && hold > 0;
        if (hold > 0 && !at) {
            hold--;
        }
        if (!sneak) {
            return in;
        }
        return new Input(in.forward(), in.backward(), in.left(), in.right(), in.jump(), true, in.sprint());
    }

    private boolean atEdge(LocalPlayer p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !p.onGround() || p.isPassenger() || p.getAbilities().flying) {
            return false;
        }
        if (p.getXRot() < lookDown.asInt()) {
            return false;
        }
        Vec3 v = p.getDeltaMovement();
        Vec3 dir = v.horizontalDistanceSqr() > 1.0E-6
                ? new Vec3(v.x, 0, v.z).normalize()
                : Vec3.directionFromRotation(0.0F, p.getYRot());
        Vec3 probe = p.position().add(dir.scale(edge.asDouble()));
        double half = Math.max(0.05, p.getBbWidth() / 2.0 - INSET);
        AABB below = new AABB(probe.x - half, probe.y - DROP_DEPTH, probe.z - half, probe.x + half, probe.y, probe.z + half);
        return mc.level.noCollision(p, below);
    }
}
