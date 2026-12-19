package dev.nullclient.ai.nav;

import dev.nullclient.ai.AIKeys;
import dev.nullclient.ai.bt.Blackboard;
import dev.nullclient.ai.task.Breaker;
import dev.nullclient.ai.task.Pillar;
import dev.nullclient.core.input.InputOverride;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Walks a {@link Path} by emitting movement actions and a target view angle into the blackboard.
 *
 * <p>It cuts corners along verified straight lines (it only aims past a node when the whole line to it is standable
 * at hitbox width), keeps the route index in sync with where the player actually is (knockback, overshoot, a lucky
 * jump), lines up before parkour jumps and corrects in the air, climbs ladders, and only declares itself stuck when it
 * was actually trying to move: digging a block or placing a pillar while standing still no longer counts as a stall.
 * On failure it records why, so the planner can route around it and ".ai why" can show it.
 */
public final class PathFollower {
    public enum Result { RUNNING, DONE, FAILED }

    private static final int STUCK_LIMIT = 28;
    private static final int STALL_LIMIT = 22;
    private static final int VALIDATE_EVERY = 4;
    private static final int LOOKAHEAD = 5;
    private static final double HALF_WIDTH = 0.31;

    private final Path path;
    private int index = 1;
    private int consumed;
    private int stuck;
    private double bestDistance = Double.MAX_VALUE;
    private double lastX;
    private double lastY;
    private double lastZ;
    private boolean haveLastPosition;
    private int noMoveTicks;
    private boolean intendedMove;
    private int age;
    private boolean sprinting;
    private String failure = "";
    private Pillar pillar;

    public PathFollower(Path path) {
        this.path = path;
    }

    public Path path() {
        return path;
    }

    public int consumed() {
        return consumed;
    }

    public int index() {
        return index;
    }

    /** Why the last tick returned FAILED. */
    public String failure() {
        return failure;
    }

    /** The node the follower is currently heading for. */
    public PathNode currentNode() {
        return index < path.size() ? path.get(index) : path.last();
    }

    private Result fail(String why) {
        failure = why;
        return Result.FAILED;
    }

    private static String where(PathNode n) {
        return n.move.name().toLowerCase() + " at " + n.x + "," + n.y + "," + n.z;
    }

    /** Cells that must be empty before the player can make this dig move. */
    private static List<BlockPos> cellsToClear(PathNode prev, PathNode t) {
        List<BlockPos> out = new ArrayList<>(3);
        switch (t.move) {
            case DIG_WALK -> {
                out.add(new BlockPos(t.x, t.y + 1, t.z));
                out.add(new BlockPos(t.x, t.y, t.z));
            }
            case DIG_DOWN -> {
                out.add(new BlockPos(t.x, t.y + 2, t.z));
                out.add(new BlockPos(t.x, t.y + 1, t.z));
                out.add(new BlockPos(t.x, t.y, t.z));
            }
            case DIG_UP -> {
                out.add(new BlockPos(prev.x, prev.y + 2, prev.z));
                out.add(new BlockPos(t.x, t.y + 1, t.z));
                out.add(new BlockPos(t.x, t.y, t.z));
            }
            default -> {
            }
        }
        return out;
    }

    private static boolean flatMove(MoveType m) {
        return m == MoveType.WALK || m == MoveType.DIAGONAL;
    }

