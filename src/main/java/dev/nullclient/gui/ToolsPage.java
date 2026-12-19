package dev.nullclient.gui;

import dev.nullclient.ai.AIAgent;
import dev.nullclient.ai.AIRuntime;
import dev.nullclient.ai.task.Armor;
import dev.nullclient.core.input.InputOverride;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Compact controls for commands, live-world navigation, and screen mode. */
final class ToolsPage implements Page {
    private static final String[] MODES = {"Quick", "Navigate", "Screen"};
    private final Field tell = new Field(120).hint("get down, get out, stay, get iron armor...");
    private int mode;
    private String note = "";

    ToolsPage() { tell.onEnter = this::goTell; }
    @Override public String title() { return "Tools"; }
    @Override public int width() { return 340; }
    @Override public int height() { return 486; }

    private static void run(String cmd) {
        if (!AIRuntime.started()) Ui.cmd("start");
        Ui.cmd(cmd);
    }
    private void goTell() {
        String value = tell.text.trim();
        if (!value.isEmpty()) run(value);
    }

    @Override
    public void draw(Ui ui, int x, int y, int w, int h) {
        int third = (w - 8) / 3;
        for (int i = 0; i < MODES.length; i++) {
            int selected = i;
            ui.button((i == mode ? "● " : "") + MODES[i], x + i * (third + 4), y, third, 20, () -> mode = selected);
        }
        y += 28;
        switch (mode) {
            case 0 -> quick(ui, x, y, w);
            case 1 -> navigate(ui, x, y, w);
            default -> screen(ui, x, y, w);
        }
    }

    private void quick(Ui ui, int x, int y, int w) {
        int half = (w - 4) / 2;
        ui.text("Quick actions", x, y, Theme.accent()); y += 15;
        String[][] commands = {{"Surface", "up"}, {"Go down", "down"}, {"Home", "home"}, {"Back", "back"}};
        for (int i = 0; i < commands.length; i++) {
            String cmd = commands[i][1];
            ui.button(commands[i][0], x + (i % 2) * (half + 4), y + (i / 2) * 23, half, 19, () -> run(cmd));
        }
        y += 52;
        ui.button("Stop current task", x, y, half, 19, () -> Ui.cmd("stop"));
        ui.button("Stop all AI", x + half + 4, y, half, 19, () -> Ui.cmd("stopall"));
        y += 28;
        ui.text("Custom command", x, y, Theme.MUTED); y += 14;
        ui.field(tell, x, y, w - 56, 21);
        ui.button("Run", x + w - 52, y, 52, 21, this::goTell);
        y += 30;
        ui.button("Auto-wear armor: " + (Armor.enabled ? "ON" : "OFF"), x, y, w, 20, () -> Armor.enabled = !Armor.enabled);
        ui.fill(x, y, 3, 20, Armor.enabled ? Theme.GOOD : Theme.BAD);
        y += 27;
        ui.label("Examples: mine iron_ore | get out | follow Steve | stay", x, y, w, Theme.MUTED);
    }

    private void navigate(Ui ui, int x, int y, int w) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ui.text("WORLD NAVIGATION", x, y, Theme.accent()); y += 17;
        ui.label("Freecam moves the view only. Your player stays where it is.", x, y, w, Theme.MUTED); y += 18;
        ui.button((FreeCamera.active() ? "Disable" : "Enable") + " freecam", x, y, w, 22, () -> FreeCamera.toggle(mc));
        ui.fill(x, y, 3, 22, FreeCamera.active() ? Theme.GOOD : Theme.BAD); y += 28;
        if (FreeCamera.active()) {
            Vec3 pos = FreeCamera.position();
            if (pos != null) {
                ui.label(String.format(java.util.Locale.ROOT, "Camera  %.1f  %.1f  %.1f", pos.x, pos.y, pos.z), x, y, w, Theme.TEXT);
                y += 14;
            }
            ui.label("WASD move · Space/Shift up/down · Ctrl faster · mouse/arrows look", x, y, w, Theme.MUTED); y += 18;
            ui.label("Aim at a block, then select it as the destination.", x, y, w, Theme.MUTED); y += 18;
        }
        ui.button("Select destination at crosshair", x, y, w, 22, () -> {
            if (player == null || mc.level == null) note = "Join a world first.";
            else note = FreeCamera.selectLookTarget(mc) ? "Destination selected in the world." : "No block hit. Aim at a visible block first.";
        }); y += 28;
        BlockPos target = FreeCamera.destination();
        if (target == null) {
            ui.label("Destination: not selected", x, y, w, Theme.MUTED); y += 16;
        } else {
            ui.label("Destination: " + target.getX() + "  " + target.getY() + "  " + target.getZ(), x, y, w, Theme.GOOD); y += 17;
        }
        int half = (w - 4) / 2;
        ui.button("Go there", x, y, half, 21, () -> {
            BlockPos dest = FreeCamera.destination();
            if (dest == null) note = "Select a destination first.";
            else {
                if (FreeCamera.active()) FreeCamera.stop();
                run("goto " + dest.getX() + " " + dest.getY() + " " + dest.getZ());
                note = "AI navigation started.";
            }
        });
        ui.button("Clear target", x + half + 4, y, half, 21, () -> { FreeCamera.clearDestination(); note = "Destination cleared."; });
        y += 28;
        ui.button("In-world route: " + (FreeCamera.routeOverlay() ? "ON" : "OFF"), x, y, half, 20, FreeCamera::toggleRouteOverlay);
        ui.button("World marker: " + (FreeCamera.destinationMarker() ? "ON" : "OFF"), x + half + 4, y, half, 20, FreeCamera::toggleDestinationMarker);
        y += 24;
        ui.button("Parkour jumps: " + (dev.nullclient.ai.AISettings.parkour() ? "ON" : "OFF"), x, y, w, 20, () -> dev.nullclient.ai.AISettings.setParkour(!dev.nullclient.ai.AISettings.parkour()));
        y += 24;
        ui.button("Through walls: " + (WorldOverlay.throughWalls ? "ON" : "OFF"), x, y, w, 20, () -> WorldOverlay.throughWalls = !WorldOverlay.throughWalls);
        y += 27;
        AIAgent agent = Ui.nc() == null ? null : Ui.nc().ai().activeAgent();
        ui.text("AI STATUS", x, y, Theme.accent()); y += 15;
        ui.label(agent == null ? "No active navigation task." : agent.thought(), x, y, w, agent == null ? Theme.MUTED : Theme.TEXT); y += 17;
        ui.label(note, x, y, w, Theme.MUTED);
    }

    private void screen(Ui ui, int x, int y, int w) {
        ui.text("Screen controls", x, y, Theme.accent()); y += 16;
        ui.button("Screen off during AI: " + (ScreenSaver.enabled ? "ON" : "OFF"), x, y, w, 21, () -> ScreenSaver.enabled = !ScreenSaver.enabled);
        ui.fill(x, y, 3, 21, ScreenSaver.enabled ? Theme.GOOD : Theme.BAD); y += 28;
        ui.button("Turn screen off now", x, y, w, 21, ScreenSaver::screenOffNow); y += 29;
        ui.label("Press Screen on, ESC, or END to wake it.", x, y, w, Theme.MUTED); y += 16;
        ui.label(ScreenSaver.hookRan ? "World render hook: active" : "World render hook: not detected", x, y, w,
                ScreenSaver.hookRan ? Theme.GOOD : Theme.WARN);
    }
}
