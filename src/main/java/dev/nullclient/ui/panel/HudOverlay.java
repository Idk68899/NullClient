package dev.nullclient.ui.panel;

import dev.nullclient.NullClient;
import dev.nullclient.ai.AIAgent;
import dev.nullclient.ai.AISettings;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import dev.nullclient.core.macro.MacroManager;
import dev.nullclient.ui.GlassTheme;
import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiWindowFlags;

/** Small status plate in the corner. Always visible, so you can tell the ImGui overlay is drawing. */
public final class HudOverlay {
    private static final int FLAGS = ImGuiWindowFlags.NoDecoration | ImGuiWindowFlags.AlwaysAutoResize
            | ImGuiWindowFlags.NoSavedSettings | ImGuiWindowFlags.NoFocusOnAppearing
            | ImGuiWindowFlags.NoNav | ImGuiWindowFlags.NoInputs | ImGuiWindowFlags.NoMove;

    private HudOverlay() {
    }

    public static void render(NullClient nc) {
        AIAgent agent = nc.ai().activeAgent();
        MacroManager macros = nc.macros();
        ImGui.setNextWindowPos(12f, 34f, ImGuiCond.Always);
        ImGui.setNextWindowBgAlpha(0.45f);
        if (ImGui.begin("##nullhud", FLAGS)) {
            GlassTheme.colored(GlassTheme.CYAN, "NullClient");
            ImGui.sameLine();
            GlassTheme.colored(GlassTheme.MUTED, ".ai menu  |  " + AISettings.planningMode().label());
            if (agent != null) {
                GlassTheme.colored(GlassTheme.CYAN, "AI  " + agent.profile().name + "  " + agent.label());
                GlassTheme.colored(GlassTheme.MUTED, agent.activeNodes());
                Minecraft mc = Minecraft.getInstance();
                BlockPos target = agent.navigationTarget();
                if (mc.player != null && target != null) {
                    double dx = target.getX() + 0.5 - mc.player.getX();
                    double dz = target.getZ() + 0.5 - mc.player.getZ();
                    double distance = Math.sqrt(dx * dx + dz * dz);
                    float targetYaw = (float) (Math.toDegrees(Math.atan2(-dx, dz)));
                    float relative = Mth.wrapDegrees(targetYaw - mc.player.getYRot());
                    String arrow = Math.abs(relative) < 22.5f ? "↑"
                            : relative < -157.5f || relative > 157.5f ? "↓"
                            : relative < -112.5f ? "↙"
                            : relative < -67.5f ? "←"
                            : relative < -22.5f ? "↖"
                            : relative < 22.5f ? "↑"
                            : relative < 67.5f ? "↗"
                            : relative < 112.5f ? "→" : "↘";
                    GlassTheme.colored(GlassTheme.AMBER, "Target " + arrow + "  "
                            + target.getX() + " " + target.getY() + " " + target.getZ()
                            + "  " + Math.round(distance) + "m");
                }
            }
            if (macros.isRecording()) {
                GlassTheme.colored(GlassTheme.RED, "REC  " + macros.recordingName() + "  " + macros.recordedTicks() + "t");
            }
            if (macros.isPlaying()) {
                GlassTheme.colored(GlassTheme.GREEN, "PLAY  " + macros.playingName());
            }
        }
        ImGui.end();
    }
}