package service;

import model.AddResult;
import model.InventoryBatch;
import model.ScanOutResult;
import util.ApiException;
import util.Config;
import util.Db;
import util.Http;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Food inventory. One row in inventory_batches = one batch of a product with one expiration date.
 * Add and remove run in database transactions.
 */
public final class InventoryService {
    private InventoryService() {}

    public static final int MAX_QTY = 100000;

    private static final String SELECT =
            "SELECT b.batch_id, p.product_id, p.barcode, p.product_name, p.brand, p.category, "
          + "b.quantity, b.unit, CONVERT(varchar(10), b.expiration_date, 23) AS expiration_date, "
          + "DATEDIFF(DAY, CAST(SYSDATETIME() AS DATE), b.expiration_date) AS days_left, "
          + "CONVERT(varchar(16), b.added_at, 120) AS added_at "
          + "FROM inventory_batches b JOIN products p ON p.product_id = b.product_id ";

    private static InventoryBatch row(ResultSet rs) throws SQLException {
        InventoryBatch b = new InventoryBatch();
        b.batchId = rs.getInt("batch_id");
        b.productId = rs.getInt("product_id");
        b.barcode = rs.getString("barcode");
        b.productName = rs.getString("product_name");
        b.brand = rs.getString("brand");
        b.category = rs.getString("category");
        b.quantity = rs.getInt("quantity");
        b.unit = rs.getString("unit");
        b.expirationDate = rs.getString("expiration_date");
        b.daysLeft = rs.getInt("days_left");
        b.addedAt = rs.getString("added_at");
        b.status = b.quantity <= 0 ? "depleted"
                : b.daysLeft < 0 ? "expired"
                : b.daysLeft <= Config.EXPIRING_DAYS ? "expiring"
                : "good";
        return b;
    }

