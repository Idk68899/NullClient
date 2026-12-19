package dev.nullclient.gui;

import dev.nullclient.ai.AIAgent;
import dev.nullclient.ai.nav.MoveType;
import dev.nullclient.ai.nav.Path;
import dev.nullclient.ai.nav.PathNode;
import dev.nullclient.build.BlockSpec;
import dev.nullclient.build.BuildJob;
import dev.nullclient.course.Course;
import dev.nullclient.course.CourseManager;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Real 3D lines in the world (vanilla gizmos, drawn through walls): the route the AI is following coloured by move
 * type, the destination, and the parkour course with its checkpoints. Emitted once per client tick; vanilla keeps
 * the lines on screen until the next tick.
 */
public final class WorldOverlay {
    public static boolean route = true;
    public static boolean course = true;
    public static boolean throughWalls = true;
    public static boolean hologram = true;
    public static boolean showDone = false;
    private static final int HOLO_MAX = 420;
    private record Ghost(BlockPos pos, BlockSpec spec, int rel) {
    }
    private static final List<Ghost> ghosts = new ArrayList<>();
    private static long ghostsAt = -100;
    /** Set when the gizmo API threw; the caller falls back to particles. */
    private static boolean broken;

    private static final int WALK = 0xFF00E5FF;
    private static final int PARKOUR = 0xFFFF38CC;
    private static final int DIG = 0xFFFFAA33;
    private static final int PILLAR = 0xFFFFE23B;
    private static final int CLIMB = 0xFF33FF99;
    private static final int DESCEND = 0xFF5C8CFF;
    private static final int SWIM = 0xFF4AA8FF;
    private static final int DONE = 0xFF55FF99;
    private static final int NEXT = 0xFFFFE23B;
    private static final int FUTURE = 0xFFB0B8C8;

    private WorldOverlay() {
    }

    public static boolean broken() {
        return broken;
    }

    private static int colour(MoveType m) {
        return switch (m) {
            case PARKOUR -> PARKOUR;
            case DIG_WALK, DIG_DOWN, DIG_UP -> DIG;
            case PILLAR -> PILLAR;
            case CLIMB -> CLIMB;
            case DESCEND -> DESCEND;
            case SWIM -> SWIM;
            default -> WALK;
        };
    }

    public static void line(Vec3 a, Vec3 b, int colour, float width) {
        if (throughWalls) {
            Gizmos.line(a, b, colour, width).setAlwaysOnTop();
        } else {
            Gizmos.line(a, b, colour, width);
        }
    }

    public static void box(AABB bb, int colour) {
        if (throughWalls) {
            Gizmos.cuboid(bb, GizmoStyle.stroke(colour)).setAlwaysOnTop();
        } else {
            Gizmos.cuboid(bb, GizmoStyle.stroke(colour));
        }
    }

    /** Call once per client tick while in a world. */
    public static void emit(Minecraft mc, AIAgent agent, BlockPos destination) {
        if (broken || mc.level == null || mc.player == null) {
            return;
        }
        try (Gizmos.TemporaryCollection ignored = mc.collectPerTickGizmos()) {
            if (route && agent != null) {
                drawRoute(mc, agent);
            }
            if (destination != null) {
                drawBeacon(destination, mc.level.getGameTime());
            }
            if (course) {
                drawCourse(mc);
            }
            if (hologram) {
                drawBuild(mc);
            }
            dev.nullclient.module.ModuleManager.INSTANCE.render(mc);
        } catch (Throwable t) {
            broken = true;
        }
    }

    private static void drawRoute(Minecraft mc, AIAgent agent) {
        Path path = agent.navigationPath();
        if (path == null || path.size() < 2) {
            return;
        }
        int from = Math.max(0, agent.navigationIndex() - 1);
        Vec3 eye = mc.player.position().add(0.0, 0.1, 0.0);
        PathNode prev = path.get(from);
        Vec3 pv = new Vec3(prev.x + 0.5, prev.y + 0.12, prev.z + 0.5);
        // the line starts at the player so it always reads as "from here"
        if (from + 1 < path.size()) {
            PathNode first = path.get(from + 1);
            line(eye, new Vec3(first.x + 0.5, first.y + 0.12, first.z + 0.5), colour(first.move), 4.0f);
        }
        int drawn = 0;
        for (int i = from + 1; i < path.size() && drawn < 160; i++, drawn++) {
            PathNode n = path.get(i);
            Vec3 nv = new Vec3(n.x + 0.5, n.y + 0.12, n.z + 0.5);
            if (i > from + 1) {
                line(pv, nv, colour(n.move), 3.0f);
            }
            if (n.move != MoveType.WALK && n.move != MoveType.DIAGONAL) {
                // mark the cells that need more than walking: jumps, digging, pillars, ladders, drops
                box(new AABB(n.x + 0.1, n.y, n.z + 0.1, n.x + 0.9, n.y + 0.2, n.z + 0.9), colour(n.move));
            }
            pv = nv;
        }
        PathNode end = path.last();
        box(new AABB(end.x + 0.2, end.y, end.z + 0.2, end.x + 0.8, end.y + 1.8, end.z + 0.8),
                path.partial() ? DIG : DONE);
    }

    private static void drawBeacon(BlockPos d, long time) {
        double pulse = 0.5 + 0.5 * Math.sin(time * 0.2);
        double top = d.getY() + 2.0 + pulse * 0.6;
        Vec3 base = new Vec3(d.getX() + 0.5, d.getY(), d.getZ() + 0.5);
        line(base, new Vec3(base.x, top + 6.0, base.z), NEXT, 2.0f);
        box(new AABB(d.getX() + 0.05, d.getY(), d.getZ() + 0.05, d.getX() + 0.95, d.getY() + 0.1, d.getZ() + 0.95), NEXT);
    }

