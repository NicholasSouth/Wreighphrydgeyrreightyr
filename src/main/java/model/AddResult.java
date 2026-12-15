package model;

/** Result of adding food. merged = it was added to an existing batch with the same expiration date. */
public class AddResult {
    public boolean ok = true;
    public int batchId;
    public boolean merged;
}
