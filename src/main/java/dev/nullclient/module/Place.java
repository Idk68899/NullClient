package dev.nullclient.module;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.function.Predicate;

/** Shared block placing for the building modules. */
public final class Place {
    private static final Direction[] ORDER = {Direction.DOWN, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.UP};

    private Place() {
    }

    public static boolean open(ClientLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return s.isAir() || s.canBeReplaced();
    }

    /** True if a block can be placed *against* this one without opening it (chests, doors, tables) or sinking. */
    private static boolean solidSupport(ClientLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (s.isAir() || s.canBeReplaced() || !s.getFluidState().isEmpty()) {
            return false;
        }
        return s.getMenuProvider(level, pos) == null && !(s.getBlock() instanceof EntityBlock);
    }

    /** A full, plain, non-falling block the hotbar can build with. */
    public static boolean buildable(ItemStack stack, boolean allowFalling) {
        if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem bi)) {
            return false;
        }
        if (bi.getBlock() instanceof EntityBlock || (!allowFalling && bi.getBlock() instanceof FallingBlock)) {
            return false;
        }
        return bi.getBlock().defaultBlockState().isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    /** First hotbar slot satisfying the test, preferring the currently held slot; -1 if none. */
    public static int hotbarSlot(LocalPlayer p, Predicate<ItemStack> ok) {
        Inventory inv = p.getInventory();
        if (ok.test(inv.getItem(inv.getSelectedSlot()))) {
            return inv.getSelectedSlot();
        }
        for (int i = 0; i < 9; i++) {
            if (ok.test(inv.getItem(i))) {
                return i;
            }
        }
        return -1;
    }

    /** A click that places against an existing neighbour of {@code target}, or null if nothing to attach to. */
    public static BlockHitResult clickFor(ClientLevel level, BlockPos target) {
        for (Direction d : ORDER) {
            BlockPos n = target.relative(d);
            if (solidSupport(level, n)) {
                Direction face = d.getOpposite();
                Vec3 hit = Vec3.atCenterOf(n).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
                return new BlockHitResult(hit, face, n, false);
            }
        }
        return null;
    }

    /**
     * Places the item in {@code slot} at {@code target}. With {@code airPlace} it clicks the empty cell itself when
     * there is nothing to attach to. Returns true if a placement was sent.
     */
    public static boolean place(Minecraft mc, LocalPlayer p, BlockPos target, int slot, boolean airPlace) {
        if (mc.gameMode == null || mc.level == null || slot < 0 || !open(mc.level, target)) {
            return false;
        }
        BlockHitResult hit = clickFor(mc.level, target);
        if (hit == null) {
            if (!airPlace) {
                return false;
            }
            hit = new BlockHitResult(Vec3.atCenterOf(target), Direction.UP, target, false);
        }
        Inventory inv = p.getInventory();
        int before = inv.getSelectedSlot();
        if (before != slot) {
            inv.setSelectedSlot(slot);
        }
        mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, hit);
        p.swing(InteractionHand.MAIN_HAND);
        if (before != slot) {
            inv.setSelectedSlot(before);
        }
        return true;
    }
}
