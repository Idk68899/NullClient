package dev.nullclient.ui;

import dev.nullclient.NullClient;
import dev.nullclient.ai.AIAgent;
import dev.nullclient.ai.AISettings;
import dev.nullclient.ai.AIMemory;
import dev.nullclient.ai.AIRuntime;
import dev.nullclient.ai.RunLog;
import dev.nullclient.ai.world.Vision;
import dev.nullclient.ai.world.WorldScanner;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.List;

/** Start/stop the AI, give it a task, and watch what it is doing. */
final class AiTab implements Tab {
    private static String taskText = "";

    private EditBox taskBox;
    private final Button[] status = new Button[6];
    private int panelW;

    @Override
    public String title() {
        return "AI";
    }

    @Override
    public void build(NullScreen ui, int x, int y, int w) {
        panelW = w;
        boolean on = AIRuntime.started();
        int third = (w - 4) / 3;
        ui.button(on ? "AI: ON" : "AI: OFF", x, y, third, () -> {
            NullScreen.run(on ? "off" : "start");
            ui.reopen();
        });
        ui.button("Stop task", x + third + 2, y, third, () -> NullScreen.run("stop"));
        ui.button("Stop all", x + 2 * (third + 2), y, third, () -> NullScreen.run("stopall"));
        y += 24;
        ui.button("Vision: " + (Vision.enabled() ? "ON (only what it sees)" : "OFF (reads all blocks)"), x, y, w, () -> {
            NullScreen.run("vision " + (Vision.enabled() ? "off" : "on"));
            ui.reopen();
        });
        y += 24;
        int half = (w - 2) / 2;
        ui.button("Mode: Fastest", x, y, half, () -> { AISettings.setPlanningMode(AISettings.PlanningMode.FASTEST); ui.reopen(); });
        ui.button("Mode: Sequential", x + half + 2, y, half, () -> { AISettings.setPlanningMode(AISettings.PlanningMode.SEQUENTIAL); ui.reopen(); });
        y += 24;
        ui.label("Planning: " + AISettings.planningMode().label(), x, y, w);
        y += 22;
        ui.button("Instant turning: " + (AISettings.instantSteering() ? "ON" : "OFF"), x, y, half,
                () -> { AISettings.setInstantSteering(!AISettings.instantSteering()); ui.reopen(); });
        ui.button("Fast movement: " + (AISettings.fastMovement() ? "ON" : "OFF"), x + half + 2, y, half,
                () -> { AISettings.setFastMovement(!AISettings.fastMovement()); ui.reopen(); });
        y += 22;
        ui.button("Route hints: " + (AISettings.routeHints() ? "ON" : "OFF"), x, y, w,
                () -> { AISettings.setRouteHints(!AISettings.routeHints()); ui.reopen(); });
        y += 24;
        ui.label("Tell it what to do, e.g. get me a diamond pickaxe (or speedrun diamond_pickaxe)", x, y, w);
        y += 22;
        taskBox = ui.box(taskText, x, y, w - 54, "task", 120);
        ui.button("Run", x + w - 50, y, 50, () -> {
            String t = taskBox.getValue().trim();
            if (t.isEmpty()) {
                return;
            }
            taskText = t;
            if (!AIRuntime.started()) {
                NullScreen.run("start");
            }
            NullScreen.run(t);
        });
        y += 26;
        ui.button("Set home", x, y, third, () -> NullScreen.run("sethome"));
        ui.button("Go home", x + third + 2, y, third, () -> NullScreen.run("home"));
        ui.button("Go back", x + 2 * (third + 2), y, third, () -> NullScreen.run("back"));
        y += 28;
        for (int i = 0; i < status.length; i++) {
            status[i] = ui.label("", x, y + i * 22, w);
        }
        refresh(ui);
    }

    @Override
    public void save() {
        if (taskBox != null) {
            taskText = taskBox.getValue();
        }
    }

    @Override
    public boolean typing() {
        return taskBox != null && taskBox.isFocused();
    }

    private void line(int i, String text) {
        if (status[i] != null) {
            status[i].setMessage(Component.literal(NullScreen.clip(text, panelW)));
        }
    }

    @Override
    public void refresh(NullScreen ui) {
        if (status[0] == null) {
            return;
        }
        NullClient c = NullScreen.nc();
        Minecraft mc = Minecraft.getInstance();
        AIAgent a = c.ai().activeAgent();
        line(0, AIRuntime.started()
                ? (a == null ? "AI ready - idle" : "doing: " + a.label() + " [" + a.state() + "]")
                : "AI is OFF - press Run or the button above to start it");
        line(1, a == null ? "-" : a.thought());
        LocalPlayer p = mc.player;
        if (AIRuntime.started() && p != null && mc.level != null) {
            WorldScanner s = WorldScanner.INSTANCE;
            BlockPos o = p.blockPosition();
            line(2, "scan " + (s.settled() ? "done" : "running") + ": logs " + s.find("log", o, 96, 5000).size()
                    + ", coal " + s.find("coal_ore", o, 96, 5000).size()
                    + ", iron " + s.find("iron_ore", o, 96, 5000).size()
                    + ", diamond " + s.find("diamond_ore", o, 96, 5000).size());
            line(3, AIMemory.INSTANCE.summary(mc.level));
        } else {
            line(2, "-");
            line(3, "-");
        }
        List<String> r = RunLog.recent(1);
        if (a != null && p != null && AISettings.routeHints()) {
            BlockPos target = a.navigationTarget();
            if (target == null) {
                line(4, "route: waiting for a target");
            } else {
                double dx = target.getX() + 0.5 - p.getX();
                double dz = target.getZ() + 0.5 - p.getZ();
                double dist = Math.hypot(dx, dz);
                float rel = net.minecraft.util.Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-dx, dz)) - p.getYRot());
                String arrow = Math.abs(rel) < 22.5f ? "↑" : rel < -157.5f || rel > 157.5f ? "↓"
                        : rel < -112.5f ? "↙" : rel < -67.5f ? "←" : rel < -22.5f ? "↖"
                        : rel < 22.5f ? "↑" : rel < 67.5f ? "↗" : rel < 112.5f ? "→" : "↘";
                line(4, "next " + arrow + "  " + target.getX() + " " + target.getY() + " " + target.getZ()
                        + "  " + Math.round(dist) + " blocks");
            }
        } else {
            line(4, "route hints: " + (AISettings.routeHints() ? "no active target" : "OFF"));
        }
        line(5, r.isEmpty() ? "log: -" : r.get(0));
    }
}