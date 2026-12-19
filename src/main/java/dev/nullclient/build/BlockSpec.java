package dev.nullclient.build;

import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** One block of a blueprint: a block id plus the few state properties that matter ("observer[facing=east]"). */
public record BlockSpec(String id, Map<String, String> props) {
    /** Only these properties are ever compared or placed; things like "powered" are runtime state. */
    private static final Set<String> RELEVANT = Set.of("facing", "axis", "half", "type");

    public static BlockSpec of(String text) {
        String s = text.trim().replace("minecraft:", "");
        Map<String, String> props = new LinkedHashMap<>();
        int b = s.indexOf('[');
        String id = b < 0 ? s : s.substring(0, b);
        if (b >= 0 && s.endsWith("]")) {
            for (String kv : s.substring(b + 1, s.length() - 1).split(",")) {
                String[] p = kv.split("=");
                if (p.length == 2) {
                    props.put(p[0].trim(), p[1].trim());
                }
            }
        }
        return new BlockSpec(id, props);
    }

    public boolean isAir() {
        return id.equals("air") || id.equals("cave_air");
    }

    public boolean isFluid() {
        return id.equals("water") || id.equals("lava");
    }

    public Direction facing() {
        String f = props.get("facing");
        return f == null ? null : Direction.byName(f);
    }

    /** Rotated {@code quarterTurns} times clockwise around the vertical axis. */
    public BlockSpec rotated(int quarterTurns) {
        int q = Math.floorMod(quarterTurns, 4);
        if (q == 0 || props.isEmpty()) {
            return this;
        }
        Map<String, String> out = new LinkedHashMap<>(props);
        Direction f = facing();
        if (f != null && f.getAxis().isHorizontal()) {
            for (int i = 0; i < q; i++) {
                f = f.getClockWise();
            }
            out.put("facing", f.getName());
        }
        String axis = out.get("axis");
        if (axis != null && q % 2 == 1) {
            out.put("axis", axis.equals("x") ? "z" : axis.equals("z") ? "x" : axis);
        }
        return new BlockSpec(id, out);
    }

    /** Mirrored left-right (across the Z axis, flipping X). */
    public BlockSpec mirrored() {
        Direction f = facing();
        if (f == null || props.isEmpty()) {
            return this;
        }
        Map<String, String> out = new LinkedHashMap<>(props);
        if (f == Direction.EAST) {
            out.put("facing", "west");
        } else if (f == Direction.WEST) {
            out.put("facing", "east");
        }
        return new BlockSpec(id, out);
    }

    public static String idOf(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
    }

    private static <T extends Comparable<T>> String valueName(BlockState s, Property<T> p) {
        return p.getName(s.getValue(p));
    }

    /** True if the world block is this block (and, for the relevant properties, in this state). */
    public boolean matches(BlockState s) {
        if (isAir()) {
            return s.isAir();
        }
        if (isFluid()) {
            return s.getFluidState().is(id.equals("water") ? FluidTags.WATER : FluidTags.LAVA);
        }
        if (!idOf(s).equals(id)) {
            return false;
        }
        for (Property<?> p : s.getProperties()) {
            String want = props.get(p.getName());
            if (want != null && RELEVANT.contains(p.getName()) && !valueName(s, p).equals(want)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public String toString() {
        if (props.isEmpty()) {
            return id;
        }
        StringBuilder sb = new StringBuilder(id).append('[');
        boolean first = true;
        for (Map.Entry<String, String> e : props.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            sb.append(e.getKey()).append('=').append(e.getValue());
            first = false;
        }
        return sb.append(']').toString();
    }
}
