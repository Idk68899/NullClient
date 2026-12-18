package dev.nullclient.gui;

import dev.nullclient.ai.AIAgent;
import dev.nullclient.ai.nav.Path;
import dev.nullclient.ai.nav.PathNode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** Detached client camera and in-world destination/route markers. */
public final class FreeCamera {
    private static boolean active;
    private static Vec3 position;
    private static float yaw;
    private static float pitch;
    private static BlockPos destination;
    private static boolean routeOverlay = true;
    private static boolean destinationMarker = true;
    private static long lastParticleTick;

    private FreeCamera() { }

    public static boolean active() { return active; }
    public static Vec3 position() { return position; }
    public static BlockPos destination() { return destination; }
    public static float yaw() { return yaw; }
    public static float pitch() { return pitch; }
    public static boolean routeOverlay() { return routeOverlay; }
    public static boolean destinationMarker() { return destinationMarker; }
    public static void toggleRouteOverlay() { routeOverlay = !routeOverlay; }
    public static void toggleDestinationMarker() { destinationMarker = !destinationMarker; }

    public static void toggle(Minecraft mc) {
        if (active) { stop(); return; }
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        position = player.getEyePosition();
        yaw = player.getYRot();
        pitch = player.getXRot();
        active = true;
    }

    public static void stop() {
        active = false;
        position = null;
    }

    public static void tick(Minecraft mc) {
        if (!active) return;
        if (mc.player == null || mc.level == null) { stop(); return; }
        long window = GLFW.glfwGetCurrentContext();
        if (window == 0L) return;
        // Vanilla mouse-look still updates the player's angles; borrow them for natural freecam mouse-look.
        yaw = mc.player.getYRot();
        pitch = mc.player.getXRot();
        float turn = 2.8f;
        if (GLFW.glfwGetKey(window, GLFW.GLFW_KEY_LEFT) == GLFW.GLFW_PRESS) yaw -= turn;
        if (GLFW.glfwGetKey(window, GLFW.GLFW_KEY_RIGHT) == GLFW.GLFW_PRESS) yaw += turn;
        if (GLFW.glfwGetKey(window, GLFW.GLFW_KEY_UP) == GLFW.GLFW_PRESS) pitch = Math.max(-89.0f, pitch - turn);
        if (GLFW.glfwGetKey(window, GLFW.GLFW_KEY_DOWN) == GLFW.GLFW_PRESS) pitch = Math.min(89.0f, pitch + turn);

        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        double forward = key(window, GLFW.GLFW_KEY_W) - key(window, GLFW.GLFW_KEY_S);
        double side = key(window, GLFW.GLFW_KEY_D) - key(window, GLFW.GLFW_KEY_A);
        double vertical = key(window, GLFW.GLFW_KEY_SPACE) - key(window, GLFW.GLFW_KEY_LEFT_SHIFT);
        double rad = Math.toRadians(yaw);
        Vec3 f = new Vec3(-Math.sin(rad), 0.0, Math.cos(rad));
        Vec3 r = new Vec3(Math.cos(rad), 0.0, Math.sin(rad));
        Vec3 move = f.scale(forward).add(r.scale(side)).add(0.0, vertical, 0.0);
        if (move.lengthSqr() > 1.0e-6) {
            double speed = key(window, GLFW.GLFW_KEY_LEFT_CONTROL) > 0 ? 1.8 : 0.65;
            position = position.add(move.normalize().scale(speed));
        }
    }

    private static double key(long window, int key) {
        return GLFW.glfwGetKey(window, key) == GLFW.GLFW_PRESS ? 1.0 : 0.0;
    }

    /** Selects the block the detached camera is aimed at; destination is the first standable block above it. */
    public static boolean selectLookTarget(Minecraft mc) {
        if (mc.player == null || mc.level == null) return false;
        Vec3 start = active && position != null ? position : mc.player.getEyePosition();
        Vec3 look = active ? lookVector() : mc.player.getLookAngle();
        BlockHitResult hit = mc.level.clip(new ClipContext(start, start.add(look.scale(128.0)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() != HitResult.Type.BLOCK) return false;
        BlockPos base = hit.getBlockPos();
        // A destination is a feet position, not the solid block being aimed at.
        destination = base.above();
        return true;
    }

    private static Vec3 lookVector() {
        double yr = Math.toRadians(yaw);
        double pr = Math.toRadians(pitch);
        double cp = Math.cos(pr);
        return new Vec3(-Math.sin(yr) * cp, -Math.sin(pr), Math.cos(yr) * cp);
    }

    /**
     * Draws the route, destination and parkour course as real 3D lines (see {@link WorldOverlay}). If the gizmo API
     * is unavailable it falls back to particles so something is still visible in the world.
     */
    public static void tickWorld(Minecraft mc, AIAgent agent) {
        if (mc.level == null || mc.player == null) return;
        BlockPos shownDestination = destinationMarker ? destination : null;
        WorldOverlay.route = routeOverlay;
        if (!WorldOverlay.broken()) {
            WorldOverlay.emit(mc, agent, shownDestination);
            if (!WorldOverlay.broken()) return;
        }
        particleFallback(mc, agent);
    }

    private static void particleFallback(Minecraft mc, AIAgent agent) {
        long tick = mc.level.getGameTime();
        if (tick == lastParticleTick) return;
        lastParticleTick = tick;

        if (destination != null && destinationMarker) {
            Vec3 c = Vec3.atCenterOf(destination);
            for (int i = 0; i < 7; i++) {
                double yy = destination.getY() + 0.15 + i * 0.38;
                mc.level.addParticle(ParticleTypes.END_ROD, c.x, yy, c.z, 0.0, 0.0, 0.0);
            }
        }

        if (!routeOverlay || agent == null) return;
        Path path = agent.navigationPath();
        if (path == null || path.size() < 2) return;
        int from = Math.max(0, agent.navigationIndex() - 1);
        int emitted = 0;
        PathNode previous = null;
        for (int i = from; i < path.size() && emitted < 90; i++) {
            PathNode node = path.get(i);
            if (previous != null) {
                Vec3 a = new Vec3(previous.x + 0.5, previous.y + 0.18, previous.z + 0.5);
                Vec3 b = new Vec3(node.x + 0.5, node.y + 0.18, node.z + 0.5);
                int steps = Math.max(1, Math.min(5, (int) Math.ceil(a.distanceTo(b) / 0.7)));
                for (int s = 0; s <= steps && emitted < 90; s++) {
                    Vec3 p = a.lerp(b, s / (double) steps);
                    mc.level.addParticle(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 0.0, 0.0, 0.0);
                    emitted++;
                }
            }
            previous = node;
        }
    }

    public static void clearDestination() { destination = null; }
}
