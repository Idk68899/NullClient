package dev.nullclient.mixin;

import dev.nullclient.core.input.InputOverride;
import dev.nullclient.gui.FreeCamera;
import dev.nullclient.module.ModuleManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces polled keyboard input with the arbitrated {@link InputOverride} while an AI task or macro runs, then lets
 * enabled modules (SafeWalk, AutoSprint...) adjust what the player ends up pressing.
 */
@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin extends ClientInput {
    @Inject(method = "tick", at = @At("TAIL"))
    private void nullclient$override(CallbackInfo ci) {
        if (FreeCamera.active()) {
            this.keyPresses = new Input(false, false, false, false, false, false, false);
            this.moveVector = new Vec2(0.0f, 0.0f);
            return;
        }
        if (InputOverride.active()) {
            int a = InputOverride.actions();
            boolean forward = InputOverride.has(a, InputOverride.FORWARD);
            boolean back = InputOverride.has(a, InputOverride.BACK);
            boolean left = InputOverride.has(a, InputOverride.LEFT);
            boolean right = InputOverride.has(a, InputOverride.RIGHT);
            boolean jump = InputOverride.has(a, InputOverride.JUMP);
            boolean sneak = InputOverride.has(a, InputOverride.SNEAK);
            boolean sprint = InputOverride.has(a, InputOverride.SPRINT);
            this.keyPresses = new Input(forward, back, left, right, jump, sneak, sprint);
            float fwd = forward == back ? 0.0f : (forward ? 1.0f : -1.0f);
            float strafe = left == right ? 0.0f : (left ? 1.0f : -1.0f);
            this.moveVector = new Vec2(strafe, fwd).normalized();
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.input == (Object) this) {
            Input before = this.keyPresses;
            Input after = ModuleManager.INSTANCE.modifyInput(before, mc.player);
            if (after != before) {
                this.keyPresses = after;
            }
        }
    }
}
