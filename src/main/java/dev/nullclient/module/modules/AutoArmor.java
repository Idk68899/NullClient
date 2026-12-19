package dev.nullclient.module.modules;

import dev.nullclient.module.Module;
import dev.nullclient.module.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.Equippable;

/**
 * Wears the best armor in your inventory. Scores each piece by armor points plus toughness (the vanilla damage
 * formula's two inputs) and a little for remaining durability, then swaps pieces that are clearly better.
 */
public final class AutoArmor extends Module {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final int[] MENU_SLOT = {5, 6, 7, 8};

    private final Setting delay = add(Setting.integer("delay", "Delay (ticks)", 3, 0, 20));
    private final Setting whileMoving = add(Setting.bool("moving", "Also while moving", true));
    private int wait;

    public AutoArmor() {
        super("auto-armor", "AutoArmor", Category.COMBAT, "Equips the best armor from your inventory.");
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
        if (!whileMoving.on() && p.getDeltaMovement().horizontalDistanceSqr() > 0.0004) {
            return;
        }
        Inventory inv = p.getInventory();
        for (int s = 0; s < 4; s++) {
            EquipmentSlot slot = SLOTS[s];
            ItemStack worn = p.getItemBySlot(slot);
            double wornScore = worn.isEmpty() ? -1 : score(worn, slot);
            int best = -1;
            double bestScore = wornScore + 0.5;
            for (int i = 0; i < 36; i++) {
                ItemStack c = inv.getItem(i);
                if (c.isEmpty() || !isArmor(c) || slotOf(c) != slot) {
                    continue;
                }
                double sc = score(c, slot);
                if (sc > bestScore) {
                    bestScore = sc;
                    best = i;
                }
            }
            if (best < 0) {
                continue;
            }
            int menuSlot = best < 9 ? 36 + best : best;
            if (worn.isEmpty()) {
                mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, menuSlot, 0, ContainerInput.QUICK_MOVE, p);
            } else if (best < 9) {
                mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, MENU_SLOT[s], best, ContainerInput.SWAP, p);
            } else {
                // take the worn piece off first; the better one goes on next tick
                mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, MENU_SLOT[s], 0, ContainerInput.QUICK_MOVE, p);
            }
            wait = delay.asInt();
            return;
        }
    }

    private static boolean isArmor(ItemStack stack) {
        Holder<net.minecraft.world.item.Item> h = stack.typeHolder();
        return h.is(ItemTags.HEAD_ARMOR) || h.is(ItemTags.CHEST_ARMOR) || h.is(ItemTags.LEG_ARMOR) || h.is(ItemTags.FOOT_ARMOR);
    }

    private static EquipmentSlot slotOf(ItemStack stack) {
        Equippable e = stack.get(DataComponents.EQUIPPABLE);
        return e == null ? null : e.slot();
    }

    private static double score(ItemStack stack, EquipmentSlot slot) {
        double dur = stack.getMaxDamage() <= 0 ? 1.0 : 1.0 - stack.getDamageValue() / (double) stack.getMaxDamage();
        return attr(stack, Attributes.ARMOR, slot) + attr(stack, Attributes.ARMOR_TOUGHNESS, slot) * 0.5 + dur * 0.4;
    }

    private static double attr(ItemStack stack, Holder<Attribute> attribute, EquipmentSlot slot) {
        Attribute value = attribute.value();
        double base = value.getDefaultValue();
        ItemAttributeModifiers mods = stack.get(DataComponents.ATTRIBUTE_MODIFIERS);
        if (mods == null) {
            return value.sanitizeValue(base);
        }
        return value.sanitizeValue(mods.compute(attribute, base, slot));
    }
}
