package dev.nullclient.module.modules;

import dev.nullclient.module.Module;
import dev.nullclient.module.Place;
import dev.nullclient.module.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Items;

/** Keeps obsidian (or another chosen block) around your feet: the four sides, and the floor if it is missing. */
public final class Surround extends Module {
    private final Setting perTick = add(Setting.integer("per-tick", "Blocks per tick", 2, 1, 4));
    private final Setting anyBlock = add(Setting.bool("any", "Use any block if no obsidian", true));
    private final Setting floor = add(Setting.bool("floor", "Also fix the floor", true));
    private final Setting centre = add(Setting.bool("centre", "Re-centre on the block first", true));

    public Surround() {
        super("surround", "Surround", Category.COMBAT, "Boxes your feet in with obsidian.");
    }

    @Override
    public void tick(Minecraft mc, LocalPlayer p) {
        if (mc.gui.screen() != null || !p.onGround()) {
            return;
        }
        int slot = Place.hotbarSlot(p, s -> s.is(Items.OBSIDIAN) || s.is(Items.CRYING_OBSIDIAN));
        if (slot < 0 && anyBlock.on()) {
            slot = Place.hotbarSlot(p, s -> Place.buildable(s, false));
        }
        if (slot < 0) {
            return;
        }
        BlockPos feet = p.blockPosition();
        if (centre.on()) {
            double cx = feet.getX() + 0.5 - p.getX();
            double cz = feet.getZ() + 0.5 - p.getZ();
            if (Math.abs(cx) > 0.2 || Math.abs(cz) > 0.2) {
                p.setDeltaMovement(Math.max(-0.1, Math.min(0.1, cx * 0.5)), p.getDeltaMovement().y, Math.max(-0.1, Math.min(0.1, cz * 0.5)));
            }
        }
        int placed = 0;
        if (floor.on() && Place.open(mc.level, feet.below()) && Place.place(mc, p, feet.below(), slot, false)) {
            placed++;
        }
        for (Direction d : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
            if (placed >= perTick.asInt()) {
                return;
            }
            BlockPos side = feet.relative(d);
            if (Place.open(mc.level, side) && Place.place(mc, p, side, slot, false)) {
                placed++;
            }
        }
    }
}
