package dev.nullclient.build;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rule checks on a blueprint, run before a design is shown or built. It knows the planting and hydration rules, the
 * facing rules of directional blocks, fluid containment, and (statically) whether a redstone signal can reach every
 * piston. It is not a tick-accurate simulator: it answers "can power get there", not "is the timing right".
 */
public final class Verifier {
    private static final Set<String> CANE_BASE = Set.of("sand", "red_sand", "dirt", "grass_block", "podzol", "coarse_dirt",
            "rooted_dirt", "mud", "moss_block");
    private static final Set<String> NEEDS_FACING = Set.of("piston", "sticky_piston", "observer", "hopper", "dispenser",
            "dropper", "repeater", "comparator");
    private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    private Verifier() {
    }

    private static String id(Blueprint bp, BlockPos p) {
        BlockSpec s = bp.blocks().get(p);
        return s == null ? "" : s.id();
    }

    private static boolean solid(String id) {
        return !id.isEmpty() && !id.equals("air") && !id.equals("water") && !id.equals("lava") && !id.equals("redstone_wire")
                && !id.equals("sugar_cane") && !id.equals("torch") && !id.equals("observer") && !id.equals("piston")
                && !id.equals("hopper");
    }

    /** Problems found; empty means the design passes every rule. */
    public static List<String> check(Blueprint bp) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<BlockPos, BlockSpec> e : bp.blocks().entrySet()) {
            BlockPos p = e.getKey();
            BlockSpec s = e.getValue();
            if (NEEDS_FACING.contains(s.id()) && s.facing() == null) {
                out.add(s.id() + " at " + p.toShortString() + " has no facing");
            }
            if (s.id().equals("sugar_cane")) {
                String base = id(bp, p.below());
                if (!CANE_BASE.contains(base) && !base.equals("sugar_cane")) {
                    out.add("sugar cane at " + p.toShortString() + " is not on sand or dirt (found '" + base + "')");
                } else if (!base.equals("sugar_cane") && !touchesWater(bp, p.below())) {
                    out.add("sugar cane at " + p.toShortString() + " has no water beside its base block");
                }
            }
            if (s.id().equals("redstone_wire") || s.id().equals("torch")) {
                String below = id(bp, p.below());
                if (!solid(below) && !below.equals("piston")) {
                    out.add(s.id() + " at " + p.toShortString() + " has nothing solid under it");
                }
            }
        }
        out.addAll(redstone(bp));
        return out;
    }

    private static boolean touchesWater(Blueprint bp, BlockPos base) {
        for (Direction d : HORIZONTAL) {
            BlockPos n = base.relative(d);
            if (id(bp, n).equals("water")) {
                return true;
            }
            // flowing water: any water source in the same row within 7 cells along the channel
            if (id(bp, n).equals("air") && flowReaches(bp, n)) {
                return true;
            }
        }
        return false;
    }

    /** True if an explicit-air channel cell is fed by a water source within 7 steps along air cells of the same layer. */
    private static boolean flowReaches(Blueprint bp, BlockPos cell) {
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Map<BlockPos, Integer> dist = new HashMap<>();
        queue.add(cell);
        dist.put(cell, 0);
        while (!queue.isEmpty()) {
            BlockPos c = queue.poll();
            int d = dist.get(c);
            if (d >= 7) {
                continue;
            }
            for (Direction dir : HORIZONTAL) {
                BlockPos n = c.relative(dir);
                if (dist.containsKey(n)) {
                    continue;
                }
                String nid = id(bp, n);
                if (nid.equals("water")) {
                    return true;
                }
                if (nid.equals("air")) {
                    dist.put(n, d + 1);
                    queue.add(n);
                }
            }
        }
        return false;
    }

    /** Static power reach: every piston must be touched by dust that a powered block or observer feeds. */
    private static List<String> redstone(Blueprint bp) {
        List<String> out = new ArrayList<>();
        List<BlockPos> pistons = new ArrayList<>();
        Map<BlockPos, Integer> power = new HashMap<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        for (Map.Entry<BlockPos, BlockSpec> e : bp.blocks().entrySet()) {
            BlockSpec s = e.getValue();
            if (s.id().equals("piston") || s.id().equals("sticky_piston")) {
                pistons.add(e.getKey());
            }
            if (s.id().equals("observer") && s.facing() != null) {
                // the observer's output side powers whatever is behind it
                BlockPos back = e.getKey().relative(s.facing().getOpposite());
                String bid = id(bp, back);
                if (bid.equals("redstone_wire")) {
                    power.put(back, 15);
                    queue.add(back);
                } else if (solid(bid)) {
                    // a strongly powered block powers adjacent dust
                    for (Direction d : Direction.values()) {
                        BlockPos n = back.relative(d);
                        if (id(bp, n).equals("redstone_wire") && !power.containsKey(n)) {
                            power.put(n, 15);
                            queue.add(n);
                        }
                    }
                }
            }
            if (s.id().equals("redstone_block")) {
                for (Direction d : Direction.values()) {
                    BlockPos n = e.getKey().relative(d);
                    if (id(bp, n).equals("redstone_wire") && !power.containsKey(n)) {
                        power.put(n, 15);
                        queue.add(n);
                    }
                }
            }
        }
        while (!queue.isEmpty()) {
            BlockPos c = queue.poll();
            int p = power.get(c);
            if (p <= 1) {
                continue;
            }
            for (Direction d : HORIZONTAL) {
                BlockPos n = c.relative(d);
                if (id(bp, n).equals("redstone_wire") && power.getOrDefault(n, 0) < p - 1) {
                    power.put(n, p - 1);
                    queue.add(n);
                }
            }
        }
        for (BlockPos pst : pistons) {
            BlockSpec ps = bp.blocks().get(pst);
            boolean powered = false;
            for (Direction d : Direction.values()) {
                if (ps.facing() != null && d == ps.facing()) {
                    continue; // a piston is not powered through its face
                }
                BlockPos n = pst.relative(d);
                if (power.containsKey(n)) {
                    // dust powers the block below it and the cells it points at; above the piston is always valid
                    if (d == Direction.UP) {
                        powered = true;
                    } else if (d.getAxis().isHorizontal() && pointsAt(bp, n, pst)) {
                        powered = true;
                    }
                }
            }
            if (!pistons.isEmpty() && !powered) {
                out.add("piston at " + pst.toShortString() + " is never reached by a signal");
            }
        }
        return out;
    }

    /** Dust points at a neighbouring cell if it connects toward it, or sits as a line pointing through it. */
    private static boolean pointsAt(Blueprint bp, BlockPos dust, BlockPos target) {
        Direction toward = null;
        for (Direction d : HORIZONTAL) {
            if (dust.relative(d).equals(target)) {
                toward = d;
            }
        }
        if (toward == null) {
            return false;
        }
        return id(bp, dust.relative(toward.getOpposite())).equals("redstone_wire");
    }
}
