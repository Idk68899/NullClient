package dev.nullclient.build;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Parametric blueprint generators. Each one takes a size and produces a blueprint relative to an anchor; the
 * {@link Verifier} then checks the result against the game rules before anything is shown or built.
 * y=0 is the ground layer that is replaced, y=-1 is the foundation under it.
 */
public final class Designs {
    public record Info(String key, String title, String blurb) {
    }

    public static final List<Info> ALL = List.of(
            new Info("sugarcane", "Sugar cane farm", "Water-fed rows of cane; harvest by hand or with the AI."),
            new Info("sugarcane_auto", "Auto cane farm (experimental)", "Observer + piston harvester per column, redstone link."),
            new Info("cobble", "Cobblestone generator (experimental)", "Lava, a stone cell and water in a walled pit. Mine from above."),
            new Info("tower", "Pillar shelter", "Small stone shelter with a door gap and torches."));

    private Designs() {
    }

    public static Blueprint make(String key, int width, int length) {
        String k = key.toLowerCase(Locale.ROOT);
        return switch (k) {
            case "sugarcane", "cane", "sugar_cane" -> sugarcane(width, length);
            case "sugarcane_auto", "autocane", "auto_cane" -> sugarcaneAuto(Math.max(1, width), Math.max(3, length));
            case "cobble", "cobblestone", "cobble_gen" -> cobble(Math.max(2, length));
            case "tower", "shelter" -> shelter();
            default -> throw new IllegalArgumentException("unknown design '" + key + "'. Designs: sugarcane, sugarcane_auto, cobble, tower");
        };
    }

    /**
     * Rows of sand (cane on top) separated by one water channel. One water source feeds up to 8 channel cells because
     * flowing water hydrates sugar cane just like a source does, so a long channel only needs a source every 8 blocks.
     * Channels are capped at both ends so water cannot escape, and sit on a cobblestone foundation.
     */
    public static Blueprint sugarcane(int groups, int length) {
        int g = Math.max(1, Math.min(groups, 6));
        int len = Math.max(4, Math.min(length, 24));
        Blueprint bp = new Blueprint("sugarcane_" + g + "x" + len);
        bp.description = g + " channels, " + (g * 2 * len) + " cane plants";
        int width = g * 3 + 2;
        // foundation + end caps
        bp.fill(0, -1, 0, width - 1, -1, len + 1, "cobblestone");
        for (int x = 0; x < width; x++) {
            bp.put(x, 0, 0, "cobblestone");
            bp.put(x, 0, len + 1, "cobblestone");
        }
        for (int i = 0; i < g; i++) {
            int wx = 2 + i * 3;      // water column
            for (int z = 1; z <= len; z++) {
                bp.put(wx - 1, 0, z, "sand");
                bp.put(wx + 1, 0, z, "sand");
                bp.put(wx - 1, 1, z, "sugar_cane");
                bp.put(wx + 1, 1, z, "sugar_cane");
                bp.put(wx, 0, z, (z - 1) % 8 == 0 ? "water" : "air");
            }
        }
        // outer wall columns left/right so nothing leaks sideways
        for (int z = 1; z <= len; z++) {
            bp.put(0, 0, z, "cobblestone");
            bp.put(width - 1, 0, z, "cobblestone");
        }
        // columns between groups (x = 2+i*3+2 is the next group's left sand) are already sand; walkway for harvesting
        bp.note("Cane needs water on a side of its sand block: every sand block here touches a water channel.");
        bp.note("One water source every 8 blocks keeps each channel flowing; you need one bucket (reused).");
        bp.note("Harvest the top two blocks of each plant; leave the bottom block to regrow.");
        return bp;
    }

    /**
     * Auto-harvest variant, one module per cane column (z spacing 3). Per module (side view, y up):
     * cane on sand at x=0; an observer at x=0,z-1,y=3 faces the cane and watches the cell where the third block grows;
     * the observer's back powers a solid block, a dust line carries the signal over to a piston at y=2 that pushes the
     * cane sideways and breaks it. The observer watches y=3 while the piston works at y=2, so the piston head is never
     * the thing the observer sees (that would make a clock).
     */
    public static Blueprint sugarcaneAuto(int columns, int rows) {
        int cols = Math.max(1, Math.min(columns, 6));
        int n = Math.max(1, Math.min(rows, 8));
        Blueprint bp = new Blueprint("autocane_" + cols + "x" + n);
        bp.description = "experimental: " + (cols * n) + " observer-piston cane columns";
        int depth = n * 4 + 2;
        int width = cols * 3 + 3;
        bp.fill(0, -1, 0, width, -1, depth, "cobblestone");
        // containment: the whole water column strip is stone first, water replaces it where needed
        for (int c = 0; c < cols; c++) {
            for (int z = 0; z <= depth; z++) {
                bp.put(2 + c * 3 - 1, 0, z, "cobblestone");
            }
        }
        for (int z = 0; z <= depth; z++) {
            bp.put(width, 0, z, "cobblestone");
        }
        for (int c = 0; c < cols; c++) {
            int x = 2 + c * 3;       // cane column x
            for (int r = 0; r < n; r++) {
                int z = 2 + r * 4;   // cane z; observer at z-1, relay behind it at z-2
                bp.put(x, 0, z, "sand");
                bp.put(x - 1, 0, z, "water");          // west neighbour hydrates the sand
                bp.put(x, 1, z, "sugar_cane");
                // support column for observer/relay on the north side
                bp.put(x, 0, z - 1, "cobblestone");
                bp.put(x, 1, z - 1, "cobblestone");
                bp.put(x, 2, z - 1, "cobblestone");
                bp.put(x, 3, z - 1, "observer[facing=south]");
                bp.put(x, 3, z - 2, "cobblestone");            // powered by the observer's back
                // east side: dust line along z at y=3 over a stone row, piston at y=2 under the last dust
                bp.put(x + 1, 0, z, "cobblestone");
                bp.put(x + 1, 1, z, "cobblestone");
                bp.put(x + 1, 2, z, "piston[facing=west]");
                bp.put(x + 1, 3, z, "redstone_wire");
                for (int dz = 1; dz <= 2; dz++) {
                    bp.put(x + 1, 0, z - dz, "cobblestone");
                    bp.put(x + 1, 1, z - dz, "cobblestone");
                    bp.put(x + 1, 2, z - dz, "cobblestone");
                    bp.put(x + 1, 3, z - dz, "redstone_wire");
                }
            }
        }
        bp.note("EXPERIMENTAL: the signal path is checked by the static verifier, but the timing and the item collection are not game-tested.");
        bp.note("Dropped cane lands in the cane column; pick it up by hand or add hoppers/water to your taste.");
        return bp;
    }

