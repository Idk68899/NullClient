package dev.nullclient.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** Client-only detached camera used to inspect loaded parkour terrain and place checkpoints. */
public final class ParkourFreeCam {
    private static ArmorStand camera;
    private static float yaw;
    private static float pitch;

    private ParkourFreeCam() { }

    public static boolean active() {
        return camera != null;
    }

    public static Vec3 position() {
        return camera == null ? null : camera.position();
    }

    public static void toggle(Minecraft mc) {
        if (active()) {
            stop(mc);
            return;
        }
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        camera = EntityTypes.ARMOR_STAND.create(mc.level, EntitySpawnReason.COMMAND);
        if (camera == null) return;
        camera.setPos(player.getX(), player.getEyeY(), player.getZ());
        camera.setNoGravity(true);
        camera.noPhysics = true;
        camera.setInvisible(true);
        yaw = player.getYRot();
        pitch = player.getXRot();
        camera.setYRot(yaw);
        camera.setXRot(pitch);
        mc.level.addEntity(camera);
        mc.setCameraEntity(camera);
    }

    public static void stop(Minecraft mc) {
        if (camera == null) return;
        if (mc.player != null) mc.setCameraEntity(mc.player);
        if (mc.level != null) camera.remove(net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
        camera = null;
    }

    /** Called once per client tick. Arrow keys rotate; WASD moves; Space/Shift moves vertically. */
    public static void tick(Minecraft mc) {
        if (camera == null) return;
        if (mc.player == null || mc.level == null || camera.level() != mc.level) {
            stop(mc);
            return;
        }
        long window = GLFW.glfwGetCurrentContext();
        if (window == 0L) return;
        float turn = 3.0f;
        if (GLFW.glfwGetKey(window, GLFW.GLFW_KEY_LEFT) == GLFW.GLFW_PRESS) yaw -= turn;
        if (GLFW.glfwGetKey(window, GLFW.GLFW_KEY_RIGHT) == GLFW.GLFW_PRESS) yaw += turn;
        if (GLFW.glfwGetKey(window, GLFW.GLFW_KEY_UP) == GLFW.GLFW_PRESS) pitch = Math.max(-89.0f, pitch - turn);
        if (GLFW.glfwGetKey(window, GLFW.GLFW_KEY_DOWN) == GLFW.GLFW_PRESS) pitch = Math.min(89.0f, pitch + turn);

        double forward = (mc.options.keyUp.isDown() ? 1.0 : 0.0) - (mc.options.keyDown.isDown() ? 1.0 : 0.0);
        double side = (mc.options.keyRight.isDown() ? 1.0 : 0.0) - (mc.options.keyLeft.isDown() ? 1.0 : 0.0);
        double vertical = (mc.options.keyJump.isDown() ? 1.0 : 0.0) - (mc.options.keyShift.isDown() ? 1.0 : 0.0);
        double rad = Math.toRadians(yaw);
        Vec3 f = new Vec3(-Math.sin(rad), 0.0, Math.cos(rad));
        Vec3 r = new Vec3(Math.cos(rad), 0.0, Math.sin(rad));
        Vec3 move = f.scale(forward).add(r.scale(side)).add(0.0, vertical, 0.0);
        if (move.lengthSqr() > 1.0e-6) {
            double speed = mc.options.keySprint.isDown() ? 1.35 : 0.55;
            camera.setPos(camera.position().add(move.normalize().scale(speed)));
        }
        camera.setYRot(yaw);
        camera.setXRot(pitch);
    }
}