    // ------------------------------------------------------------ list
    /** Active batches (quantity > 0), or all batches including depleted ones, of ONE fridge. Optional barcode filter. */
    public static List<InventoryBatch> list(int userId, Integer deviceWanted, boolean all, String barcode)
            throws SQLException, ApiException {
        try (Connection c = Db.get()) {
            List<InventoryBatch> rows = new ArrayList<>();
            Integer devicePk = DeviceService.pickForRead(c, userId, deviceWanted);
            if (devicePk == null) return rows;   // no linked fridge: nothing is shown (the data is kept)

            StringBuilder sql = new StringBuilder(SELECT).append("WHERE b.user_id = ? AND b.device_pk = ? ")
                    .append(all ? "" : "AND b.quantity > 0 ");
            if (barcode != null) sql.append("AND p.barcode = ? ");
            sql.append("ORDER BY b.expiration_date, p.product_name, b.batch_id");
            try (PreparedStatement ps = c.prepareStatement(sql.toString())) {
                ps.setInt(1, userId);
                ps.setInt(2, devicePk);
                if (barcode != null) ps.setString(3, barcode.trim());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) rows.add(row(rs));
                }
            }
            return rows;
        }
    }

    // ------------------------------------------------------------ add food ("Scan IN")
    /**
     * Adds food to one fridge. A new barcode is registered as a product first (productName is then required;
     * the product catalog is shared by all fridges of the account).
     * Same product + same fridge + same expiration date + same unit are merged into the existing batch.
     */
    public static AddResult add(int userId, Integer deviceWanted, String barcode, String name, String brand, String category,
                                int quantity, String unit, LocalDate expiry) throws SQLException, ApiException {
        AddResult result = new AddResult();
        int productId;
        try (Connection c = Db.get()) {
            int devicePk = DeviceService.pickForWrite(c, userId, deviceWanted);
            c.setAutoCommit(false);
            try {
                // 1. find or create the product
                productId = findProductId(c, userId, barcode);
                if (productId < 0) {
                    if (name == null || name.isEmpty() || name.length() > 150) {
                        throw new ApiException(404,
                                "Unknown barcode. Send 'productName' to register this product.", "UNKNOWN_PRODUCT");
                    }
                    try (PreparedStatement ps = c.prepareStatement(
                            "INSERT INTO products (user_id, barcode, product_name, brand, category) VALUES (?, ?, ?, ?, ?)",
                            Statement.RETURN_GENERATED_KEYS)) {
                        ps.setInt(1, userId);
                        ps.setString(2, barcode);
                        ps.setString(3, name);
                        ps.setString(4, ProductService.blankToNull(brand));
                        ps.setString(5, ProductService.blankToNull(category));
                        ps.executeUpdate();
                        try (ResultSet keys = ps.getGeneratedKeys()) {
                            keys.next();
                            productId = keys.getInt(1);
                        }
                    }
                }

                // 2. same product + same fridge + same expiration date + same unit -> add to that batch
                int existing = -1;
                try (PreparedStatement ps = c.prepareStatement(
                        "SELECT TOP 1 batch_id FROM inventory_batches WITH (UPDLOCK, HOLDLOCK) "
                      + "WHERE product_id = ? AND device_pk = ? AND expiration_date = ? "
                      + "AND unit = ? ORDER BY batch_id")) {
                    ps.setInt(1, productId);
                    ps.setInt(2, devicePk);
                    ps.setDate(3, java.sql.Date.valueOf(expiry));
                    ps.setString(4, unit);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) existing = rs.getInt(1);
                    }
                }
                if (existing >= 0) {
                    try (PreparedStatement ps = c.prepareStatement(
                            "UPDATE inventory_batches SET quantity = quantity + ? WHERE batch_id = ?")) {
                        ps.setInt(1, quantity);
                        ps.setInt(2, existing);
                        ps.executeUpdate();
                    }
                    result.batchId = existing;
                    result.merged = true;
                } else {
                    try (PreparedStatement ps = c.prepareStatement(
                            "INSERT INTO inventory_batches (user_id, device_pk, product_id, quantity, unit, expiration_date) VALUES (?, ?, ?, ?, ?, ?)",
                            Statement.RETURN_GENERATED_KEYS)) {
                        ps.setInt(1, userId);
                        ps.setInt(2, devicePk);
                        ps.setInt(3, productId);
                        ps.setInt(4, quantity);
                        ps.setString(5, unit);
                        ps.setDate(6, java.sql.Date.valueOf(expiry));
                        ps.executeUpdate();
                        try (ResultSet keys = ps.getGeneratedKeys()) {
                            keys.next();
                            result.batchId = keys.getInt(1);
                        }
                    }
                }
                c.commit();
            } catch (SQLException | ApiException | RuntimeException e) {
                c.rollback();
                throw e;
            }
            c.setAutoCommit(true);
            AlertService.evaluateInventory(c);   // new food that is already expiring -> alert right away
        }
        return result;
    }

    private static int findProductId(Connection c, int userId, String barcode) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT product_id FROM products WHERE user_id = ? AND barcode = ?")) {
            ps.setInt(1, userId);
            ps.setString(2, barcode);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : -1;
            }
        }
    }

    // ------------------------------------------------------------ edit
    /**
     * Edits a batch and its product. Any argument that is null is left unchanged.
     * Only batches of fridges that are linked to the account can be edited.
     * (The name, brand and category belong to the shared product catalog: they change in every fridge.)
     */
    public static void update(int userId, long batchId, Integer quantity, String unit, LocalDate expiry,
                              String name, String brand, String category) throws SQLException, ApiException {
        try (Connection c = Db.get()) {
            c.setAutoCommit(false);
            int productId = -1, devicePk = -1;
            try {
                try (PreparedStatement ps = c.prepareStatement(
                        "SELECT product_id, device_pk FROM inventory_batches WITH (UPDLOCK, ROWLOCK) WHERE batch_id = ? AND user_id = ? "
                      + "AND device_pk IN (SELECT device_pk FROM devices WHERE user_id = ?)")) {
                    ps.setLong(1, batchId);
                    ps.setInt(2, userId);
                    ps.setInt(3, userId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) { productId = rs.getInt(1); devicePk = rs.getInt(2); }
                    }
                }
                if (productId < 0) throw new ApiException(404, "Batch not found");

                if (quantity != null) run(c, "UPDATE inventory_batches SET quantity = ? WHERE batch_id = ?", quantity, batchId);
                if (unit != null) run(c, "UPDATE inventory_batches SET unit = ? WHERE batch_id = ?", unit, batchId);
                if (expiry != null)
                    run(c, "UPDATE inventory_batches SET expiration_date = ? WHERE batch_id = ?", java.sql.Date.valueOf(expiry), batchId);
                if (name != null) run(c, "UPDATE products SET product_name = ? WHERE product_id = ?", name, productId);
                if (brand != null)
                    run(c, "UPDATE products SET brand = ? WHERE product_id = ?", ProductService.blankToNull(brand), productId);
                if (category != null)
                    run(c, "UPDATE products SET category = ? WHERE product_id = ?", ProductService.blankToNull(category), productId);
                c.commit();
            } catch (SQLException | ApiException | RuntimeException e) {
                c.rollback();
                throw e;
            }
            c.setAutoCommit(true);
            if (quantity != null && quantity == 0) AlertService.outOfStockIfNone(c, productId, devicePk);
            AlertService.evaluateInventory(c);
        }
    }

    private static void run(Connection c, String sql, Object a, Object b) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, a);
            ps.setObject(2, b);
            ps.executeUpdate();
        }
    }

    // ------------------------------------------------------------ delete
    public static void delete(int userId, long batchId) throws SQLException, ApiException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "DELETE FROM inventory_batches WHERE batch_id = ? AND user_id = ? "
              + "AND device_pk IN (SELECT device_pk FROM devices WHERE user_id = ?)")) {
            ps.setLong(1, batchId);
            ps.setInt(2, userId);
            ps.setInt(3, userId);
            if (ps.executeUpdate() == 0) throw new ApiException(404, "Batch not found");
        }
    }

    // ------------------------------------------------------------ remove food ("Scan OUT")
    /**
     * Removes food from one fridge. Without batchId it takes from the batch that expires first (FEFO: first expired,
     * first out). A batch that reaches 0 is kept as "depleted".
     *
     * @param all     true = remove everything of the product in this fridge (quantity is ignored)
     * @param batchId only take from this batch (may be null)
     */
    public static ScanOutResult scanOut(int userId, Integer deviceWanted, String barcode, int quantity, boolean all, Integer batchId)
            throws SQLException, ApiException {
        ScanOutResult result = new ScanOutResult();
        int productId = -1;
        try (Connection c = Db.get()) {
            int devicePk = DeviceService.pickForWrite(c, userId, deviceWanted);
            c.setAutoCommit(false);
            try {
                try (PreparedStatement ps = c.prepareStatement(
                        "SELECT product_id, product_name FROM products WHERE barcode = ? AND user_id = ?")) {
                    ps.setString(1, barcode);
                    ps.setInt(2, userId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            productId = rs.getInt(1);
                            result.product = rs.getString(2);
                        }
                    }
                }
                if (productId < 0) throw new ApiException(404, "Unknown barcode", "UNKNOWN_PRODUCT");

                // lock the batches of this fridge, earliest expiration date first (FEFO)
                String sql = "SELECT batch_id, quantity FROM inventory_batches WITH (UPDLOCK, ROWLOCK) "
                        + "WHERE product_id = ? AND device_pk = ? AND quantity > 0 "
                        + (batchId != null ? "AND batch_id = ? " : "")
                        + "ORDER BY expiration_date, batch_id";
                List<int[]> batches = new ArrayList<>();
                int total = 0;
                try (PreparedStatement ps = c.prepareStatement(sql)) {
                    ps.setInt(1, productId);
                    ps.setInt(2, devicePk);
                    if (batchId != null) ps.setInt(3, batchId);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            batches.add(new int[]{rs.getInt(1), rs.getInt(2)});
                            total += rs.getInt(2);
                        }
                    }
                }
                if (total == 0) throw new ApiException(409, result.product + " is not in the fridge", "NO_STOCK");
                if (!all && quantity > total) {
                    throw new ApiException(409, "Only " + total + " available", "NOT_ENOUGH",
                            Http.map("available", total));
                }

                int toRemove = all ? total : quantity;
                result.removed = toRemove;
                for (int[] batch : batches) {
                    if (toRemove == 0) break;
                    int take = Math.min(toRemove, batch[1]);
                    try (PreparedStatement ps = c.prepareStatement(
                            "UPDATE inventory_batches SET quantity = quantity - ? WHERE batch_id = ?")) {
                        ps.setInt(1, take);
                        ps.setInt(2, batch[0]);
                        ps.executeUpdate();
                    }
                    result.details.add(new ScanOutResult.Removal(batch[0], take));
                    toRemove -= take;
                }

                try (PreparedStatement ps = c.prepareStatement(
                        "SELECT COALESCE(SUM(quantity), 0) FROM inventory_batches WHERE product_id = ? AND device_pk = ?")) {
                    ps.setInt(1, productId);
                    ps.setInt(2, devicePk);
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        result.remaining = rs.getInt(1);
                    }
                }
                c.commit();
            } catch (SQLException | ApiException | RuntimeException e) {
                c.rollback();
                throw e;
            }
            c.setAutoCommit(true);
            if (result.remaining == 0) AlertService.outOfStockIfNone(c, productId, devicePk);
        }
        return result;
    }
}
