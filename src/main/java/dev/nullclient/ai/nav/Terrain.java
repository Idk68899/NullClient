package dev.nullclient.ai.nav;

/** Block-grid queries the pathfinder needs. {@link WorldView} implements it over a live level. */
public interface Terrain {
    /** The body (one block cell) can occupy this cell: no hard collision, no hazard, chunk loaded. */
    boolean bodyFree(int x, int y, int z);

    boolean isWater(int x, int y, int z);

    /** A full-height (or nearly: farmland, paths, soul sand) floor surface. */
    boolean isSolidTop(int x, int y, int z);

    /** Ladder, vine, scaffolding: the player can hang on and climb it. */
    boolean climbable(int x, int y, int z);

    /** A low floor inside the cell (slab, carpet, snow layer): standing on it puts the feet half a block up. */
    boolean lowFloor(int x, int y, int z);

    boolean canStand(int x, int y, int z);

    boolean nearHazard(int x, int y, int z);

    boolean touchesHazard(int x, int y, int z);

    /** 0 if the cell is already free, 1 if it must be dug (and is safe to), -1 if it cannot be cleared. */
    int digCost(int x, int y, int z);

    default boolean clearable(int x, int y, int z) {
        return digCost(x, y, z) >= 0;
    }
}
