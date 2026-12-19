package dev.nullclient.ai.task;

import dev.nullclient.ai.AIKeys;
import dev.nullclient.ai.Say;
import dev.nullclient.ai.AISettings;
import dev.nullclient.ai.RunLog;
import dev.nullclient.ai.bt.Blackboard;
import dev.nullclient.ai.bt.Condition;
import dev.nullclient.ai.bt.Node;
import dev.nullclient.ai.bt.Repeater;
import dev.nullclient.ai.bt.Selector;
import dev.nullclient.ai.bt.Sequence;
import dev.nullclient.ai.bt.Status;
import dev.nullclient.ai.bt.Task;
import dev.nullclient.ai.nav.AStarPathfinder;
import dev.nullclient.ai.nav.Path;
import dev.nullclient.ai.nav.PathFollower;
import dev.nullclient.ai.nav.PathNode;
import dev.nullclient.ai.nav.WorldView;
import dev.nullclient.ai.plan.Inv;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Leaf implementations and tree builders for navigation tasks. Route planning first tries plain walking; if
 * there is no walking route (and it is not exploring), it retries once allowing tunnelling and pillaring.
 * Cells where a route failed are remembered and avoided by the next plan. The longest drop it will plan depends on
 * health and whether a water bucket is available (see {@link #fallLimit}). A missing goal never crashes the planner.
 */
public final class NavTasks {
    private static final int MAX_REPLANS = 20;
    // Small per-tick slices keep mobile frame time stable while allowing useful search progress.
    private static final long SEARCH_NANOS = 3_000_000L;
    private static final int SEARCH_CHUNK = 48;
    private static final int MAX_EXPANSIONS = 40_000;
    private static final int MAX_EXPANSIONS_DIG = 15_000;
    private static final int MAX_AVOID = 200;

    private NavTasks() {
    }

    // ------------------------------------------------------------------ trees

    /** Reactive goto tree: arrive > follow current path > (re)plan > abort. */
    public static Node gotoTree() {
        return new Selector("Goto", false,
                new Sequence("Arrived", false,
                        new Condition("AtGoal", NavTasks::atGoal),
                        new Task("Finish", bb -> {
                            resetNav(bb);
                            return Status.SUCCESS;
                        })),
                new Sequence("FollowPath", false,
                        new Condition("HasPath", bb -> bb.get(AIKeys.PATH) != null),
                        new Task("Walk", NavTasks::followPath)),
                new Sequence("Plan", false,
                        new Condition("CanReplan", bb -> bb.getOrDefault(AIKeys.REPLANS, 0) < MAX_REPLANS),
                        new Task("AStar", NavTasks::planPath)),
                new Task("Abort", bb -> {
                    if (bb.get(AIKeys.FAIL_REASON) == null) {
                        bb.set(AIKeys.FAIL_REASON, "navigation failed after " + MAX_REPLANS + " replans");
                    }
                    RunLog.add("gave up navigating after " + MAX_REPLANS + " replans");
                    return Status.FAILURE;
                }));
    }

    public static Node wanderTree() {
        Node leg = new Sequence("WanderLeg", true,
                new Task("PickGoal", NavTasks::pickWanderGoal),
                new Selector("TryGoto", false,
                        gotoTree(),
                        new Task("SkipLeg", bb -> {
                            bb.set(AIKeys.FAIL_REASON, null);
                            return Status.SUCCESS;
                        })),
                new Task("Idle", NavTasks::idle, bb -> bb.set(AIKeys.WAIT_LEFT, null)),
                new Task("ResetNav", bb -> {
                    resetNav(bb);
                    return Status.SUCCESS;
                }));
        return new Repeater("Wander", -1, leg);
    }

    public static Node followTree() {
        return new Repeater("Follow", -1, new Selector("FollowSel", false,
                new Sequence("NoTarget", false,
                        new Condition("TargetMissing", bb -> findTarget(bb) == null),
                        new Task("WaitForTarget", bb -> {
                            resetNav(bb);
                            return Status.RUNNING;
                        })),
                new Sequence("Near", false,
                        new Condition("TargetNear", bb -> targetDistance(bb) < 3.0),
                        new Task("FaceTarget", NavTasks::faceTarget)),
                new Sequence("Chase", false,
                        new Task("TrackGoal", NavTasks::trackGoal),
                        gotoTree()),
                new Task("Recover", bb -> {
                    resetNav(bb);
                    bb.set(AIKeys.FAIL_REASON, null);
                    return Status.RUNNING;
                })));
    }

    // ------------------------------------------------------------------ goto leaves

    static boolean atGoal(Blackboard bb) {
        LocalPlayer p = bb.get(AIKeys.PLAYER);
        BlockPos g = bb.get(AIKeys.GOAL);
        if (p == null || g == null) {
            return false;
        }
        double dx = p.getX() - (g.getX() + 0.5);
        double dz = p.getZ() - (g.getZ() + 0.5);
        return dx * dx + dz * dz <= 0.7 * 0.7 && Math.abs(p.getY() - g.getY()) <= 1.5;
    }

    /** The longest drop the planner may use: unlimited in creative, 20 with a water bucket (the clutch reflex lands it), else by health. */
    static int fallLimit(LocalPlayer p) {
        if (Modes.creative()) {
            return 40;
        }
        if (Inv.count(p, "water_bucket") > 0) {
            return 20;
        }
        float hp = p.getHealth();
        if (hp >= 18.0f) {
            return 7;
        }
        if (hp >= 12.0f) {
            return 5;
        }
        return 3;
    }

    static Status planPath(Blackboard bb) {
        LocalPlayer p = bb.get(AIKeys.PLAYER);
        ClientLevel level = bb.get(AIKeys.LEVEL);
        BlockPos goal = bb.get(AIKeys.GOAL);
        if (goal == null) {
            bb.set(AIKeys.GOAL, p.blockPosition());
            RunLog.add("a route was requested without a destination - staying put and re-evaluating");
            return Status.RUNNING;
        }
        AStarPathfinder.Search search = bb.get(AIKeys.SEARCH);
        if (search == null) {
            if (!p.onGround() && !p.isInWater()) {
                return Status.RUNNING;
            }
            boolean dig = bb.getOrDefault(AIKeys.ALLOW_DIG, false);
            boolean pillar = Placer.count(p) > 0;
            WorldView view = new WorldView(level);
            search = new AStarPathfinder.Search(view, view.feetCell(p.position()), goal,
                    dig ? MAX_EXPANSIONS_DIG : MAX_EXPANSIONS, dig, pillar)
                    .maxFall(fallLimit(p)).penalties(bb.get(AIKeys.AVOID)).parkour(AISettings.parkour());
            bb.set(AIKeys.SEARCH, search);
        }
        long end = System.nanoTime() + SEARCH_NANOS;
        AStarPathfinder.State st = search.state();
        while (st == AStarPathfinder.State.RUNNING && System.nanoTime() < end) {
            st = search.step(SEARCH_CHUNK);
        }
        switch (st) {
            case RUNNING:
                return Status.RUNNING;
            case FOUND:
            case PARTIAL:
                Path path = search.result();
                bb.set(AIKeys.SEARCH, null);
                bb.set(AIKeys.PATH, path);
                bb.set(AIKeys.FOLLOWER, new PathFollower(path));
                return Status.SUCCESS;
            default:
                bb.set(AIKeys.SEARCH, null);
                if (!bb.getOrDefault(AIKeys.ALLOW_DIG, false) && !bb.getOrDefault(AIKeys.EXPLORING, false)) {
                    bb.set(AIKeys.ALLOW_DIG, true);
                    RunLog.add("no walking route to " + goal.toShortString() + " from " + p.blockPosition().toShortString()
                            + " - allowing tunnels and pillars (longest drop " + fallLimit(p) + ")");
                    return Status.RUNNING;
                }
                Path nearest = search.closestPath();
                String why = diagnose(level, p, goal, search);
                RunLog.add("no route at all to " + goal.toShortString() + " from " + p.blockPosition().toShortString() + ": " + why);
                if (nearest != null && nearest.size() >= 3 && !bb.getOrDefault(AIKeys.NEAREST_TRIED, false)) {
                    // No complete route exists. Get as close as the world allows instead of giving up on the spot;
                    // the follow-up plan from there either finds the way or fails with the reason.
                    bb.set(AIKeys.NEAREST_TRIED, true);
                    bb.set(AIKeys.PATH, nearest);
                    bb.set(AIKeys.FOLLOWER, new PathFollower(nearest));
                    Say.talk("no full route (" + why + "). Moving to the nearest reachable point.");
                    return Status.SUCCESS;
                }
                bb.set(AIKeys.FAIL_REASON, "no path to " + goal.toShortString() + " (" + why + ")");
                bb.set(AIKeys.REPLANS, MAX_REPLANS);
                return Status.FAILURE;
        }
    }

    /** A plain-language reason a goal could not be reached, from what the world actually looks like. */
    private static String diagnose(ClientLevel level, LocalPlayer p, BlockPos goal, AStarPathfinder.Search search) {
        WorldView view = new WorldView(level);
        BlockPos start = view.feetCell(p.position());
        if (!level.hasChunk(goal.getX() >> 4, goal.getZ() >> 4)) {
            return "the destination is in a chunk that is not loaded; walk closer or raise render distance";
        }
        boolean goalOk = view.canStand(goal.getX(), goal.getY(), goal.getZ())
                || view.canStand(goal.getX(), goal.getY() + 1, goal.getZ())
                || view.canStand(goal.getX(), goal.getY() - 1, goal.getZ());
        if (!goalOk) {
            return "there is nothing to stand on at the destination (floating, inside a block, or hazardous)";
        }
        if (!view.canStand(start.getX(), start.getY(), start.getZ())) {
            return "my own position " + start.toShortString() + " is not a standable cell (partial block or odd shape?)";
        }
        int tries = search.expansions();
        return "explored " + tries + " cells and got to within about " + Math.round(search.closestDistance())
                + " of it; something blocks the way (water too deep to climb out, a wall with no dig tools, or a drop longer than "
                + fallLimit(p) + ")";
    }

    /** Remembers the cell a failed route was heading for so the next plan avoids it. */
    private static void recordAvoid(Blackboard bb, PathFollower f) {
        PathNode n = f.currentNode();
        if (n.move.isDig()) {
            return;
        }
        AIKeys.Penalties avoid = bb.get(AIKeys.AVOID);
        if (avoid == null || avoid.size() > MAX_AVOID) {
            avoid = new AIKeys.Penalties();
            bb.set(AIKeys.AVOID, avoid);
        }
        // A failed approach makes that cell and its neighbours more expensive, not forbidden. The route may still
        // use them if nothing else exists, and the next plan simply prefers a different way in.
        avoid.bump(BlockPos.asLong(n.x, n.y, n.z), 10.0);
        avoid.bump(BlockPos.asLong(n.x + 1, n.y, n.z), 3.0);
        avoid.bump(BlockPos.asLong(n.x - 1, n.y, n.z), 3.0);
        avoid.bump(BlockPos.asLong(n.x, n.y, n.z + 1), 3.0);
        avoid.bump(BlockPos.asLong(n.x, n.y, n.z - 1), 3.0);
    }

    static Status followPath(Blackboard bb) {
        PathFollower follower = bb.get(AIKeys.FOLLOWER);
        LocalPlayer p = bb.get(AIKeys.PLAYER);
        ClientLevel level = bb.get(AIKeys.LEVEL);
        if (follower == null) {
            bb.set(AIKeys.PATH, null);
            return Status.FAILURE;
        }
        PathFollower.Result r = follower.tick(p, level, bb);
        switch (r) {
            case RUNNING:
                return Status.RUNNING;
            case DONE:
                bb.set(AIKeys.PATH, null);
                bb.set(AIKeys.FOLLOWER, null);
                if (follower.consumed() >= 8) {
                    bb.set(AIKeys.REPLANS, 0);
                }
                return Status.RUNNING;
            default:
                int replans = follower.consumed() >= 8 ? 0 : bb.getOrDefault(AIKeys.REPLANS, 0) + 1;
                RunLog.add("route failed at step " + follower.index() + "/" + (follower.path().size() - 1) + ": "
                        + follower.failure() + " (replan " + replans + ")");
                recordAvoid(bb, follower);
                bb.set(AIKeys.PATH, null);
                bb.set(AIKeys.FOLLOWER, null);
                bb.set(AIKeys.REPLANS, replans);
                return Status.FAILURE;
        }
    }

    static void resetNav(Blackboard bb) {
        bb.set(AIKeys.NEAREST_TRIED, false);
        bb.set(AIKeys.PATH, null);
        bb.set(AIKeys.SEARCH, null);
        bb.set(AIKeys.FOLLOWER, null);
        bb.set(AIKeys.REPLANS, 0);
        bb.set(AIKeys.ALLOW_DIG, null);
        bb.set(AIKeys.AVOID, null);
    }

    // ------------------------------------------------------------------ wander leaves

    static Status pickWanderGoal(Blackboard bb) {
        LocalPlayer p = bb.get(AIKeys.PLAYER);
        ClientLevel level = bb.get(AIKeys.LEVEL);
        int radius = bb.getOrDefault(AIKeys.WANDER_RADIUS, 16);
        BlockPos origin = bb.get(AIKeys.ORIGIN);
        if (origin == null) {
            origin = p.blockPosition();
            bb.set(AIKeys.ORIGIN, origin);
        }
        WorldView view = new WorldView(level);
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        int baseY = p.blockPosition().getY();
        for (int attempt = 0; attempt < 40; attempt++) {
            int x = origin.getX() + rnd.nextInt(-radius, radius + 1);
            int z = origin.getZ() + rnd.nextInt(-radius, radius + 1);
            for (int y = baseY + 6; y >= baseY - 6; y--) {
                if (view.canStand(x, y, z)) {
                    bb.set(AIKeys.GOAL, new BlockPos(x, y, z));
                    return Status.SUCCESS;
                }
            }
        }
        bb.set(AIKeys.GOAL, p.blockPosition());
        return Status.SUCCESS;
    }

    static Status idle(Blackboard bb) {
        Integer left = bb.get(AIKeys.WAIT_LEFT);
        if (left == null) {
            left = ThreadLocalRandom.current().nextInt(40, 121);
        }
        left--;
        if (left <= 0) {
            bb.set(AIKeys.WAIT_LEFT, null);
            return Status.SUCCESS;
        }
        bb.set(AIKeys.WAIT_LEFT, left);
        return Status.RUNNING;
    }

    // ------------------------------------------------------------------ follow leaves

    static AbstractClientPlayer findTarget(Blackboard bb) {
        String name = bb.get(AIKeys.TARGET_NAME);
        LocalPlayer self = bb.get(AIKeys.PLAYER);
        ClientLevel level = bb.get(AIKeys.LEVEL);
        if (name == null || level == null) {
            return null;
        }
        for (AbstractClientPlayer other : level.players()) {
            if (other != self && other.getName().getString().equalsIgnoreCase(name)) {
                return other;
            }
        }
        return null;
    }

    static double targetDistance(Blackboard bb) {
        AbstractClientPlayer t = findTarget(bb);
        LocalPlayer p = bb.get(AIKeys.PLAYER);
        return t == null ? Double.MAX_VALUE : Math.hypot(t.getX() - p.getX(), t.getZ() - p.getZ());
    }

    static Status faceTarget(Blackboard bb) {
        AbstractClientPlayer t = findTarget(bb);
        LocalPlayer p = bb.get(AIKeys.PLAYER);
        resetNav(bb);
        if (t != null) {
            double dx = t.getX() - p.getX();
            double dz = t.getZ() - p.getZ();
            double dy = t.getEyeY() - p.getEyeY();
            bb.set(AIKeys.YAW, (float) Math.toDegrees(Math.atan2(-dx, dz)));
            bb.set(AIKeys.PITCH, (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
        }
        return Status.RUNNING;
    }

    static Status trackGoal(Blackboard bb) {
        AbstractClientPlayer t = findTarget(bb);
        if (t == null) {
            return Status.FAILURE;
        }
        BlockPos tp = t.blockPosition();
        BlockPos cur = bb.get(AIKeys.GOAL);
        if (cur == null || cur.distSqr(tp) > 4.0) {
            bb.set(AIKeys.GOAL, tp);
            bb.set(AIKeys.PATH, null);
            bb.set(AIKeys.SEARCH, null);
            bb.set(AIKeys.FOLLOWER, null);
        }
        return Status.SUCCESS;
    }
}