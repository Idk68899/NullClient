package dev.nullclient.ai.task;

import dev.nullclient.ai.AIKeys;
import dev.nullclient.ai.Say;
import dev.nullclient.ai.bt.Blackboard;
import dev.nullclient.ai.bt.Node;
import dev.nullclient.ai.bt.Status;
import dev.nullclient.ai.nav.WorldView;
import dev.nullclient.ai.plan.GoalNode;
import dev.nullclient.ai.plan.Inv;
import dev.nullclient.build.BlockSpec;
import dev.nullclient.build.BuildJob;
import dev.nullclient.build.Materials;
import dev.nullclient.core.input.InputOverride;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Builds the current {@link BuildJob}: gathers every missing material through the normal planner, clears the site,
 * then places the blueprint bottom-up. For each block it walks within reach, turns to the angle that gives the right
 * block state (pistons, observers and the like face away from the placer), places it against a neighbour, and checks
 * the result in the world. Wrong placements are broken and retried; blocks that keep failing are skipped and reported.
 */
public final class BuildTasks {
    private BuildTasks() {
    }

    public static Node tree() {
        return new BuildNode();
    }

    private enum Mode { NONE, BREAK, PLACE, REFILL }

    private record Click(BlockPos neighbor, Direction face) {
    }

    private static final class BuildNode implements Node {
        private static final double REACH = 4.2;
        private static final int AIM_WAIT = 3;
        private static final int MAX_ATTEMPTS = 3;

        private Node gather;
        private String gatherItem = "";
        private Node nav;
        private BlockPos navGoal;
        private Mode mode = Mode.NONE;
        private BlockPos current;
        private int stage;
        private int wait;
        private int attempts;
        private final Map<BlockPos, Integer> failures = new HashMap<>();
        private final Set<BlockPos> given = new HashSet<>();
        private int tick;
        private String refillFluid = "";

        @Override
        public String name() {
            return "Build";
        }

        @Override
        public void reset(Blackboard bb) {
            gather = null;
            nav = null;
            navGoal = null;
            mode = Mode.NONE;
            current = null;
            stage = 0;
            Breaker.abort(bb);
        }

        private Status fail(Blackboard bb, String why) {
            bb.set(AIKeys.FAIL_REASON, why);
            BuildJob.INSTANCE.stop("Stopped: " + why);
            return Status.FAILURE;
        }

        @Override
        public Status tick(Blackboard bb) {
            BuildJob job = BuildJob.INSTANCE;
            LocalPlayer p = bb.get(AIKeys.PLAYER);
            ClientLevel level = bb.get(AIKeys.LEVEL);
            if (!job.building() || job.turned() == null || job.anchor() == null) {
                return fail(bb, "there is no build to run");
            }
            tick++;
            if (tick % 10 == 0) {
                job.updateProgress(level);
            }

            // 1. materials
            if (gather != null) {
                job.setStatus("Getting " + gatherItem);
                Status s = gather.tick(bb);
                if (s == Status.RUNNING) {
                    return Status.RUNNING;
                }
                gather.reset(bb);
                gather = null;
                if (s == Status.FAILURE) {
                    String reason = bb.get(AIKeys.FAIL_REASON);
                    return fail(bb, "could not get " + gatherItem + (reason == null ? "" : " (" + reason + ")"));
                }
            }
            if (mode == Mode.NONE) {
                Map<String, Integer> need = job.remainingMaterials(level);
                Map<String, Integer> have = new HashMap<>(Inv.snapshot(p));
                // a filled bucket is still "the bucket" for planning purposes
                have.merge("bucket", have.getOrDefault("water_bucket", 0) + have.getOrDefault("lava_bucket", 0), Integer::sum);
                for (Map.Entry<String, Integer> e : need.entrySet()) {
                    String item = e.getKey();
                    if (item.equals("water_bucket") || item.equals("lava_bucket")) {
                        continue;
                    }
                    int missing = e.getValue() - have.getOrDefault(item, 0);
                    if (missing > 0) {
                        gatherItem = item;
                        gather = new GoalNode(item, e.getValue());
                        Say.talk("build: need " + missing + " more " + item);
                        return Status.RUNNING;
                    }
                }
                chooseTarget(bb, level, p, job);
                if (mode == Mode.NONE) {
                    job.updateProgress(level);
                    int skipped = job.skipped().size();
                    job.finish(skipped == 0 ? "Build complete." : "Built with " + skipped + " block(s) skipped.");
                    Say.line(job.status());
                    return Status.SUCCESS;
                }
            }

            // 2. act on the current target
            return switch (mode) {
                case BREAK -> doBreak(bb, level, p, job);
                case PLACE -> doPlace(bb, level, p, job);
                case REFILL -> doRefill(bb, level, p, job);
                default -> Status.RUNNING;
            };
        }

