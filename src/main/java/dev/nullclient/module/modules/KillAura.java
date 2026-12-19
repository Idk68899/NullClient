package dev.nullclient.module.modules;

import dev.nullclient.module.Module;
import dev.nullclient.module.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Attacks nearby targets. Waits for the attack cooldown so every hit is a full-strength one, can require line of
 * sight, ignores friends (".ai friend add <name>"), and turns toward the target smoothly instead of snapping.
 * The attack itself is the vanilla sequence: attack packet, local attack, swing.
 */
public final class KillAura extends Module {
    public static final Set<String> FRIENDS = ConcurrentHashMap.newKeySet();

    private final Setting range = add(Setting.number("range", "Range", 3.0, 2.0, 6.0, 0.1));
    private final Setting players = add(Setting.bool("players", "Players", true));
    private final Setting hostiles = add(Setting.bool("hostiles", "Hostile mobs", true));
    private final Setting neutrals = add(Setting.bool("neutrals", "Neutral mobs", false));
    private final Setting priority = add(Setting.mode("priority", "Priority", 0, "Closest", "Lowest health"));
    private final Setting fov = add(Setting.integer("fov", "Field of view", 360, 30, 360));
    private final Setting walls = add(Setting.bool("walls", "Through walls", false));
    private final Setting cooldown = add(Setting.bool("cooldown", "Wait for full cooldown", true));
    private final Setting rotate = add(Setting.bool("rotate", "Face the target", true));
    private final Setting turn = add(Setting.integer("turn", "Turn speed (deg/tick)", 60, 10, 180));
    private final Setting whileUsing = add(Setting.bool("using", "Attack while using an item", false));

    public KillAura() {
        super("kill-aura", "KillAura", Category.COMBAT, "Attacks nearby targets with full-strength hits.");
    }

    @Override
    public void tick(Minecraft mc, LocalPlayer p) {
        if (mc.gui.screen() != null || mc.gameMode == null || mc.getConnection() == null || p.isSpectator()) {
            return;
        }
        if (p.isUsingItem() && !whileUsing.on()) {
            return;
        }
        LivingEntity target = pick(mc, p);
        if (target == null) {
            return;
        }
        Vec3 aim = target.getBoundingBox().getCenter();
        if (rotate.on()) {
            face(p, aim);
        }
        if (cooldown.on() && p.getAttackStrengthScale(0.5F) < 0.95F) {
            return;
        }
        double reach = range.asDouble();
        if (p.getEyePosition().distanceTo(nearestPoint(target, p.getEyePosition())) > reach) {
            return;
        }
        mc.getConnection().send(new ServerboundAttackPacket(target.getId()));
        p.attack(target);
        p.resetAttackStrengthTicker();
        p.swing(InteractionHand.MAIN_HAND);
    }

    private static Vec3 nearestPoint(Entity e, Vec3 from) {
        var box = e.getBoundingBox();
        return new Vec3(Math.max(box.minX, Math.min(from.x, box.maxX)), Math.max(box.minY, Math.min(from.y, box.maxY)),
                Math.max(box.minZ, Math.min(from.z, box.maxZ)));
    }

    private LivingEntity pick(Minecraft mc, LocalPlayer p) {
        double reach = range.asDouble() + 1.0;
        LivingEntity best = null;
        double bestKey = Double.MAX_VALUE;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof LivingEntity le) || e == p || !le.isAlive() || le.isInvulnerable() || e.isSpectator()) {
                continue;
            }
            if (!allowed(le) || p.distanceTo(e) > reach) {
                continue;
            }
            if (!walls.on() && !p.hasLineOfSight(e)) {
                continue;
            }
            if (fov.asInt() < 360 && angleTo(p, le.getBoundingBox().getCenter()) > fov.asInt() / 2.0) {
                continue;
            }
            double key = priority.asInt() == 1 ? le.getHealth() : p.distanceToSqr(e);
            if (key < bestKey) {
                bestKey = key;
                best = le;
            }
        }
        return best;
    }

    private boolean allowed(LivingEntity e) {
        if (e instanceof Player pl) {
            return players.on() && !FRIENDS.contains(pl.getGameProfile().name().toLowerCase(Locale.ROOT));
        }
        if (e instanceof NeutralMob) {
            return neutrals.on();
        }
        return e instanceof Enemy && hostiles.on();
    }

    private static double angleTo(LocalPlayer p, Vec3 point) {
        Vec3 d = point.subtract(p.getEyePosition());
        double yaw = Math.toDegrees(Math.atan2(-d.x, d.z));
        return Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - p.getYRot()));
    }

    private void face(LocalPlayer p, Vec3 point) {
        Vec3 d = point.subtract(p.getEyePosition());
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
        float max = turn.asInt();
        float dy = net.minecraft.util.Mth.wrapDegrees(yaw - p.getYRot());
        float dp = pitch - p.getXRot();
        p.setYRot(p.getYRot() + Math.max(-max, Math.min(max, dy)));
        p.setXRot(Math.max(-90.0f, Math.min(90.0f, p.getXRot() + Math.max(-max, Math.min(max, dp)))));
    }
}