    /** True if the hitbox can walk the straight line from {@code from} to the centre of {@code to} without leaving solid ground. */
    private static boolean lineClear(WorldView view, Vec3 from, PathNode to) {
        double tx = to.x + 0.5;
        double tz = to.z + 0.5;
        double dx = tx - from.x;
        double dz = tz - from.z;
        double len = Math.hypot(dx, dz);
        int steps = Math.max(1, (int) Math.ceil(len / 0.25));
        for (int i = 1; i <= steps; i++) {
            double px = from.x + dx * i / steps;
            double pz = from.z + dz * i / steps;
            for (int cx = 0; cx < 2; cx++) {
                for (int cz = 0; cz < 2; cz++) {
                    int bx = (int) Math.floor(px + (cx == 0 ? -HALF_WIDTH : HALF_WIDTH));
                    int bz = (int) Math.floor(pz + (cz == 0 ? -HALF_WIDTH : HALF_WIDTH));
                    if (!view.canStand(bx, to.y, bz) || view.touchesHazard(bx, to.y, bz)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    public Result tick(LocalPlayer p, ClientLevel level, Blackboard bb) {
        age++;
        if (path.size() < 2) {
            return Result.DONE;
        }
        Vec3 pos = p.position();
        boolean grounded = p.onGround() || p.isInWater() || p.onClimbable();
        if (haveLastPosition) {
            double moved = pos.distanceToSqr(new Vec3(lastX, lastY, lastZ));
            if (intendedMove && moved < 0.0009 && grounded) {
                noMoveTicks++;
            } else {
                noMoveTicks = 0;
            }
        }
        lastX = pos.x;
        lastY = pos.y;
        lastZ = pos.z;
        haveLastPosition = true;
        if (noMoveTicks > STALL_LIMIT) {
            return fail("no positional progress for " + noMoveTicks + " ticks; searching for an escape route");
        }

        WorldView view = new WorldView(level);

        // Advance past every node we are standing on, and re-sync if we ended up further along than the index says.
        while (index < path.size()) {
            PathNode t = path.get(index);
            double hd = Math.hypot(t.x + 0.5 - pos.x, t.z + 0.5 - pos.z);
            boolean yOk = Math.abs(pos.y - t.y) < 0.9;
            double tolerance = t.move == MoveType.PARKOUR ? 0.7 : 0.4;
            boolean reached = hd < tolerance && yOk && grounded;
            if (!reached && hd < 0.7 && yOk && index + 1 < path.size() && flatMove(t.move) && flatMove(path.get(index + 1).move)) {
                reached = true;
            }
            if (!reached) {
                int ahead = resync(pos, grounded);
                if (ahead > index) {
                    index = ahead;
                    consumed++;
                    stuck = 0;
                    noMoveTicks = 0;
                    bestDistance = Double.MAX_VALUE;
                    continue;
                }
                break;
            }
            index++;
            consumed++;
            stuck = 0;
            noMoveTicks = 0;
            bestDistance = Double.MAX_VALUE;
        }
        if (index >= path.size()) {
            return Result.DONE;
        }

        if (age % VALIDATE_EVERY == 0) {
            for (int i = index; i < Math.min(path.size(), index + 3); i++) {
                PathNode n = path.get(i);
                boolean ok;
                if (n.move == MoveType.PILLAR) {
                    ok = view.bodyFree(n.x, n.y, n.z) && view.bodyFree(n.x, n.y + 1, n.z);
                } else if (n.move.isDig()) {
                    ok = view.clearable(n.x, n.y, n.z) && view.clearable(n.x, n.y + 1, n.z);
                } else {
                    ok = view.canStand(n.x, n.y, n.z);
                }
                if (!ok) {
                    return fail("the way changed: " + where(n) + " is no longer valid");
                }
            }
        }

        PathNode t = path.get(index);
        PathNode prev = path.get(index - 1);
        double dx = t.x + 0.5 - pos.x;
        double dz = t.z + 0.5 - pos.z;
        double hd = Math.hypot(dx, dz);

        if (hd > 4.5 || pos.y < t.y - 1.8) {
            return fail("drifted off the route near " + where(t));
        }

        intendedMove = true;
        if (t.move.isDig()) {
            for (BlockPos cell : cellsToClear(prev, t)) {
                if (view.bodyFree(cell.getX(), cell.getY(), cell.getZ())) {
                    continue;
                }
                Breaker.Result r = Breaker.step(bb, cell);
                if (r == Breaker.Result.FAILED) {
                    String reason = bb.get(AIKeys.FAIL_REASON);
                    bb.set(AIKeys.FAIL_REASON, null);
                    return fail("could not dig (" + (reason == null ? "unknown" : reason) + ") for " + where(t));
                }
                stuck = 0;
                noMoveTicks = 0;
                intendedMove = false;
                if (r == Breaker.Result.BUSY) {
                    return Result.RUNNING;
                }
            }
        }

        double metric = hd + Math.abs(pos.y - t.y) * 0.5;
        if (metric < bestDistance - 0.02) {
            bestDistance = metric;
            stuck = 0;
        } else if (t.move != MoveType.PARKOUR && ++stuck > STUCK_LIMIT) {
            return fail("stuck for " + STUCK_LIMIT + " ticks heading for " + where(t));
        }

        // Aim: on a run of flat nodes, aim at the furthest one that is reachable in a straight, verified line.
        double ax = t.x + 0.5;
        double az = t.z + 0.5;
        if (flatMove(t.move) && grounded) {
            for (int j = Math.min(path.size() - 1, index + LOOKAHEAD); j > index; j--) {
                boolean run = true;
                for (int k = index; k <= j; k++) {
                    PathNode n = path.get(k);
                    if (!flatMove(n.move) || n.y != t.y) {
                        run = false;
                        break;
                    }
                }
                if (run && lineClear(view, pos, path.get(j))) {
                    ax = path.get(j).x + 0.5;
                    az = path.get(j).z + 0.5;
                    break;
                }
            }
        }
        double adx = ax - pos.x;
        double adz = az - pos.z;
        double ahd = Math.hypot(adx, adz);
        float yaw = ahd > 0.05 ? (float) Math.toDegrees(Math.atan2(-adx, adz)) : p.getYRot();
        bb.set(AIKeys.YAW, yaw);
        bb.set(AIKeys.PITCH, 12.0f);
        if (ahd > 0.05) {
            InputOverride.setDirection(adx / ahd, adz / ahd);
        }

        // Sprint whenever the next move is safe to sprint; stop only for precision moves.
        boolean sprintMove = flatMove(t.move);
        if (sprintMove && !p.isInWater() && hd > 0.8 && path.size() - index > 1) {
            sprinting = true;
        } else if (!sprintMove || hd < 0.55 || p.isInWater()) {
            sprinting = false;
        }

        int actions = InputOverride.FORWARD;
        switch (t.move) {
            case WALK, DIAGONAL, DIG_WALK -> {
                if (sprinting) {
                    actions |= InputOverride.SPRINT;
                }
            }
            case STEP_UP, DIG_UP -> {
                if (grounded && hd < 1.25 && pos.y < t.y - 0.05) {
                    actions |= InputOverride.JUMP;
                }
            }
            case PARKOUR -> actions = parkour(p, pos, prev, t, hd);
            case CLIMB -> {
                if (hd < 0.2) {
                    actions = 0;
                }
                if (t.y > pos.y + 0.05) {
                    actions |= InputOverride.JUMP;
                }
                stuck = 0;
            }
            case SWIM -> {
                if (hd < 0.3) {
                    actions = 0;
                }
            }
            case PILLAR -> {
                if (pillar == null) {
                    pillar = new Pillar();
                }
                actions = 0;
                stuck = 0;
                noMoveTicks = 0;
                intendedMove = false;
                Pillar.Result pr = pillar.step(bb, p, level, prev.x, prev.y, prev.z);
                if (pr == Pillar.Result.FAILED) {
                    return fail(pillar.failure());
                }
            }
            default -> {
            }
        }

        // Water: rise or sink toward the next node's height instead of always floating up.
        if (p.isInLava()) {
            actions |= InputOverride.JUMP;
        } else if (p.isInWater() && t.move != MoveType.PILLAR) {
            double dyTarget = t.y - pos.y;
            if (dyTarget > 0.3) {
                actions |= InputOverride.JUMP;
            } else if (dyTarget < -0.3) {
                actions = (actions & ~InputOverride.JUMP) | InputOverride.SNEAK;
            }
        }

        // If progress stalls while grounded, attempt a jump to escape shallow holes/edges.
        boolean special = t.move == MoveType.PILLAR || t.move == MoveType.CLIMB || t.move == MoveType.PARKOUR
                || t.move == MoveType.DESCEND;
        if ((stuck > 4 || noMoveTicks > 4) && !special && !p.isInWater()) {
            if (grounded) {
                actions |= InputOverride.JUMP;
            } else if (noMoveTicks > 9) {
                actions = (actions & ~InputOverride.FORWARD) | InputOverride.BACK;
            }
        }
        AIKeys.addActions(bb, actions);
        return Result.RUNNING;
    }

    /** The furthest node ahead that the player is clearly standing on, or -1. Skips only plain walking nodes. */
    private int resync(Vec3 pos, boolean grounded) {
        if (!grounded) {
            return -1;
        }
        int best = -1;
        for (int j = index + 1; j < Math.min(path.size(), index + 4); j++) {
            PathNode n = path.get(j);
            if (n.move.isDig() || n.move == MoveType.PILLAR || n.move == MoveType.PARKOUR) {
                break;
            }
            double hd = Math.hypot(n.x + 0.5 - pos.x, n.z + 0.5 - pos.z);
            if (hd < 0.45 && Math.abs(pos.y - n.y) < 0.9) {
                best = j;
            }
        }
        return best;
    }

    /**
     * Parkour: line up on the jump axis, sprint, jump at the edge, then steer in the air so the landing is not
     * overshot. Sideways error before take-off is corrected on the ground instead of being jumped with.
     */
    private int parkour(LocalPlayer p, Vec3 pos, PathNode prev, PathNode t, double hd) {
        double sx = Integer.signum(t.x - prev.x);
        double sz = Integer.signum(t.z - prev.z);
        double along = (pos.x - (prev.x + 0.5)) * sx + (pos.z - (prev.z + 0.5)) * sz;
        double lateral = Math.abs((pos.x - (prev.x + 0.5)) * sz - (pos.z - (prev.z + 0.5)) * sx);
        int gap = Math.abs(t.x - prev.x) + Math.abs(t.z - prev.z);
        int actions = InputOverride.FORWARD;
        if (p.onGround()) {
            boolean aligned = lateral < 0.22;
            double takeoff = gap >= 3 ? 0.45 : 0.32;
            if (!aligned) {
                // creep along the axis until lined up
                return actions;
            }
            if (along > gap - 0.6) {
                // already over (or on) the landing block: settle in, do not hop again
                return actions;
            }
            actions |= InputOverride.SPRINT;
            if (along >= takeoff) {
                actions |= InputOverride.JUMP;
            }
            return actions;
        }
        // airborne
        double landingAlong = (t.x + 0.5 - pos.x) * sx + (t.z + 0.5 - pos.z) * sz;
        if (landingAlong < 0.25) {
            actions = landingAlong < -0.35 ? InputOverride.BACK : 0;
        } else {
            actions |= InputOverride.SPRINT;
        }
        return actions;
    }
}
