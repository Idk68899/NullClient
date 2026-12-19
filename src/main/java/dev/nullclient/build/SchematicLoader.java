package dev.nullclient.build;

import net.fabricmc.loader.api.FabricLoader;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;

/**
 * Reads Sponge schematics (.schem v2 and v3), Litematica (.litematic) and vanilla structure (.nbt) files, from the
 * schematics folder or straight from an https link, and turns them into a {@link Blueprint}. It has its own small NBT
 * reader so it does not depend on game internals. Air is skipped: the builder only places what the file contains.
 */
public final class SchematicLoader {
    private static final int MAX_BLOCKS = 400_000;
    private static final long MAX_BYTES = 40L * 1024 * 1024;
    private static final java.util.Set<String> RELEVANT = java.util.Set.of("facing", "axis", "half", "type");

    private SchematicLoader() {
    }

    public static Path folder() {
        return FabricLoader.getInstance().getConfigDir().resolve("nullclient").resolve("schematics");
    }

    public static List<String> files() {
        List<String> out = new ArrayList<>();
        try {
            Files.createDirectories(folder());
            try (Stream<Path> s = Files.list(folder())) {
                s.map(f -> f.getFileName().toString()).filter(SchematicLoader::supported).sorted().forEach(out::add);
            }
        } catch (IOException ignored) {
            // nothing to list
        }
        return out;
    }

