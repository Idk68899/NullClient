package dev.nullclient.module.modules;

import dev.nullclient.module.Module;
import dev.nullclient.module.Place;
import dev.nullclient.module.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Right-click on empty air to place the held block where you are looking, nothing needed to attach to. */
public final class AirPlace extends Module {
    private final Setting range = add(Setting.number("range", "Range", 4.5, 2.0, 6.0, 0.25));
    private final Setting hold = add(Setting.bool("hold", "Keep placing while held", false));
    private final Setting delay = add(Setting.integer("delay", "Delay (ticks)", 4, 0, 20));
    private boolean wasDown;
    private int wait;

    public AirPlace() {
        super("air-place", "AirPlace", Category.WORLD, "Place blocks in mid-air where you look.");
    }

    @Override
    public void tick(Minecraft mc, LocalPlayer p) {
        boolean down = mc.options.keyUse.isDown();
        boolean fresh = down && !wasDown;
        wasDown = down;
        if (wait > 0) {
            wait--;
        }
        if (mc.gui.screen() != null || wait > 0 || !(fresh || hold.on() && down)) {
            return;
        }
        if (mc.hitResult != null && mc.hitResult.getType() != HitResult.Type.MISS) {
            return; // something is in reach: vanilla placing handles it
        }
        Inventory inv = p.getInventory();
        if (!(inv.getItem(inv.getSelectedSlot()).getItem() instanceof BlockItem)) {
            return;
        }
        Vec3 target = p.getEyePosition().add(p.getLookAngle().scale(range.asDouble()));
        BlockPos pos = BlockPos.containing(target);
        if (Place.place(mc, p, pos, inv.getSelectedSlot(), true)) {
            wait = delay.asInt();
        }
    }
}
