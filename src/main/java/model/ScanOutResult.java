package model;

import java.util.ArrayList;
import java.util.List;

/** Result of removing food. */
public class ScanOutResult {
    public boolean ok = true;
    public String product;
    public int removed;
    public int remaining;           // left in the fridge for this product
    public List<Removal> details = new ArrayList<>();

    /** How many units were taken from one batch. */
    public static class Removal {
        public int batchId;
        public int removed;

        public Removal(int batchId, int removed) {
            this.batchId = batchId;
            this.removed = removed;
        }
    }
}
