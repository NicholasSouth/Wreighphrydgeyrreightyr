package service;

import model.Product;
import util.ApiException;
import util.Db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** The product catalog (one row per barcode). */
public final class ProductService {
    private ProductService() {}

    private static final String SELECT =
            "SELECT product_id, barcode, product_name, brand, category FROM products WHERE user_id = ? ";

    private static Product row(ResultSet rs) throws SQLException {
        Product p = new Product();
        p.productId = rs.getInt("product_id");
        p.barcode = rs.getString("barcode");
        p.productName = rs.getString("product_name");
        p.brand = rs.getString("brand");
        p.category = rs.getString("category");
        return p;
    }

    /** The product with this barcode, or an ApiException 404 UNKNOWN_PRODUCT. */
    public static Product find(int userId, String barcode) throws SQLException, ApiException {
        DeviceService.requireFridge(userId);
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(SELECT + "AND barcode = ?")) {
            ps.setInt(1, userId);
            ps.setString(2, barcode.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return row(rs);
            }
        }
        throw new ApiException(404, "Unknown barcode", "UNKNOWN_PRODUCT");
    }

    public static List<Product> list(int userId) throws SQLException {
        List<Product> all = new ArrayList<>();
        if (!DeviceService.hasFridge(userId)) return all;   // no linked fridge: nothing is shown
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(SELECT + "ORDER BY product_name")) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) all.add(row(rs));
            }
        }
        return all;
    }

    /** Registers a new product. 409 if the barcode already exists. */
    public static void register(int userId, String barcode, String name, String brand, String category)
            throws SQLException, ApiException {
        DeviceService.requireFridge(userId);
        try (Connection c = Db.get()) {
            try (PreparedStatement ps = c.prepareStatement("SELECT 1 FROM products WHERE user_id = ? AND barcode = ?")) {
                ps.setInt(1, userId);
                ps.setString(2, barcode);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) throw new ApiException(409, "This barcode is already registered");
                }
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO products (user_id, barcode, product_name, brand, category) VALUES (?, ?, ?, ?, ?)")) {
                ps.setInt(1, userId);
                ps.setString(2, barcode);
                ps.setString(3, name);
                ps.setString(4, blankToNull(brand));
                ps.setString(5, blankToNull(category));
                ps.executeUpdate();
            }
        }
    }

    static String blankToNull(String s) {
        return s == null || s.isEmpty() ? null : s;
    }
}