    private static boolean supported(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".schem") || n.endsWith(".litematic") || n.endsWith(".nbt");
    }

    /** Loads a file name (from the schematics folder) or an https URL on a background thread and reports on the game thread. */
    public static void loadAsync(String source, Consumer<Blueprint> done, Consumer<String> failed) {
        Thread t = new Thread(() -> {
            try {
                Blueprint bp = load(source);
                net.minecraft.client.Minecraft.getInstance().execute(() -> done.accept(bp));
            } catch (Exception e) {
                String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                net.minecraft.client.Minecraft.getInstance().execute(() -> failed.accept(msg));
            }
        }, "NullClient-schematic");
        t.setDaemon(true);
        t.start();
    }

    public static Blueprint load(String source) throws IOException, InterruptedException {
        String s = source.trim();
        byte[] data;
        String name;
        if (s.startsWith("http://") || s.startsWith("https://")) {
            if (s.startsWith("http://")) {
                s = "https://" + s.substring(7);
            }
            URI uri = URI.create(s);
            HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
                    .connectTimeout(Duration.ofSeconds(15)).build();
            HttpResponse<InputStream> r = client.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(60))
                    .header("User-Agent", "NullClient-schematics").GET().build(), HttpResponse.BodyHandlers.ofInputStream());
            if (r.statusCode() != 200) {
                throw new IOException("the site answered HTTP " + r.statusCode() + ". It must be a direct link to the file, not a web page that needs a login or a click.");
            }
            try (InputStream in = r.body()) {
                data = in.readNBytes((int) MAX_BYTES + 1);
            }
            if (data.length > MAX_BYTES) {
                throw new IOException("file is larger than 40 MB");
            }
            String path = uri.getPath() == null ? "schematic" : uri.getPath();
            name = path.substring(path.lastIndexOf('/') + 1);
            if (data.length > 0 && data[0] == '<') {
                throw new IOException("that link is a web page, not a schematic file. Open the page, copy the real download link (it ends in .schem, .litematic or .nbt) and use that.");
            }
            try {
                Files.createDirectories(folder());
                if (supported(name)) {
                    Files.write(folder().resolve(name), data);
                }
            } catch (IOException ignored) {
                // caching is optional
            }
        } else {
            Path p = folder().resolve(s).normalize();
            if (!p.startsWith(folder()) || !Files.isRegularFile(p)) {
                throw new IOException("no file '" + s + "' in " + folder());
            }
            data = Files.readAllBytes(p);
            name = p.getFileName().toString();
        }
        Object root = Nbt.read(data);
        Blueprint bp = parse(root, name);
        if (bp.isEmpty()) {
            throw new IOException("the file has no blocks I can place");
        }
        return bp;
    }

    private static Blueprint parse(Object root, String fileName) throws IOException {
        String base = fileName.contains(".") ? fileName.substring(0, fileName.lastIndexOf('.')) : fileName;
        Blueprint bp = new Blueprint(base.replaceAll("[^A-Za-z0-9_\\-]", "_"));
        @SuppressWarnings("unchecked")
        Map<String, Object> r = (Map<String, Object>) root;
        if (r.containsKey("Regions")) {
            litematic(bp, r);
        } else if (r.containsKey("Schematic") || r.containsKey("BlockData") || r.containsKey("Palette") && r.containsKey("Width")) {
            @SuppressWarnings("unchecked")
            Map<String, Object> s = r.containsKey("Schematic") ? (Map<String, Object>) r.get("Schematic") : r;
            sponge(bp, s);
        } else if (r.containsKey("blocks") && r.containsKey("palette")) {
            structure(bp, r);
        } else {
            throw new IOException("unrecognised format (supported: .schem, .litematic, .nbt structures; the old .schematic format is not)");
        }
        normalise(bp);
        bp.description = bp.nonAirCount() + " blocks from " + fileName;
        return bp;
    }

    // ------------------------------------------------------------------ formats

    @SuppressWarnings("unchecked")
    private static void sponge(Blueprint bp, Map<String, Object> s) throws IOException {
        int w = ((Number) s.get("Width")).intValue();
        int h = ((Number) s.get("Height")).intValue();
        int l = ((Number) s.get("Length")).intValue();
        Map<String, Object> paletteMap;
        byte[] data;
        if (s.containsKey("Blocks")) {
            Map<String, Object> blocks = (Map<String, Object>) s.get("Blocks");
            paletteMap = (Map<String, Object>) blocks.get("Palette");
            data = (byte[]) blocks.get("Data");
        } else {
            paletteMap = (Map<String, Object>) s.get("Palette");
            data = (byte[]) s.get("BlockData");
        }
        if (paletteMap == null || data == null) {
            throw new IOException("the schematic has no palette or block data");
        }
        Map<Integer, String> palette = new HashMap<>();
        for (Map.Entry<String, Object> e : paletteMap.entrySet()) {
            palette.put(((Number) e.getValue()).intValue(), e.getKey());
        }
        if ((long) w * h * l > MAX_BLOCKS * 20L) {
            throw new IOException("schematic is too large (" + w + "x" + h + "x" + l + ")");
        }
        int i = 0;
        int index = 0;
        int placed = 0;
        while (i < data.length && index < w * h * l) {
            int value = 0;
            int shift = 0;
            int b;
            do {
                b = data[i++] & 0xFF;
                value |= (b & 0x7F) << shift;
                shift += 7;
            } while ((b & 0x80) != 0 && i < data.length);
            int x = index % w;
            int z = (index / w) % l;
            int y = index / (w * l);
            String state = palette.get(value);
            if (state != null && addState(bp, x, y, z, state)) {
                if (++placed > MAX_BLOCKS) {
                    throw new IOException("more than " + MAX_BLOCKS + " blocks; too large to build");
                }
            }
            index++;
        }
    }

    @SuppressWarnings("unchecked")
    private static void litematic(Blueprint bp, Map<String, Object> root) throws IOException {
        Map<String, Object> regions = (Map<String, Object>) root.get("Regions");
        int placed = 0;
        for (Object ro : regions.values()) {
            Map<String, Object> region = (Map<String, Object>) ro;
            Map<String, Object> pos = (Map<String, Object>) region.get("Position");
            Map<String, Object> size = (Map<String, Object>) region.get("Size");
            int sx = ((Number) size.get("x")).intValue();
            int sy = ((Number) size.get("y")).intValue();
            int sz = ((Number) size.get("z")).intValue();
            int ox = ((Number) pos.get("x")).intValue() + (sx < 0 ? sx + 1 : 0);
            int oy = ((Number) pos.get("y")).intValue() + (sy < 0 ? sy + 1 : 0);
            int oz = ((Number) pos.get("z")).intValue() + (sz < 0 ? sz + 1 : 0);
            sx = Math.abs(sx);
            sy = Math.abs(sy);
            sz = Math.abs(sz);
            List<Object> paletteList = (List<Object>) region.get("BlockStatePalette");
            long[] states = (long[]) region.get("BlockStates");
            List<String> palette = new ArrayList<>();
            for (Object po : paletteList) {
                Map<String, Object> entry = (Map<String, Object>) po;
                palette.add(stateString((String) entry.get("Name"), (Map<String, Object>) entry.get("Properties")));
            }
            int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(Math.max(1, palette.size() - 1)));
            long mask = (1L << bits) - 1;
            long total = (long) sx * sy * sz;
            if (total > MAX_BLOCKS * 20L) {
                throw new IOException("region is too large");
            }
            for (long i = 0; i < total; i++) {
                long bitIndex = i * bits;
                int startLong = (int) (bitIndex >>> 6);
                int startOffset = (int) (bitIndex & 63);
                int endLong = (int) (((i + 1) * bits - 1) >>> 6);
                long v;
                if (startLong == endLong) {
                    v = (states[startLong] >>> startOffset) & mask;
                } else {
                    int endOffset = 64 - startOffset;
                    v = ((states[startLong] >>> startOffset) | (states[endLong] << endOffset)) & mask;
                }
                int idx = (int) v;
                if (idx >= palette.size()) {
                    continue;
                }
                int x = (int) (i % sx);
                int z = (int) ((i / sx) % sz);
                int y = (int) (i / ((long) sx * sz));
                if (addState(bp, ox + x, oy + y, oz + z, palette.get(idx)) && ++placed > MAX_BLOCKS) {
                    throw new IOException("more than " + MAX_BLOCKS + " blocks; too large to build");
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void structure(Blueprint bp, Map<String, Object> r) throws IOException {
        List<Object> paletteList = (List<Object>) r.get("palette");
        List<String> palette = new ArrayList<>();
        for (Object po : paletteList) {
            Map<String, Object> entry = (Map<String, Object>) po;
            palette.add(stateString((String) entry.get("Name"), (Map<String, Object>) entry.get("Properties")));
        }
        int placed = 0;
        for (Object bo : (List<Object>) r.get("blocks")) {
            Map<String, Object> b = (Map<String, Object>) bo;
            int[] p = (int[]) b.get("pos") == null ? listToInts((List<Object>) b.get("pos")) : (int[]) b.get("pos");
            int state = ((Number) b.get("state")).intValue();
            if (state < palette.size() && addState(bp, p[0], p[1], p[2], palette.get(state)) && ++placed > MAX_BLOCKS) {
                throw new IOException("more than " + MAX_BLOCKS + " blocks; too large to build");
            }
        }
    }

    private static int[] listToInts(List<Object> l) {
        int[] out = new int[l.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = ((Number) l.get(i)).intValue();
        }
        return out;
    }

    // ------------------------------------------------------------------ helpers

    private static String stateString(String name, Map<String, Object> props) {
        StringBuilder sb = new StringBuilder(name == null ? "air" : name.replace("minecraft:", ""));
        if (props != null) {
            boolean first = true;
            for (Map.Entry<String, Object> e : props.entrySet()) {
                if (RELEVANT.contains(e.getKey())) {
                    sb.append(first ? '[' : ',').append(e.getKey()).append('=').append(e.getValue());
                    first = false;
                }
            }
            if (!first) {
                sb.append(']');
            }
        }
        return sb.toString();
    }

    /** Sponge palette keys look like "minecraft:observer[facing=east,powered=false]". */
    private static boolean addState(Blueprint bp, int x, int y, int z, String state) {
        String clean = state.replace("minecraft:", "");
        int b = clean.indexOf('[');
        String id = b < 0 ? clean : clean.substring(0, b);
        if (id.equals("air") || id.equals("cave_air") || id.equals("void_air") || id.equals("structure_void")) {
            return false;
        }
        String text = clean;
        if (b >= 0 && clean.endsWith("]")) {
            List<String> keep = new ArrayList<>();
            for (String kv : clean.substring(b + 1, clean.length() - 1).split(",")) {
                String key = kv.split("=")[0].trim();
                if (RELEVANT.contains(key)) {
                    keep.add(kv.trim());
                }
            }
            text = keep.isEmpty() ? id : id + "[" + String.join(",", keep) + "]";
        }
        bp.put(x, y, z, text);
        return true;
    }

    /** Shifts the blueprint so its minimum corner is (0,0,0). */
    private static void normalise(Blueprint bp) {
        net.minecraft.core.BlockPos mn = bp.min();
        if (mn.getX() == 0 && mn.getY() == 0 && mn.getZ() == 0) {
            return;
        }
        Map<net.minecraft.core.BlockPos, BlockSpec> copy = new LinkedHashMap<>(bp.blocks());
        bp.blocks().clear();
        for (Map.Entry<net.minecraft.core.BlockPos, BlockSpec> e : copy.entrySet()) {
            bp.blocks().put(e.getKey().offset(-mn.getX(), -mn.getY(), -mn.getZ()), e.getValue());
        }
    }

    // ------------------------------------------------------------------ NBT

    /** Minimal NBT reader: compounds become maps, lists become lists, arrays stay arrays, numbers become Numbers. */
    static final class Nbt {
        private Nbt() {
        }

        static Object read(byte[] data) throws IOException {
            InputStream raw = new ByteArrayInputStream(data);
            if (data.length > 2 && (data[0] & 0xFF) == 0x1F && (data[1] & 0xFF) == 0x8B) {
                raw = new GZIPInputStream(raw);
            }
            try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(raw))) {
                int type = in.readUnsignedByte();
                if (type != 10) {
                    throw new IOException("not an NBT file");
                }
                in.readUTF();
                return payload(in, 10, 0);
            }
        }

        private static Object payload(DataInputStream in, int type, int depth) throws IOException {
            if (depth > 64) {
                throw new IOException("NBT nested too deeply");
            }
            switch (type) {
                case 1:
                    return in.readByte();
                case 2:
                    return in.readShort();
                case 3:
                    return in.readInt();
                case 4:
                    return in.readLong();
                case 5:
                    return in.readFloat();
                case 6:
                    return in.readDouble();
                case 7: {
                    int n = in.readInt();
                    check(n);
                    byte[] a = new byte[n];
                    in.readFully(a);
                    return a;
                }
                case 8:
                    return in.readUTF();
                case 9: {
                    int t = in.readUnsignedByte();
                    int n = in.readInt();
                    check(n);
                    List<Object> list = new ArrayList<>(Math.min(n, 4096));
                    for (int i = 0; i < n; i++) {
                        list.add(payload(in, t, depth + 1));
                    }
                    return list;
                }
                case 10: {
                    Map<String, Object> map = new LinkedHashMap<>();
                    while (true) {
                        int t = in.readUnsignedByte();
                        if (t == 0) {
                            return map;
                        }
                        String key = in.readUTF();
                        map.put(key, payload(in, t, depth + 1));
                    }
                }
                case 11: {
                    int n = in.readInt();
                    check(n);
                    int[] a = new int[n];
                    for (int i = 0; i < n; i++) {
                        a[i] = in.readInt();
                    }
                    return a;
                }
                case 12: {
                    int n = in.readInt();
                    check(n);
                    long[] a = new long[n];
                    for (int i = 0; i < n; i++) {
                        a[i] = in.readLong();
                    }
                    return a;
                }
                default:
                    throw new IOException("unknown NBT tag " + type);
            }
        }

        private static void check(int n) throws IOException {
            if (n < 0 || n > 64_000_000) {
                throw new IOException("corrupt NBT array length");
            }
        }
    }
}