    /**
     * The classic three-cell generator: lava source, an open cell, water source, walled in. Flowing lava meeting water
     * makes cobblestone in the open cell; mine it and it regenerates. Mine from above.
     */
    public static Blueprint cobble(int ignoredLength) {
        Blueprint bp = new Blueprint("cobble_gen");
        bp.description = "lava | stone cell | water, walled";
        bp.fill(-1, -1, -1, 3, -1, 1, "cobblestone");
        for (int x = -1; x <= 3; x++) {
            bp.put(x, 0, -1, "cobblestone");
            bp.put(x, 0, 1, "cobblestone");
        }
        bp.put(-1, 0, 0, "cobblestone");
        bp.put(3, 0, 0, "cobblestone");
        bp.put(0, 0, 0, "lava");
        bp.put(1, 0, 0, "air");
        bp.put(2, 0, 0, "water");
        bp.note("EXPERIMENTAL: if the water reaches the lava source first it makes obsidian instead. Watch the first fill.");
        bp.note("Needs two buckets in turn; the builder refills from natural water/lava within 24 blocks.");
        return bp;
    }

    /** A small walled shelter: floor, walls, roof, door gap and two torches. */
    public static Blueprint shelter() {
        Blueprint bp = new Blueprint("shelter");
        bp.description = "5x5 stone shelter";
        bp.fill(0, 0, 0, 4, 0, 4, "cobblestone");
        bp.fill(0, 1, 0, 4, 3, 4, "cobblestone");
        bp.fill(1, 1, 1, 3, 3, 3, "air");
        bp.put(2, 1, 0, "air");
        bp.put(2, 2, 0, "air");
        bp.fill(0, 4, 0, 4, 4, 4, "cobblestone");
        bp.put(1, 1, 1, "torch");
        bp.put(3, 1, 3, "torch");
        return bp;
    }

    // ------------------------------------------------------------------ "invent"

    public record Invention(Blueprint blueprint, List<String> reasoning) {
    }

    /**
     * Designs something for a goal by composing the generators and searching their size parameters: for each candidate
     * it verifies the result, prices it in materials against a budget, and keeps the best yield per cost. This is a
     * search over known-good modules, not free-form invention; the reasoning lists what it tried.
     */
    public static Invention invent(String goal, int budgetItems) {
        String g = goal.toLowerCase(Locale.ROOT).replace(' ', '_');
        List<String> why = new ArrayList<>();
        List<String> modules = new ArrayList<>();
        if (g.contains("sugar") || g.contains("cane") || g.equals("paper") || g.equals("book")) {
            modules.add("sugarcane");
            modules.add("sugarcane_auto");
        } else if (g.contains("cobble") || g.contains("stone")) {
            modules.add("cobble");
        } else if (g.contains("shelter") || g.contains("house") || g.contains("base")) {
            modules.add("tower");
        } else {
            throw new IllegalArgumentException("I do not have a production module for '" + goal
                    + "' yet. I can design: sugar cane, cobblestone, a shelter.");
        }
        Blueprint best = null;
        double bestScore = -1;
        for (String m : modules) {
            for (int w = 1; w <= 6; w++) {
                for (int l = 4; l <= 24; l += 4) {
                    Blueprint bp;
                    try {
                        bp = make(m, w, l);
                    } catch (IllegalArgumentException e) {
                        continue;
                    }
                    List<String> problems = Verifier.check(bp);
                    int cost = 0;
                    for (int c : bp.materials().values()) {
                        cost += c;
                    }
                    if (!problems.isEmpty() || cost > budgetItems) {
                        continue;
                    }
                    double yield = Math.max(1, plants(bp));
                    double score = yield / Math.max(1, cost) + (m.endsWith("auto") ? 0.0 : 0.02);
                    if (score > bestScore) {
                        bestScore = score;
                        best = bp;
                        why.add("candidate " + bp.name + ": yield " + (int) yield + ", cost " + cost + " items, score "
                                + String.format(Locale.ROOT, "%.3f", score));
                    }
                }
            }
        }
        if (best == null) {
            throw new IllegalArgumentException("nothing verified within " + budgetItems + " items; raise the budget");
        }
        why.add("chosen: " + best.name + " (" + best.description + ")");
        return new Invention(best, why);
    }

    private static int plants(Blueprint bp) {
        int n = 0;
        for (BlockSpec s : bp.blocks().values()) {
            if (s.id().equals("sugar_cane")) {
                n++;
            }
        }
        return n == 0 ? bp.nonAirCount() / 10 : n;
    }
}
