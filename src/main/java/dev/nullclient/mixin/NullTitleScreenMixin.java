package dev.nullclient.mixin;

import dev.nullclient.gui.MenuScreen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds an "AI" button to the main menu that opens the NullClient menu (no keyboard needed, so it works on touch launchers). */
@Mixin(TitleScreen.class)
public abstract class NullTitleScreenMixin extends Screen {
    protected NullTitleScreenMixin() {
        super(null);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void nullclient$addAiButton(CallbackInfo ci) {
        this.addRenderableWidget(Button.builder(Component.literal("AI"), b -> this.minecraft.gui.setScreen(new MenuScreen()))
                .bounds(this.width - 100, 76, 96, 20).build());
    }
}
