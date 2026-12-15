package model;

/** Food in the fridge: one product with one expiration date. */
public class InventoryBatch {
    public int batchId;
    public int productId;
    public String barcode;
    public String productName;
    public String brand;
    public String category;
    public int quantity;
    public String unit;
    public String expirationDate;   // yyyy-MM-dd
    public int daysLeft;            // negative = already expired
    public String addedAt;
    public String status;           // good, expiring, expired, depleted
}