        // -------------------------------------------------------------- choosing

        private void chooseTarget(Blackboard bb, ClientLevel level, LocalPlayer p, BuildJob job) {
            BlockPos best = null;
            double bestD = Double.MAX_VALUE;
            // pass 1: clear anything in the way (including cells the blueprint wants empty)
            for (Map.Entry<BlockPos, BlockSpec> e : job.turned().blocks().entrySet()) {
                BlockPos w = job.abs(e.getKey());
                if (job.skipped().contains(w)) {
                    continue;
                }
                BlockState st = level.getBlockState(w);
                BlockSpec spec = e.getValue();
                if (st.isAir() || spec.matches(st) || !st.getFluidState().isEmpty() || st.canBeReplaced()) {
                    continue;
                }
                double d = w.distSqr(p.blockPosition());
                if (d < bestD) {
                    bestD = d;
                    best = w;
                }
            }
            if (best != null) {
                begin(Mode.BREAK, best);
                return;
            }
            // pass 2: place in blueprint order
            for (BlockPos rel : job.turned().order()) {
                BlockPos w = job.abs(rel);
                if (job.skipped().contains(w)) {
                    continue;
                }
                BlockSpec spec = job.turned().blocks().get(rel);
                if (!spec.matches(level.getBlockState(w))) {
                    String item = Materials.itemFor(spec);
                    if (spec.isFluid() && Inv.count(p, item) < 1) {
                        refillFluid = spec.id();
                        begin(Mode.REFILL, w);
                    } else {
                        begin(Mode.PLACE, w);
                    }
                    return;
                }
            }
        }

        private void begin(Mode m, BlockPos target) {
            mode = m;
            current = target;
            stage = 0;
            wait = 0;
            attempts = 0;
            nav = null;
            navGoal = null;
        }

        private void skip(BuildJob job, String why) {
            Say.talk("build: skipping " + current.toShortString() + " (" + why + ")");
            job.skipped().add(current);
            mode = Mode.NONE;
            current = null;
            nav = null;
        }

        private void done() {
            mode = Mode.NONE;
            current = null;
            nav = null;
            navGoal = null;
        }

        // -------------------------------------------------------------- walking

        /** True once the player is within reach of {@code target} and not standing in it. */
        private boolean near(Blackboard bb, ClientLevel level, LocalPlayer p, BlockPos target, BuildJob job) {
            Vec3 c = Vec3.atCenterOf(target);
            boolean inside = p.getBoundingBox().intersects(new AABB(target));
            if (!inside && p.getEyePosition().distanceTo(c) <= REACH) {
                return true;
            }
            if (nav == null) {
                BlockPos stand = findStand(level, p, target, job);
                if (stand == null) {
                    return false;
                }
                navGoal = stand;
                bb.set(AIKeys.GOAL, stand);
                nav = NavTasks.gotoTree();
            }
            Status s = nav.tick(bb);
            if (s != Status.RUNNING) {
                NavTasks.resetNav(bb);
                nav = null;
                if (s == Status.FAILURE) {
                    failures.merge(target, 1, Integer::sum);
                }
            }
            return false;
        }

