package dev.nullclient.mixin;

import dev.nullclient.gui.FreeCamera;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Applies a detached world camera after vanilla updates the normal player camera. */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Invoker("setPosition")
    protected abstract void nullclient$setPosition(double x, double y, double z);

    @Invoker("setRotation")
    protected abstract void nullclient$setRotation(float yaw, float pitch);

    @Inject(method = "update", at = @At("TAIL"), require = 0)
    private void nullclient$detachedView(CallbackInfo ci) {
        if (!FreeCamera.active()) return;
        Vec3 pos = FreeCamera.position();
        if (pos == null) return;
        nullclient$setPosition(pos.x, pos.y, pos.z);
        nullclient$setRotation(FreeCamera.yaw(), FreeCamera.pitch());
    }
}
