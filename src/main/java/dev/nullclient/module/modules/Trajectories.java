package dev.nullclient.module.modules;

import dev.nullclient.gui.WorldOverlay;
import dev.nullclient.module.Module;
import dev.nullclient.module.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.ExperienceBottleItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.world.item.ThrowablePotionItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws where the thing in your hand will fly: bow (at your current draw), crossbow, trident, snowballs, eggs, ender
 * pearls, potions, experience bottles. The line turns red when it will hit an entity. Physics constants match the
 * vanilla projectiles (and Autism Client's TrajectorySim, which this follows).
 */
public final class Trajectories extends Module {
    private record Info(double gravity, double radius, double speed, double drag, double waterDrag, float roll, boolean inherits) {
    }

    private static final Info GENERIC = new Info(0.03, 0.25, 1.5, 0.99, 0.8, 0.0F, true);
    private static final Info ARROW = new Info(0.05, 0.5, 3.0, 0.99, 0.6, 0.0F, true);
    private static final Info CROSSBOW = new Info(0.05, 0.5, 3.15, 0.99, 0.6, 0.0F, false);
    private static final Info TRIDENT = new Info(0.05, 0.5, 2.5, 0.99, 0.99, 0.0F, true);
    private static final Info POTION = new Info(0.05, 0.25, 0.5, 0.99, 0.8, -20.0F, true);
    private static final Info EXP = new Info(0.07, 0.25, 0.7, 0.99, 0.8, -20.0F, true);

    private final Setting steps = add(Setting.integer("ticks", "Max flight ticks", 120, 20, 300));
    private final Setting offhand = add(Setting.bool("offhand", "Also check off hand", true));
    private final Setting bowAlways = add(Setting.bool("bow-full", "Show full draw before pulling", true));

    public Trajectories() {
        super("trajectories", "Trajectories", Category.RENDER, "Shows where bows, pearls and throwables will land.");
    }

    @Override
    public void render(Minecraft mc, LocalPlayer p) {
        ItemStack stack = p.getMainHandItem();
        Info info = infoFor(p, stack);
        if (info == null && offhand.on()) {
            stack = p.getOffhandItem();
            info = infoFor(p, stack);
        }
        if (info == null) {
            return;
        }
        List<Vec3> pts = new ArrayList<>();
        HitResult hit = simulate(mc, p, info, pts);
        Vec3 prev = p.getEyePosition().add(0.0, -0.1, 0.0);
        int colour = hit != null && hit.getType() == HitResult.Type.ENTITY ? 0xFFFF4040 : 0xFF40FFE0;
        for (Vec3 v : pts) {
            WorldOverlay.line(prev, v, colour, 2.5f);
            prev = v;
        }
        if (hit != null && hit.getType() != HitResult.Type.MISS) {
            Vec3 l = hit.getLocation();
            WorldOverlay.box(new AABB(l.x - 0.15, l.y - 0.15, l.z - 0.15, l.x + 0.15, l.y + 0.15, l.z + 0.15), colour);
        }
    }

    private Info infoFor(LocalPlayer p, ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        if (stack.getItem() instanceof BowItem) {
            int use = bowAlways.on() && p.getTicksUsingItem() < 1 ? 40 : p.getTicksUsingItem();
            float power = BowItem.getPowerForTime(use);
            return power < 0.1F ? null : new Info(ARROW.gravity, ARROW.radius, ARROW.speed * power, ARROW.drag, ARROW.waterDrag, 0.0F, true);
        }
        if (stack.getItem() instanceof CrossbowItem) {
            ChargedProjectiles c = stack.get(DataComponents.CHARGED_PROJECTILES);
            return c == null || c.items().isEmpty() ? null : CROSSBOW;
        }
        if (stack.getItem() instanceof TridentItem) {
            return TRIDENT;
        }
        if (stack.getItem() instanceof ThrowablePotionItem) {
            return POTION;
        }
        if (stack.getItem() instanceof ExperienceBottleItem) {
            return EXP;
        }
        if (stack.getItem() instanceof SnowballItem || stack.getItem() instanceof EggItem || stack.getItem() instanceof EnderpearlItem) {
            return GENERIC;
        }
        return null;
    }

    private HitResult simulate(Minecraft mc, LocalPlayer p, Info info, List<Vec3> out) {
        float yaw = (float) Math.toRadians(p.getYRot());
        float pitch = (float) Math.toRadians(p.getXRot());
        float rolled = (float) Math.toRadians(p.getXRot() + info.roll());
        Vec3 dir = new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(rolled), Math.cos(yaw) * Math.cos(pitch));
        Vec3 v = dir.normalize().scale(info.speed());
        if (info.inherits()) {
            Vec3 pv = p.getDeltaMovement();
            v = v.add(pv.x, p.onGround() ? 0.0 : pv.y, pv.z);
        }
        Vec3 pos = new Vec3(p.getX(), p.getEyeY() - 0.1, p.getZ());
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int t = 0; t < steps.asInt(); t++) {
            if (pos.y < mc.level.getMinY()) {
                break;
            }
            Vec3 next = pos.add(v);
            BlockHitResult block = mc.level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
            if (block.getType() != HitResult.Type.MISS) {
                out.add(block.getLocation());
                return block;
            }
            AABB sweep = new AABB(pos.x - info.radius(), pos.y - info.radius(), pos.z - info.radius(),
                    pos.x + info.radius(), pos.y + info.radius(), pos.z + info.radius()).expandTowards(next.subtract(pos)).inflate(1.0);
            EntityHitResult ent = ProjectileUtil.getEntityHitResult(mc.level, p, pos, next, sweep,
                    e -> !e.isSpectator() && e.isAlive() && e.isPickable() && !p.isPassengerOfSameVehicle(e), 0.0F);
            if (ent != null && ent.getType() != HitResult.Type.MISS) {
                out.add(ent.getLocation());
                return ent;
            }
            pos = next;
            out.add(pos);
            cursor.set(pos.x, pos.y, pos.z);
            double drag = mc.level.getBlockState(cursor).getFluidState().isEmpty() ? info.drag() : info.waterDrag();
            v = new Vec3(v.x * drag, v.y * drag - info.gravity(), v.z * drag);
        }
        return null;
    }
}
