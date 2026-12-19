package dev.nullclient.build;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A set of blocks at positions relative to an anchor (0,0,0). Air entries mean "must be cleared". */
public final class Blueprint {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final class Entry {
        int x;
        int y;
        int z;
        String block;
    }

    private static final class Dto {
        String name;
        String description;
        List<String> notes = new ArrayList<>();
        List<Entry> blocks = new ArrayList<>();
    }

    public final String name;
    public String description = "";
    public final List<String> notes = new ArrayList<>();
    private final Map<BlockPos, BlockSpec> blocks = new LinkedHashMap<>();

    public Blueprint(String name) {
        this.name = name;
    }

    public Map<BlockPos, BlockSpec> blocks() {
        return blocks;
    }

    public Blueprint put(int x, int y, int z, String block) {
        blocks.put(new BlockPos(x, y, z), BlockSpec.of(block));
        return this;
    }

    public Blueprint fill(int x1, int y1, int z1, int x2, int y2, int z2, String block) {
        BlockSpec spec = BlockSpec.of(block);
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                    blocks.put(new BlockPos(x, y, z), spec);
                }
            }
        }
        return this;
    }

    public Blueprint note(String n) {
        notes.add(n);
        return this;
    }

    public BlockSpec at(int x, int y, int z) {
        return blocks.get(new BlockPos(x, y, z));
    }

    public boolean isEmpty() {
        return blocks.isEmpty();
    }

    /** Smallest corner (x,y,z) of the bounding box. */
    public BlockPos min() {
        int x = Integer.MAX_VALUE;
        int y = Integer.MAX_VALUE;
        int z = Integer.MAX_VALUE;
        for (BlockPos p : blocks.keySet()) {
            x = Math.min(x, p.getX());
            y = Math.min(y, p.getY());
            z = Math.min(z, p.getZ());
        }
        return blocks.isEmpty() ? BlockPos.ZERO : new BlockPos(x, y, z);
    }

    public BlockPos max() {
        int x = Integer.MIN_VALUE;
        int y = Integer.MIN_VALUE;
        int z = Integer.MIN_VALUE;
        for (BlockPos p : blocks.keySet()) {
            x = Math.max(x, p.getX());
            y = Math.max(y, p.getY());
            z = Math.max(z, p.getZ());
        }
        return blocks.isEmpty() ? BlockPos.ZERO : new BlockPos(x, y, z);
    }

    public int nonAirCount() {
        int n = 0;
        for (BlockSpec s : blocks.values()) {
            if (!s.isAir()) {
                n++;
            }
        }
        return n;
    }

    /** Copy rotated clockwise by quarter turns around the origin, optionally mirrored first. */
    public Blueprint transformed(int quarterTurns, boolean mirror) {
        Blueprint out = new Blueprint(name);
        out.description = description;
        out.notes.addAll(notes);
        int q = Math.floorMod(quarterTurns, 4);
        for (Map.Entry<BlockPos, BlockSpec> e : blocks.entrySet()) {
            int x = e.getKey().getX();
            int z = e.getKey().getZ();
            BlockSpec spec = e.getValue();
            if (mirror) {
                x = -x;
                spec = spec.mirrored();
            }
            for (int i = 0; i < q; i++) {
                int nx = -z;
                z = x;
                x = nx;
            }
            out.blocks.put(new BlockPos(x, e.getKey().getY(), z), spec.rotated(q));
        }
        return out;
    }

    /** Placement order: bottom layer first; inside a layer, supports before things that attach to them. */
    public List<BlockPos> order() {
        List<BlockPos> list = new ArrayList<>();
        for (Map.Entry<BlockPos, BlockSpec> e : blocks.entrySet()) {
            if (!e.getValue().isAir()) {
                list.add(e.getKey());
            }
        }
        list.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY)
                .thenComparingInt(p -> Materials.rank(blocks.get(p)))
                .thenComparingInt(BlockPos::getX).thenComparingInt(BlockPos::getZ));
        return list;
    }

    /** Items needed to build it: item id to count. Reusable buckets count once. */
    public Map<String, Integer> materials() {
        Map<String, Integer> m = new LinkedHashMap<>();
        boolean fluid = false;
        for (BlockSpec s : blocks.values()) {
            if (s.isAir()) {
                continue;
            }
            if (s.isFluid()) {
                fluid = true;
                m.putIfAbsent("bucket", 1);
                continue;
            }
            m.merge(Materials.itemFor(s), 1, Integer::sum);
        }
        if (!fluid) {
            m.remove("bucket");
        }
        return m;
    }

    // ------------------------------------------------------------------ files

    private static Path dir() {
        return FabricLoader.getInstance().getConfigDir().resolve("nullclient").resolve("blueprints");
    }

    public String save() {
        Dto d = new Dto();
        d.name = name;
        d.description = description;
        d.notes = notes;
        for (Map.Entry<BlockPos, BlockSpec> e : blocks.entrySet()) {
            Entry en = new Entry();
            en.x = e.getKey().getX();
            en.y = e.getKey().getY();
            en.z = e.getKey().getZ();
            en.block = e.getValue().toString();
            d.blocks.add(en);
        }
        try {
            Files.createDirectories(dir());
            Files.writeString(dir().resolve(name.replaceAll("[^A-Za-z0-9_\\-]", "_") + ".json"), GSON.toJson(d));
            return "Saved blueprint \"" + name + "\".";
        } catch (IOException e) {
            return "Could not save: " + e.getMessage();
        }
    }

    public static Blueprint load(String name) throws IOException {
        Dto d = GSON.fromJson(Files.readString(dir().resolve(name.replaceAll("[^A-Za-z0-9_\\-]", "_") + ".json")), Dto.class);
        Blueprint bp = new Blueprint(d.name == null ? name : d.name);
        bp.description = d.description == null ? "" : d.description;
        if (d.notes != null) {
            bp.notes.addAll(d.notes);
        }
        for (Entry e : d.blocks) {
            bp.put(e.x, e.y, e.z, e.block);
        }
        return bp;
    }

    public static List<String> saved() {
        List<String> out = new ArrayList<>();
        try (var s = Files.list(dir())) {
            s.map(f -> f.getFileName().toString()).filter(f -> f.endsWith(".json"))
                    .map(f -> f.substring(0, f.length() - 5)).sorted().forEach(out::add);
        } catch (IOException ignored) {
            // none saved yet
        }
        return out;
    }
}
