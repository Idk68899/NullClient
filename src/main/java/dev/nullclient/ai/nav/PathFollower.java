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
 * <p>Smooth steering: on straight stretches it aims midway between the current and next node, and sprint has
 * hysteresis. It also handles step-ups, descents, swimming, parkour take-off, tunnelling (breaking blocks in the
 * way) and pillaring (delegated to {@link Pillar}). On failure it records why, so the planner can route around
 * it and ".ai why" can show it.
 */
public final class PathFollower {
    public enum Result { RUNNING, DONE, FAILED }

    private static final int STUCK_LIMIT = 16;
    private static final int VALIDATE_EVERY = 4;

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

    private static boolean passable(ClientLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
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

    public Result tick(LocalPlayer p, ClientLevel level, Blackboard bb) {
        age++;
        if (path.size() < 2) {
            return Result.DONE;
        }
        Vec3 pos = p.position();
        boolean grounded = p.onGround() || p.isInWater();
        if (haveLastPosition) {
            double moved = pos.distanceToSqr(new Vec3(lastX, lastY, lastZ));
            if (moved < 0.0009 && grounded) noMoveTicks++;
            else noMoveTicks = 0;
        }
        lastX = pos.x;
        lastY = pos.y;
        lastZ = pos.z;
        haveLastPosition = true;
        if (noMoveTicks > 16) {
            return fail("no positional progress for " + noMoveTicks + " ticks; searching for an escape route");
        }

        while (index < path.size()) {
            PathNode t = path.get(index);
            double hd = Math.hypot(t.x + 0.5 - pos.x, t.z + 0.5 - pos.z);
            boolean yOk = Math.abs(pos.y - t.y) < 0.9;
            boolean reached = hd < 0.4 && yOk && grounded;
            if (!reached && hd < 0.7 && yOk && index + 1 < path.size() && t.move.isFlat() && path.get(index + 1).move.isFlat()) {
                reached = true;
            }
            if (!reached) {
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
            WorldView view = new WorldView(level);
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

        if (t.move.isDig()) {
            for (BlockPos cell : cellsToClear(prev, t)) {
                if (passable(level, cell)) {
                    continue;
                }
                Breaker.Result r = Breaker.step(bb, cell);
                if (r == Breaker.Result.FAILED) {
                    String reason = bb.get(AIKeys.FAIL_REASON);
                    bb.set(AIKeys.FAIL_REASON, null);
                    return fail("could not dig (" + (reason == null ? "unknown" : reason) + ") for " + where(t));
                }
                stuck = 0;
                if (r == Breaker.Result.BUSY) {
                    return Result.RUNNING;
                }
            }
        }

        double metric = hd + Math.abs(pos.y - t.y) * 0.5;
        if (metric < bestDistance - 0.02) {
            bestDistance = metric;
            stuck = 0;
        } else if (++stuck > STUCK_LIMIT) {
            return fail("stuck for " + STUCK_LIMIT + " ticks heading for " + where(t));
        }

        // Aim at the actual next node. Midpoint smoothing cuts corners and can oscillate around tight turns.
        double ax = t.x + 0.5;
        double az = t.z + 0.5;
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
        boolean sprintMove = t.move == MoveType.WALK || t.move == MoveType.DIAGONAL;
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
            case PARKOUR -> {
                actions |= InputOverride.SPRINT;
                double sx = Integer.signum(t.x - prev.x);
                double sz = Integer.signum(t.z - prev.z);
                double progress = (pos.x - (prev.x + 0.5)) * sx + (pos.z - (prev.z + 0.5)) * sz;
                if (p.onGround() && progress >= 0.35) {
                    actions |= InputOverride.JUMP;
                }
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
        if ((stuck > 3 || noMoveTicks > 3) && t.move != MoveType.PILLAR && !p.isInWater()) {
            // First recovery response is a jump; if airborne, stop pushing into the obstruction.
            if (grounded) {
                actions |= InputOverride.JUMP;
            } else if (noMoveTicks > 7) {
                actions = (actions & ~InputOverride.FORWARD) | InputOverride.BACK;
            }
        }
        AIKeys.addActions(bb, actions);
        return Result.RUNNING;
    }
}