package dev.nullclient.module.modules;

import dev.nullclient.gui.WorldOverlay;
import dev.nullclient.module.Module;
import dev.nullclient.module.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/**
 * Highlights one-block holes you can stand in: green if every wall is bedrock, yellow if bedrock or obsidian, and
 * (optionally) red for holes with some other block in a wall. Scans around you a few times a second.
 */
public final class HoleEsp extends Module {
    private record Hole(BlockPos pos, int kind) {
    }

    private final Setting radius = add(Setting.integer("radius", "Radius", 8, 3, 16));
    private final Setting unsafe = add(Setting.bool("unsafe", "Show unsafe holes", false));
    private final Setting vertical = add(Setting.integer("height", "Vertical range", 4, 1, 8));
    private final List<Hole> holes = new ArrayList<>();
    private int scanIn;

    public HoleEsp() {
        super("hole-esp", "HoleESP", Category.RENDER, "Marks safe one-block holes around you.");
    }

    @Override
    protected void onDisable() {
        holes.clear();
    }

    @Override
    public void tick(Minecraft mc, LocalPlayer p) {
        if (scanIn-- > 0) {
            return;
        }
        scanIn = 10;
        holes.clear();
        ClientLevel level = mc.level;
        BlockPos o = p.blockPosition();
        int r = radius.asInt();
        int v = vertical.asInt();
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dy = -v; dy <= v; dy++) {
                    mp.set(o.getX() + dx, o.getY() + dy, o.getZ() + dz);
                    if (!level.getBlockState(mp).isAir() || !level.getBlockState(mp.above()).isAir()) {
                        continue;
                    }
                    int kind = classify(level, mp.immutable());
                    if (kind >= 0 && (kind < 2 || unsafe.on())) {
                        holes.add(new Hole(mp.immutable(), kind));
                    }
                }
            }
        }
    }

    /** 0 bedrock, 1 bedrock/obsidian mix, 2 other solid, -1 not a hole. */
    private static int classify(ClientLevel level, BlockPos pos) {
        boolean allBedrock = true;
        boolean safe = true;
        for (Direction d : new Direction[]{Direction.DOWN, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
            BlockState s = level.getBlockState(pos.relative(d));
            if (s.isAir() || !s.getFluidState().isEmpty() || !s.isCollisionShapeFullBlock(level, pos.relative(d))) {
                return -1;
            }
            boolean bedrock = s.is(Blocks.BEDROCK);
            boolean obsidian = s.is(Blocks.OBSIDIAN) || s.is(Blocks.CRYING_OBSIDIAN);
            allBedrock &= bedrock;
            safe &= bedrock || obsidian;
        }
        return allBedrock ? 0 : safe ? 1 : 2;
    }

    @Override
    public void render(Minecraft mc, LocalPlayer p) {
        for (Hole h : holes) {
            int c = h.kind() == 0 ? 0xFF55FF77 : h.kind() == 1 ? 0xFFFFE23B : 0xFFFF4A4A;
            BlockPos b = h.pos();
            WorldOverlay.box(new AABB(b.getX() + 0.05, b.getY(), b.getZ() + 0.05, b.getX() + 0.95, b.getY() + 0.08, b.getZ() + 0.95), c);
        }
    }
}
