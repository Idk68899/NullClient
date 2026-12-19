package dev.nullclient.build;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The one build the player is working on: which blueprint, where it is anchored, how it is turned, and how far the
 * builder has got. The hologram and the menu read this; the builder task writes progress into it.
 */
public final class BuildJob {
    public enum Phase { NONE, PREVIEW, BUILDING, DONE }

    public static final BuildJob INSTANCE = new BuildJob();

    private Blueprint source;
    private Blueprint turned;
    private int rotation;
    private boolean mirror;
    private BlockPos anchor;
    private Phase phase = Phase.NONE;
    private String status = "";
    private int total;
    private int done;
    private int layerLimit = Integer.MAX_VALUE;
    private List<String> problems = List.of();
    private List<String> reasoning = List.of();
    private final Set<BlockPos> skipped = new HashSet<>();

    private BuildJob() {
    }

    public Phase phase() {
        return phase;
    }

    public boolean has() {
        return source != null;
    }

    public boolean building() {
        return phase == Phase.BUILDING;
    }

    public Blueprint source() {
        return source;
    }

    /** The blueprint with rotation and mirroring applied, relative to the anchor. */
    public Blueprint turned() {
        return turned;
    }

    public BlockPos anchor() {
        return anchor;
    }

    public int rotation() {
        return rotation;
    }

    public boolean mirrored() {
        return mirror;
    }

    public String status() {
        return status;
    }

    public void setStatus(String s) {
        status = s;
    }

    public int total() {
        return total;
    }

    public int done() {
        return done;
    }

    public List<String> problems() {
        return problems;
    }

    public List<String> reasoning() {
        return reasoning;
    }

    public Set<BlockPos> skipped() {
        return skipped;
    }

    /** Hologram shows only layers at or below this relative y (a huge value means all). */
    public int layerLimit() {
        return layerLimit;
    }

    public void setLayerLimit(int y) {
        layerLimit = y;
    }

    public BlockPos abs(BlockPos rel) {
        return anchor == null ? rel : anchor.offset(rel);
    }

    public void load(Blueprint bp, List<String> why) {
        if (building()) {
            throw new IllegalStateException("A build is running. Stop it first.");
        }
        source = bp;
        rotation = 0;
        mirror = false;
        reasoning = why == null ? List.of() : why;
        problems = Verifier.check(bp);
        layerLimit = Integer.MAX_VALUE;
        skipped.clear();
        rebuild();
        phase = Phase.PREVIEW;
        done = 0;
        status = problems.isEmpty() ? "Preview ready. Aim it, then press Build." : "Design has problems; check the list.";
    }

    private void rebuild() {
        turned = source == null ? null : source.transformed(rotation, mirror);
        total = turned == null ? 0 : turned.nonAirCount();
    }

    public void setAnchor(BlockPos p) {
        if (!building()) {
            anchor = p;
        }
    }

    public void nudge(int dx, int dy, int dz) {
        if (anchor != null && !building()) {
            anchor = anchor.offset(dx, dy, dz);
        }
    }

    public void rotate() {
        if (source != null && !building()) {
            rotation = (rotation + 1) & 3;
            rebuild();
        }
    }

    public void mirror() {
        if (source != null && !building()) {
            mirror = !mirror;
            rebuild();
        }
    }

    public String start() {
        if (source == null || anchor == null) {
            return "Pick a design and aim the hologram first.";
        }
        if (!problems.isEmpty()) {
            return "The design failed verification: " + problems.get(0);
        }
        skipped.clear();
        phase = Phase.BUILDING;
        status = "Building...";
        return null;
    }

    public void stop(String why) {
        if (phase == Phase.BUILDING) {
            phase = Phase.PREVIEW;
        }
        status = why;
    }

    public void finish(String why) {
        phase = Phase.DONE;
        status = why;
    }

    public void clear() {
        source = null;
        turned = null;
        anchor = null;
        phase = Phase.NONE;
        status = "";
        total = 0;
        done = 0;
        problems = List.of();
        reasoning = List.of();
        skipped.clear();
    }

    /** Counts blocks already matching the blueprint. Cheap enough to call every few ticks. */
    public void updateProgress(ClientLevel level) {
        if (turned == null || anchor == null || level == null) {
            return;
        }
        int n = 0;
        for (Map.Entry<BlockPos, BlockSpec> e : turned.blocks().entrySet()) {
            if (!e.getValue().isAir() && e.getValue().matches(level.getBlockState(abs(e.getKey())))) {
                n++;
            }
        }
        done = n;
    }

    /** Items still needed for blocks not yet placed. */
    public Map<String, Integer> remainingMaterials(ClientLevel level) {
        Blueprint rest = new Blueprint("rest");
        if (turned != null && anchor != null && level != null) {
            for (Map.Entry<BlockPos, BlockSpec> e : turned.blocks().entrySet()) {
                if (e.getValue().isAir()) {
                    continue;
                }
                if (!e.getValue().matches(level.getBlockState(abs(e.getKey())))) {
                    rest.blocks().put(e.getKey(), e.getValue());
                }
            }
        }
        return rest.materials();
    }

    public List<String> summary() {
        List<String> out = new ArrayList<>();
        if (source != null) {
            out.add(source.name + (source.description.isEmpty() ? "" : " - " + source.description));
        }
        return out;
    }

    public static BlockPos at(Minecraft mc) {
        return mc.player == null ? null : mc.player.blockPosition();
    }
}
