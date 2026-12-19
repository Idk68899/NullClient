package dev.nullclient.mixin;

import dev.nullclient.gui.MenuScreen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds an "AI" button to the pause menu so the AI menu opens with one tap, in game. */
@Mixin(PauseScreen.class)
public abstract class NullPauseScreenMixin extends Screen {
    protected NullPauseScreenMixin() {
        super(null);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void nullclient$addAiButton(CallbackInfo ci) {
        if (!((PauseScreen) (Object) this).showsPauseMenu()) {
            return;
        }
        this.addRenderableWidget(Button.builder(Component.literal("AI"), b -> this.minecraft.gui.setScreen(new MenuScreen()))
                .bounds(4, 4, 60, 20).build());
    }
}
