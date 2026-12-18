package dev.nullclient.course;

import java.util.ArrayList;
import java.util.List;

/** A named parkour course: ordered checkpoints plus the best run recorded on it. */
public final class Course {
    public static final class Checkpoint {
        public int x;
        public int y;
        public int z;
        /** How close (horizontally, in blocks) counts as reaching it. */
        public double radius = 1.6;

        public Checkpoint() {
        }

        public Checkpoint(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    public String name = "course";
    public List<Checkpoint> points = new ArrayList<>();
    /** Best total time in ms, or -1. */
    public long bestMs = -1;
    /** Cumulative time at each checkpoint during the best run. */
    public long[] bestSplits = new long[0];
    public int runs;
}
