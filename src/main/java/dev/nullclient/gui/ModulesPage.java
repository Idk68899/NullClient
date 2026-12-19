package dev.nullclient.gui;

import dev.nullclient.module.Module;
import dev.nullclient.module.ModuleManager;
import dev.nullclient.module.Setting;

import java.util.List;

/**
 * Modules: pick a category, click a module to switch it on or off, click its name's "..." to open its settings and
 * key bind underneath. Binds are captured by pressing the key (Escape clears).
 */
final class ModulesPage implements Page {
    private Module.Category category = Module.Category.MOVEMENT;
    private Module selected;

    @Override
    public String title() {
        return "Modules";
    }

    @Override
    public int width() {
        return 352;
    }

    @Override
    public int height() {
        return 500;
    }

    @Override
    public void draw(Ui ui, int x, int y, int w, int h) {
        ModuleManager mm = ModuleManager.INSTANCE;
        Module.Category[] cats = Module.Category.values();
        int tabW = (w - 4 * (cats.length - 1)) / cats.length;
        for (int i = 0; i < cats.length; i++) {
            Module.Category c = cats[i];
            int bx = x + i * (tabW + 4);
            ui.button(c.label, bx, y, tabW, 20, () -> {
                category = c;
                selected = null;
            });
            if (c == category) {
                ui.fill(bx, y + 18, tabW, 2, Theme.accent());
            }
        }
        y += 28;

        List<Module> list = mm.in(category);
        int half = (w - 4) / 2;
        for (int i = 0; i < list.size(); i++) {
            Module m = list.get(i);
            int bx = x + (i % 2) * (half + 4);
            int by = y + (i / 2) * 24;
            ui.button((m.enabled() ? "[x] " : "[ ] ") + m.name, bx, by, half - 26, 21, m::toggle);
            if (m.enabled()) {
                ui.fill(bx, by, 3, 21, Theme.GOOD);
            }
            ui.button("...", bx + half - 22, by, 22, 21, () -> selected = m);
        }
        y += ((list.size() + 1) / 2) * 24 + 8;

        if (selected == null || selected.category != category) {
            ui.label("Click a module to switch it on or off. \"...\" opens its settings.", x, y, w, Theme.MUTED);
            return;
        }
        Module m = selected;
        ui.fill(x, y, w, 1, 0x55FFFFFF);
        y += 8;
        ui.text(m.name.toUpperCase(java.util.Locale.ROOT), x, y, Theme.accent());
        y += 13;
        ui.label(m.description, x, y, w, Theme.MUTED);
        y += 16;

        boolean listening = mm.listening() == m;
        ui.button("Bind: " + (listening ? "press a key..." : ModuleManager.keyName(m.bind())), x, y, w, 20, () -> mm.listenFor(m));
        y += 26;

        for (Setting s : m.settings()) {
            ui.label(s.name, x, y + 6, w - 120, Theme.TEXT);
            if (s.kind == Setting.Kind.BOOL || s.kind == Setting.Kind.MODE) {
                ui.button(s.display(), x + w - 112, y, 112, 19, () -> {
                    s.bump(1);
                    mm.save();
                });
            } else {
                ui.button("-", x + w - 112, y, 22, 19, () -> {
                    s.bump(-1);
                    mm.save();
                });
                ui.label(s.display(), x + w - 86, y + 6, 60, Theme.TEXT);
                ui.button("+", x + w - 22, y, 22, 19, () -> {
                    s.bump(1);
                    mm.save();
                });
            }
            y += 23;
        }
    }
}
