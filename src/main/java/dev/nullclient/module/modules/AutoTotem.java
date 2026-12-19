package dev.nullclient.module.modules;

import dev.nullclient.module.Module;
import dev.nullclient.module.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Keeps a totem of undying in your off hand. */
public final class AutoTotem extends Module {
    private final Setting delay = add(Setting.integer("delay", "Delay (ticks)", 2, 0, 20));
    private final Setting health = add(Setting.integer("health", "Only below this health (0 = always)", 0, 0, 20));
    private final Setting hotbarFirst = add(Setting.bool("hotbar-first", "Prefer hotbar totems", false));
    private int wait;

    public AutoTotem() {
        super("auto-totem", "AutoTotem", Category.COMBAT, "Keeps a totem in your off hand.");
    }

    @Override
    public void tick(Minecraft mc, LocalPlayer p) {
        if (wait > 0) {
            wait--;
            return;
        }
        if (p.containerMenu != p.inventoryMenu || mc.gameMode == null || !p.containerMenu.getCarried().isEmpty()) {
            return;
        }
        if (p.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) {
            return;
        }
        if (health.asInt() > 0 && p.getHealth() + p.getAbsorptionAmount() > health.asInt()) {
            return;
        }
        Inventory inv = p.getInventory();
        int from = -1;
        int[] order = hotbarFirst.on() ? new int[]{0, 9} : new int[]{9, 0};
        for (int pass = 0; pass < 2 && from < 0; pass++) {
            int start = order[pass];
            int end = start == 0 ? 9 : 36;
            for (int i = start; i < end; i++) {
                ItemStack s = inv.getItem(i);
                if (s.is(Items.TOTEM_OF_UNDYING)) {
                    from = i;
                    break;
                }
            }
        }
        if (from < 0) {
            return;
        }
        // menu slot numbering: main inventory 9..35 keep their index, hotbar 0..8 are 36..44; button 40 swaps with the off hand
        int menuSlot = from < 9 ? 36 + from : from;
        mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, menuSlot, 40, ContainerInput.SWAP, p);
        wait = delay.asInt();
    }
}
