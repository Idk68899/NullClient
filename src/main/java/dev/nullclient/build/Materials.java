package dev.nullclient.build;

import net.minecraft.core.Direction;

import java.util.Set;

/** Block to item mapping and placement metadata. */
public final class Materials {
    private static final Set<String> ATTACHED = Set.of("sugar_cane", "redstone_wire", "redstone_torch", "torch", "lever",
            "stone_button", "repeater", "comparator", "rail", "powered_rail", "wheat", "carrots", "potatoes");
    private static final Set<String> MACHINES = Set.of("piston", "sticky_piston", "observer", "hopper", "dispenser",
            "dropper");
    /** Blocks whose facing is the opposite of the way the placer looks. */
    private static final Set<String> OPPOSITE_LOOK = Set.of("piston", "sticky_piston", "observer", "dispenser", "dropper",
            "repeater", "comparator");

    private Materials() {
    }

    public static String itemFor(BlockSpec s) {
        return switch (s.id()) {
            case "redstone_wire" -> "redstone";
            case "redstone_wall_torch" -> "redstone_torch";
            case "wall_torch" -> "torch";
            case "water" -> "water_bucket";
            case "lava" -> "lava_bucket";
            case "wheat" -> "wheat_seeds";
            case "carrots" -> "carrot";
            case "potatoes" -> "potato";
            default -> s.id();
        };
    }

    /** Order within one layer: 0 solids, 1 fluids, 2 machines, 3 things that attach on top of others. */
    public static int rank(BlockSpec s) {
        if (ATTACHED.contains(s.id())) {
            return 3;
        }
        if (MACHINES.contains(s.id())) {
            return 2;
        }
        return s.isFluid() ? 1 : 0;
    }

    public static boolean oppositeLook(BlockSpec s) {
        return OPPOSITE_LOOK.contains(s.id());
    }

    public static boolean isHopper(BlockSpec s) {
        return s.id().equals("hopper");
    }

    /** The way the placer must look so that {@code facing} comes out right for blocks that face away from the placer. */
    public static Direction lookFor(BlockSpec s) {
        Direction f = s.facing();
        return f == null ? null : f.getOpposite();
    }
}
