package dev.nullclient.module.modules;

import dev.nullclient.module.Module;
import dev.nullclient.module.Place;
import dev.nullclient.module.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * Places blocks under your feet as you move. It looks ahead along your motion (expand), picks any plain full block
 * from the hotbar, and towers when you hold jump standing still.
 */
public final class Scaffold extends Module {
    private final Setting expand = add(Setting.integer("expand", "Expand (blocks ahead)", 1, 0, 4));
    private final Setting delay = add(Setting.integer("delay", "Delay (ticks)", 0, 0, 10));
    private final Setting falling = add(Setting.bool("falling", "Allow sand and gravel", false));
    private final Setting airPlace = add(Setting.bool("air", "Place with nothing to attach to", false));
    private final Setting onlyMoving = add(Setting.bool("moving", "Only while moving or towering", false));
    private int wait;

    public Scaffold() {
        super("scaffold", "Scaffold", Category.MOVEMENT, "Places blocks under you as you walk or jump.");
    }

    @Override
    public void tick(Minecraft mc, LocalPlayer p) {
        if (mc.gui.screen() != null || p.isPassenger() || p.getAbilities().flying || p.isInWater()) {
            return;
        }
        if (wait > 0) {
            wait--;
            return;
        }
        Vec3 v = p.getDeltaMovement();
        boolean moving = v.horizontalDistanceSqr() > 0.0004;
        boolean tower = mc.options.keyJump.isDown();
        if (onlyMoving.on() && !moving && !tower) {
            return;
        }
        int slot = Place.hotbarSlot(p, s -> Place.buildable(s, falling.on()));
        if (slot < 0) {
            return;
        }
        double len = Math.sqrt(v.horizontalDistanceSqr());
        double dx = moving ? v.x / len : 0.0;
        double dz = moving ? v.z / len : 0.0;
        for (int i = 0; i <= (moving ? expand.asInt() : 0); i++) {
            BlockPos cell = BlockPos.containing(p.getX() + dx * i, p.getY() - 1.0, p.getZ() + dz * i);
            if (Place.open(mc.level, cell) && Place.place(mc, p, cell, slot, airPlace.on())) {
                wait = delay.asInt();
                return;
            }
        }
    }
}
