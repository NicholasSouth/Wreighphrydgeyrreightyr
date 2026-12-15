package model;

/** A product in the catalog (one barcode). Field names become the JSON keys. */
public class Product {
    public int productId;
    public String barcode;
    public String productName;
    public String brand;
    public String category;
}