    private static void drawCourse(Minecraft mc) {
        CourseManager cm = CourseManager.INSTANCE;
        Course c = cm.course();
        if (c.points.isEmpty()) {
            return;
        }
        long time = mc.level.getGameTime();
        int next = cm.running() ? cm.nextIndex() : -1;
        Vec3 prev = null;
        for (int i = 0; i < c.points.size(); i++) {
            Course.Checkpoint p = c.points.get(i);
            int colour = next < 0 ? FUTURE : i < next ? DONE : i == next ? NEXT : FUTURE;
            double r = p.radius;
            double h = i == next ? 2.2 + 0.3 * Math.sin(time * 0.25) : 1.8;
            box(new AABB(p.x + 0.5 - r * 0.5, p.y, p.z + 0.5 - r * 0.5, p.x + 0.5 + r * 0.5, p.y + h, p.z + 0.5 + r * 0.5), colour);
            // numbered by height: checkpoint n gets n small ticks above it, so order is readable in the world
            for (int k = 0; k <= Math.min(i, 9); k++) {
                double y = p.y + h + 0.3 + k * 0.22;
                line(new Vec3(p.x + 0.35, y, p.z + 0.5), new Vec3(p.x + 0.65, y, p.z + 0.5), colour, 3.0f);
            }
            Vec3 here = new Vec3(p.x + 0.5, p.y + 0.9, p.z + 0.5);
            if (prev != null) {
                int lc = next >= 0 && i <= next ? (i < next ? DONE : NEXT) : FUTURE;
                line(prev, here, lc, 2.0f);
            }
            if (i == c.points.size() - 1) {
                line(new Vec3(p.x + 0.5, p.y, p.z + 0.5), new Vec3(p.x + 0.5, p.y + 14.0, p.z + 0.5), colour, 2.0f);
            }
            prev = here;
        }
    }

    // ------------------------------------------------------------------ build hologram

    private static int holoColour(BlockSpec s) {
        if (s.isAir()) {
            return 0xFFFF3B3B;
        }
        return switch (s.id()) {
            case "piston", "sticky_piston", "observer", "hopper", "dispenser", "dropper" -> 0xFFFF9A3C;
            case "redstone_wire", "redstone_torch", "lever", "repeater", "comparator", "redstone_block" -> 0xFFFF4A6A;
            case "water" -> 0xFF4AA8FF;
            case "lava" -> 0xFFFF6A00;
            case "sugar_cane" -> 0xFF55EE77;
            case "sand", "red_sand" -> 0xFFF2E09A;
            default -> 0xFFD8E4FF;
        };
    }

    private static void drawBuild(Minecraft mc) {
        BuildJob job = BuildJob.INSTANCE;
        if (!job.has() || job.anchor() == null || job.turned() == null) {
            return;
        }
        long time = mc.level.getGameTime();
        if (time - ghostsAt >= 10) {
            ghostsAt = time;
            rebuildGhosts(mc, job);
        }
        // overall footprint
        BlockPos mn = job.abs(job.turned().min());
        BlockPos mx = job.abs(job.turned().max());
        box(new AABB(mn.getX(), mn.getY(), mn.getZ(), mx.getX() + 1, mx.getY() + 1, mx.getZ() + 1), 0xFFFFFFFF);
        BlockPos a = job.anchor();
        line(new Vec3(a.getX() + 0.5, a.getY() + 1, a.getZ() + 0.5), new Vec3(a.getX() + 0.5, a.getY() + 7, a.getZ() + 0.5), 0xFFFFFFFF, 2.0f);
        for (Ghost g : ghosts) {
            BlockPos q = g.pos();
            boolean skipped = job.skipped().contains(q);
            int c = skipped ? 0xFFFF00FF : holoColour(g.spec());
            double in = g.spec().isAir() ? 0.3 : 0.07;
            box(new AABB(q.getX() + in, q.getY() + in, q.getZ() + in, q.getX() + 1 - in, q.getY() + 1 - in, q.getZ() + 1 - in), c);
            // facing arrow so pistons and observers can be checked before building
            if (g.spec().facing() != null && !g.spec().isAir()) {
                Vec3 ctr = Vec3.atCenterOf(q);
                var f = g.spec().facing();
                line(ctr, ctr.add(f.getStepX() * 0.7, f.getStepY() * 0.7, f.getStepZ() * 0.7), 0xFFFFFFFF, 3.0f);
            }
        }
    }

    private static void rebuildGhosts(Minecraft mc, BuildJob job) {
        ghosts.clear();
        Vec3 pp = mc.player.position();
        List<Ghost> all = new ArrayList<>();
        for (Map.Entry<BlockPos, BlockSpec> e : job.turned().blocks().entrySet()) {
            if (e.getKey().getY() > job.layerLimit()) {
                continue;
            }
            BlockPos w = job.abs(e.getKey());
            if (w.distToCenterSqr(pp.x, pp.y, pp.z) > 80.0 * 80.0) {
                continue;
            }
            BlockState st = mc.level.getBlockState(w);
            BlockSpec spec = e.getValue();
            boolean matches = spec.matches(st);
            if (matches && !showDone) {
                continue;
            }
            if (spec.isAir() && st.isAir()) {
                continue;
            }
            all.add(new Ghost(w, spec, e.getKey().getY()));
        }
        all.sort((x, y) -> Double.compare(x.pos().distToCenterSqr(pp.x, pp.y, pp.z), y.pos().distToCenterSqr(pp.x, pp.y, pp.z)));
        for (int i = 0; i < Math.min(HOLO_MAX, all.size()); i++) {
            ghosts.add(all.get(i));
        }
    }
}
