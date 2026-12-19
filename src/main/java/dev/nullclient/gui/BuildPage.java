package dev.nullclient.gui;

import dev.nullclient.ai.AIRuntime;
import dev.nullclient.ai.plan.Inv;
import dev.nullclient.build.Blueprint;
import dev.nullclient.build.BuildJob;
import dev.nullclient.build.Designs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;

import java.util.List;
import java.util.Map;

/**
 * Build page: choose or invent a design, see it as a hologram in the world, move and turn it, check the materials
 * and the verifier's findings, then let the AI gather everything and build it.
 */
final class BuildPage implements Page {
    private final Field invent = new Field(40).hint("invent for: sugar cane, cobblestone, shelter...");
    private final Field schem = new Field(200).hint("schematic: https link or file name");
    private final Field saveName = new Field(24).hint("blueprint name");
    private int design;
    private int width = 2;
    private int length = 8;
    private int budget = 600;
    private String note = "";

    BuildPage() {
        invent.onEnter = this::inventNow;
        schem.onEnter = this::loadSchem;
    }

    @Override
    public String title() {
        return "Build";
    }

    @Override
    public int width() {
        return 352;
    }

    @Override
    public int height() {
        return 560;
    }

    private void aimHere(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p != null) {
            BuildJob.INSTANCE.setAnchor(p.blockPosition().below().relative(p.getDirection(), 3));
        }
    }

    private void preview(Minecraft mc) {
        try {
            BuildJob.INSTANCE.load(Designs.make(Designs.ALL.get(design).key(), width, length), null);
            if (BuildJob.INSTANCE.anchor() == null) {
                aimHere(mc);
            }
            note = "Hologram shown. Aim it, check the list, then Build.";
        } catch (RuntimeException e) {
            note = e.getMessage();
        }
    }

    private void loadSchem() {
        String src = schem.text.trim();
        if (src.isEmpty()) {
            note = "Paste a direct link to a .schem, .litematic or .nbt file.";
            return;
        }
        note = "Loading...";
        dev.nullclient.build.SchematicLoader.loadAsync(src, bp -> {
            try {
                BuildJob.INSTANCE.load(bp, null);
                if (BuildJob.INSTANCE.anchor() == null) {
                    aimHere(Minecraft.getInstance());
                }
                note = "Loaded " + bp.name + " (" + bp.nonAirCount() + " blocks)";
            } catch (RuntimeException e) {
                note = e.getMessage();
            }
        }, msg -> note = msg);
    }

    private void inventNow() {
        Minecraft mc = Minecraft.getInstance();
        try {
            Designs.Invention inv = Designs.invent(invent.text.trim(), budget);
            BuildJob.INSTANCE.load(inv.blueprint(), inv.reasoning());
            if (BuildJob.INSTANCE.anchor() == null) {
                aimHere(mc);
            }
            note = "Invented: " + inv.blueprint().name;
        } catch (RuntimeException e) {
            note = e.getMessage();
        }
    }

    @Override
    public void draw(Ui ui, int x, int y, int w, int h) {
        BuildJob job = BuildJob.INSTANCE;
        Minecraft mc = Minecraft.getInstance();
        int half = (w - 4) / 2;

        // status card with progress bar
        job.updateProgress(mc.level);
        ui.fill(x, y, w, 46, 0x99101826);
        ui.fill(x, y, 3, 46, job.building() ? Theme.GOOD : Theme.accent());
        String head = !job.has() ? "NO DESIGN" : job.source().name.toUpperCase(java.util.Locale.ROOT) + "  " + job.phase();
        ui.text(head, x + 10, y + 6, job.building() ? Theme.GOOD : Theme.MUTED);
        int bar = w - 20;
        ui.fill(x + 10, y + 22, bar, 6, 0xFF1B2433);
        if (job.total() > 0) {
            ui.fill(x + 10, y + 22, (int) (bar * (job.done() / (double) job.total())), 6, Theme.GOOD);
        }
        ui.label(job.has() ? job.done() + "/" + job.total() + "  " + job.status() : "Pick a design below.", x + 10, y + 32, w - 16, Theme.MUTED);
        y += 54;

        ui.text("DESIGN", x, y, Theme.accent());
        y += 13;
        for (int i = 0; i < Designs.ALL.size(); i++) {
            int idx = i;
            int bx = x + (i % 2) * (half + 4);
            int by = y + (i / 2) * 21;
            ui.button((i == design ? "> " : "") + Designs.ALL.get(i).title(), bx, by, half, 19, () -> design = idx);
            if (i == design) {
                ui.fill(bx, by, 3, 19, Theme.accent());
            }
        }
        y += ((Designs.ALL.size() + 1) / 2) * 21 + 2;
        ui.label(Designs.ALL.get(design).blurb(), x, y, w, Theme.MUTED);
        y += 14;
        ui.text("Width", x, y + 5, Theme.MUTED);
        ui.button("-", x + 40, y, 20, 19, () -> width = Math.max(1, width - 1));
        ui.label(Integer.toString(width), x + 66, y + 6, 20, Theme.TEXT);
        ui.button("+", x + 84, y, 20, 19, () -> width = Math.min(6, width + 1));
        ui.text("Length", x + 120, y + 5, Theme.MUTED);
        ui.button("-", x + 164, y, 20, 19, () -> length = Math.max(4, length - 2));
        ui.label(Integer.toString(length), x + 190, y + 6, 20, Theme.TEXT);
        ui.button("+", x + 208, y, 20, 19, () -> length = Math.min(24, length + 2));
        ui.button("Show hologram", x + 238, y, w - 238, 19, () -> preview(mc));
        y += 26;

        ui.field(invent, x, y, w - 72, 20);
        ui.button("Invent", x + w - 68, y, 68, 20, this::inventNow);
        y += 25;
        ui.field(schem, x, y, w - 72, 20);
        ui.button("Schematic", x + w - 68, y, 68, 20, this::loadSchem);
        y += 22;
        java.util.List<String> sfiles = dev.nullclient.build.SchematicLoader.files();
        for (int i = 0; i < sfiles.size() && i < 4; i++) {
            String f = sfiles.get(i);
            ui.button(f, x + (i % 2) * (half + 4), y + (i / 2) * 20, half, 18, () -> {
                schem.text = f;
                loadSchem();
            });
        }
        y += ((Math.min(sfiles.size(), 4) + 1) / 2) * 20 + 4;

        if (job.has()) {
            ui.text("HOLOGRAM", x, y, Theme.accent());
            y += 13;
            ui.button("Here", x, y, 56, 19, () -> aimHere(mc));
            ui.button("Crosshair", x + 60, y, 70, 19, () -> {
                if (FreeCamera.selectLookTarget(mc) && FreeCamera.destination() != null) {
                    job.setAnchor(FreeCamera.destination());
                } else {
                    note = "No block hit. Aim at a block (freecam helps).";
                }
            });
            ui.button("Rotate", x + 134, y, 56, 19, job::rotate);
            ui.button("Mirror", x + 194, y, 56, 19, job::mirror);
            ui.button("Show: " + (WorldOverlay.hologram ? "ON" : "OFF"), x + 254, y, w - 254, 19,
                    () -> WorldOverlay.hologram = !WorldOverlay.hologram);
            y += 23;
            int bw = (w - 20) / 6;
            ui.button("X-", x, y, bw, 18, () -> job.nudge(-1, 0, 0));
            ui.button("X+", x + (bw + 4), y, bw, 18, () -> job.nudge(1, 0, 0));
            ui.button("Y-", x + (bw + 4) * 2, y, bw, 18, () -> job.nudge(0, -1, 0));
            ui.button("Y+", x + (bw + 4) * 3, y, bw, 18, () -> job.nudge(0, 1, 0));
            ui.button("Z-", x + (bw + 4) * 4, y, bw, 18, () -> job.nudge(0, 0, -1));
            ui.button("Z+", x + (bw + 4) * 5, y, bw, 18, () -> job.nudge(0, 0, 1));
            y += 22;
            BlockPos top = job.turned() == null ? BlockPos.ZERO : job.turned().max();
            ui.text("Layers", x, y + 5, Theme.MUTED);
            ui.button("-", x + 44, y, 20, 18, () -> job.setLayerLimit(Math.max(-1, Math.min(job.layerLimit(), top.getY()) - 1)));
            ui.label(job.layerLimit() >= top.getY() ? "all" : "<= " + job.layerLimit(), x + 70, y + 6, 40, Theme.TEXT);
            ui.button("+", x + 108, y, 20, 18, () -> job.setLayerLimit(job.layerLimit() + 1 >= top.getY() ? Integer.MAX_VALUE : job.layerLimit() + 1));
            ui.button("Done blocks: " + (WorldOverlay.showDone ? "shown" : "hidden"), x + 134, y, w - 134, 18,
                    () -> WorldOverlay.showDone = !WorldOverlay.showDone);
            y += 26;

            // materials
            ui.text("MATERIALS  (have / need)", x, y, Theme.accent());
            y += 13;
            LocalPlayer p = mc.player;
            Map<String, Integer> have = p == null ? Map.of() : Inv.snapshot(p);
            Map<String, Integer> need = job.building() ? job.remainingMaterials(mc.level) : job.source().materials();
            int shown = 0;
            for (Map.Entry<String, Integer> e : need.entrySet()) {
                if (shown++ >= 7) {
                    ui.label("+" + (need.size() - 7) + " more", x, y, w, Theme.MUTED);
                    y += 12;
                    break;
                }
                int hv = have.getOrDefault(e.getKey(), 0);
                ui.label(e.getKey() + "   " + hv + " / " + e.getValue(), x, y, w, hv >= e.getValue() ? Theme.GOOD : Theme.WARN);
                y += 12;
            }
            y += 4;
            List<String> problems = job.problems();
            if (problems.isEmpty()) {
                ui.label("Verifier: all checks passed.", x, y, w, Theme.GOOD);
                y += 12;
            }
            for (int i = 0; i < Math.min(3, problems.size()); i++) {
                ui.label("! " + problems.get(i), x, y, w, 0xFFFF6B6B);
                y += 12;
            }
            for (String n : job.source().notes) {
                ui.label("- " + n, x, y, w, Theme.MUTED);
                y += 12;
                break;
            }
            y += 6;

            ui.button(job.building() ? "Building..." : "Build it", x, y, half, 24, () -> {
                if (!AIRuntime.started()) {
                    Ui.cmd("start");
                }
                Ui.cmd("buildrun");
            });
            ui.fill(x, y, 3, 24, Theme.GOOD);
            ui.button("Stop / clear", x + half + 4, y, half, 24, () -> {
                if (job.building()) {
                    Ui.cmd("stop");
                    job.stop("Stopped.");
                } else {
                    job.clear();
                }
            });
            y += 30;

            ui.field(saveName, x, y, w - 56, 20);
            ui.button("Save", x + w - 52, y, 52, 20, () -> {
                String n = saveName.text.trim();
                if (!n.isEmpty()) {
                    Blueprint src = job.source();
                    Blueprint copy = new Blueprint(n);
                    copy.description = src.description;
                    copy.notes.addAll(src.notes);
                    copy.blocks().putAll(src.blocks());
                    note = copy.save();
                }
            });
            y += 24;
        }
        List<String> saved = Blueprint.saved();
        for (int i = 0; i < saved.size() && i < 6; i++) {
            String s = saved.get(i);
            ui.button("Load " + s, x + (i % 2) * (half + 4), y + (i / 2) * 21, half, 19, () -> {
                try {
                    BuildJob.INSTANCE.load(Blueprint.load(s), null);
                    if (BuildJob.INSTANCE.anchor() == null) {
                        aimHere(mc);
                    }
                    note = "Loaded " + s;
                } catch (Exception e) {
                    note = "Could not load " + s;
                }
            });
        }
        y += ((Math.min(saved.size(), 6) + 1) / 2) * 21 + 4;
        ui.label(note, x, y, w, Theme.MUTED);
    }
}