        private BlockPos findStand(ClientLevel level, LocalPlayer p, BlockPos target, BuildJob job) {
            WorldView view = new WorldView(level);
            BlockPos best = null;
            double bestD = Double.MAX_VALUE;
            Vec3 tc = Vec3.atCenterOf(target);
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    for (int dy = -3; dy <= 1; dy++) {
                        BlockPos c = target.offset(dx, dy, dz);
                        if (!view.canStand(c.getX(), c.getY(), c.getZ()) || view.touchesHazard(c.getX(), c.getY(), c.getZ())) {
                            continue;
                        }
                        if (new Vec3(c.getX() + 0.5, c.getY() + 1.62, c.getZ() + 0.5).distanceTo(tc) > REACH - 0.3) {
                            continue;
                        }
                        // never stand where the build will go
                        BlockPos rel = anchorRel(job, c);
                        BlockPos rel2 = anchorRel(job, c.above());
                        if (job.turned().blocks().containsKey(rel) && !job.turned().blocks().get(rel).isAir()
                                || job.turned().blocks().containsKey(rel2) && !job.turned().blocks().get(rel2).isAir()) {
                            continue;
                        }
                        double d = c.distSqr(p.blockPosition());
                        if (d < bestD) {
                            bestD = d;
                            best = c;
                        }
                    }
                }
            }
            return best;
        }

        private static BlockPos anchorRel(BuildJob job, BlockPos w) {
            return w.subtract(job.anchor());
        }

        // -------------------------------------------------------------- breaking

        private Status doBreak(Blackboard bb, ClientLevel level, LocalPlayer p, BuildJob job) {
            job.setStatus("Clearing " + current.toShortString());
            if (!near(bb, level, p, current, job)) {
                failed(job);
                return Status.RUNNING;
            }
            Breaker.Result r = Breaker.step(bb, current);
            if (r == Breaker.Result.DONE) {
                Breaker.abort(bb);
                done();
            } else if (r == Breaker.Result.FAILED) {
                Breaker.abort(bb);
                skip(job, String.valueOf(bb.get(AIKeys.FAIL_REASON)));
            }
            return Status.RUNNING;
        }

        private boolean failed(BuildJob job) {
            if (current != null && failures.getOrDefault(current, 0) >= 3) {
                skip(job, "could not reach it");
                return true;
            }
            return false;
        }

        // -------------------------------------------------------------- placing

        private static Click pickClick(ClientLevel level, BlockPos target, BlockSpec spec) {
            Direction[] order;
            if (Materials.isHopper(spec) && spec.facing() != null) {
                order = new Direction[]{spec.facing()};
            } else {
                order = new Direction[]{Direction.DOWN, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.UP};
            }
            for (Direction d : order) {
                BlockPos n = target.relative(d);
                BlockState st = level.getBlockState(n);
                if (!st.isAir() && st.getFluidState().isEmpty() && !st.canBeReplaced()) {
                    return new Click(n, d.getOpposite());
                }
            }
            return null;
        }

        private static void aim(Blackboard bb, LocalPlayer p, float yaw, float pitch) {
            bb.set(AIKeys.YAW, yaw);
            bb.set(AIKeys.PITCH, pitch);
            p.setYRot(yaw);
            p.setXRot(pitch);
        }

        private static void lookAt(Blackboard bb, LocalPlayer p, Vec3 target) {
            double dx = target.x - p.getX();
            double dy = target.y - p.getEyeY();
            double dz = target.z - p.getZ();
            aim(bb, p, (float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
        }

        private Status doPlace(Blackboard bb, ClientLevel level, LocalPlayer p, BuildJob job) {
            BlockSpec spec = job.turned().blocks().get(current.subtract(job.anchor()));
            if (spec == null || spec.matches(level.getBlockState(current))) {
                done();
                return Status.RUNNING;
            }
            job.setStatus("Placing " + spec.id() + " at " + current.toShortString());
            if (failed(job)) {
                return Status.RUNNING;
            }
            if (!near(bb, level, p, current, job)) {
                return Status.RUNNING;
            }
            String item = Materials.itemFor(spec);
            if (!equip(p, item)) {
                return Status.RUNNING;
            }
            Minecraft mc = Minecraft.getInstance();
            if (mc.gameMode == null) {
                return fail(bb, "no game mode available");
            }
            BlockState existing = level.getBlockState(current);
            if (!existing.isAir() && existing.getFluidState().isEmpty() && !existing.canBeReplaced()) {
                done(); // clear pass will deal with it
                return Status.RUNNING;
            }
            Click click = pickClick(level, current, spec);
            if (click == null) {
                // nothing to place against yet: come back later, after neighbours exist
                if (++wait > 60) {
                    skip(job, "nothing to attach it to");
                }
                return Status.RUNNING;
            }
            AIKeys.addActions(bb, InputOverride.SNEAK);
            Vec3 hit = Vec3.atCenterOf(click.neighbor()).add(click.face().getStepX() * 0.5, click.face().getStepY() * 0.5,
                    click.face().getStepZ() * 0.5);
            Direction look = Materials.oppositeLook(spec) ? Materials.lookFor(spec) : null;
            if (stage == 0) {
                if (look != null) {
                    float pitch = look == Direction.UP ? -90.0f : look == Direction.DOWN ? 90.0f : 0.0f;
                    aim(bb, p, look.getAxis().isHorizontal() ? look.toYRot() : p.getYRot(), pitch);
                } else {
                    lookAt(bb, p, hit);
                }
                if (++wait >= AIM_WAIT) {
                    stage = 1;
                    wait = 0;
                }
                return Status.RUNNING;
            }
            if (stage == 1) {
                if (look != null) {
                    float pitch = look == Direction.UP ? -90.0f : look == Direction.DOWN ? 90.0f : 0.0f;
                    aim(bb, p, look.getAxis().isHorizontal() ? look.toYRot() : p.getYRot(), pitch);
                } else {
                    lookAt(bb, p, hit);
                }
                if (spec.isFluid()) {
                    mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
                } else {
                    mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(hit, click.face(), click.neighbor(), false));
                }
                p.swing(InteractionHand.MAIN_HAND);
                stage = 2;
                wait = 0;
                return Status.RUNNING;
            }
            // stage 2: let the server answer, then check the result
            if (++wait < AIM_WAIT + 1) {
                return Status.RUNNING;
            }
            if (spec.matches(level.getBlockState(current))) {
                done();
                return Status.RUNNING;
            }
            if (++attempts >= MAX_ATTEMPTS) {
                skip(job, "the game would not place it as " + spec);
                return Status.RUNNING;
            }
            BlockState now = level.getBlockState(current);
            if (!now.isAir() && now.getFluidState().isEmpty() && !now.canBeReplaced()) {
                // placed in the wrong state: the clear pass breaks it, then it is placed again
                done();
                return Status.RUNNING;
            }
            stage = 0;
            wait = 0;
            return Status.RUNNING;
        }

        // -------------------------------------------------------------- bucket refill

        private Status doRefill(Blackboard bb, ClientLevel level, LocalPlayer p, BuildJob job) {
            String full = refillFluid + "_bucket";
            job.setStatus("Filling a bucket with " + refillFluid);
            if (Inv.count(p, full) >= 1) {
                done();
                return Status.RUNNING;
            }
            if (Inv.count(p, "bucket") < 1) {
                return fail(bb, "I need a bucket for " + refillFluid);
            }
            BlockPos source = findSource(level, p, refillFluid, job);
            if (source == null) {
                return fail(bb, "no " + refillFluid + " source within 24 blocks; bring a " + full);
            }
            if (!near(bb, level, p, source, job)) {
                return Status.RUNNING;
            }
            if (!equip(p, "bucket")) {
                return Status.RUNNING;
            }
            Minecraft mc = Minecraft.getInstance();
            if (mc.gameMode == null) {
                return fail(bb, "no game mode available");
            }
            lookAt(bb, p, Vec3.atCenterOf(source));
            if (++wait == AIM_WAIT) {
                mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
                p.swing(InteractionHand.MAIN_HAND);
            } else if (wait > AIM_WAIT + 8) {
                wait = 0;
                if (++attempts >= MAX_ATTEMPTS) {
                    return fail(bb, "could not fill a bucket with " + refillFluid);
                }
            }
            return Status.RUNNING;
        }

        private BlockPos findSource(ClientLevel level, LocalPlayer p, String fluid, BuildJob job) {
            BlockPos o = p.blockPosition();
            BlockPos best = null;
            double bestD = Double.MAX_VALUE;
            var tag = fluid.equals("water") ? FluidTags.WATER : FluidTags.LAVA;
            BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
            for (int dx = -24; dx <= 24; dx++) {
                for (int dz = -24; dz <= 24; dz++) {
                    for (int dy = -8; dy <= 6; dy++) {
                        mp.set(o.getX() + dx, o.getY() + dy, o.getZ() + dz);
                        BlockState st = level.getBlockState(mp);
                        if (st.getFluidState().isSource() && st.getFluidState().is(tag)
                                && !job.turned().blocks().containsKey(anchorRel(job, mp))) {
                            double d = mp.distSqr(o);
                            if (d < bestD) {
                                bestD = d;
                                best = mp.immutable();
                            }
                        }
                    }
                }
            }
            return best;
        }

        // -------------------------------------------------------------- inventory

        /** Puts {@code itemId} in the selected hotbar slot; returns true once it is there. */
        private static boolean equip(LocalPlayer p, String itemId) {
            Minecraft mc = Minecraft.getInstance();
            Inventory inv = p.getInventory();
            if (Inv.idOf(inv.getItem(inv.getSelectedSlot())).equals(itemId) && !inv.getItem(inv.getSelectedSlot()).isEmpty()) {
                return true;
            }
            for (int i = 0; i < 9; i++) {
                ItemStack s = inv.getItem(i);
                if (!s.isEmpty() && Inv.idOf(s).equals(itemId)) {
                    inv.setSelectedSlot(i);
                    return true;
                }
            }
            if (mc.gameMode == null) {
                return false;
            }
            for (Slot sl : p.inventoryMenu.slots) {
                if (sl.container == inv && sl.getContainerSlot() >= 9 && sl.getContainerSlot() < 36
                        && sl.hasItem() && Inv.idOf(sl.getItem()).equals(itemId)) {
                    mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, sl.index, inv.getSelectedSlot(), ContainerInput.SWAP, p);
                    return false;
                }
            }
            return false;
        }
    }
}
