package service;

import util.ApiException;
import util.Db;
import util.Http;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Product keys: which fridge belongs to which account. */
public final class DeviceService {
    private DeviceService() {}

    /** Owner.userId when the key does not exist. */
    public static final int UNKNOWN_KEY = -1;
    /** Owner.userId when the key exists but nobody has linked it to an account yet. */
    public static final int UNCLAIMED_KEY = -2;

    private static final Pattern KEY_FORMAT = Pattern.compile("[A-Z0-9-]{8,40}");

    /** Upper-cases and trims a key. Returns null when it does not look like a product key. */
    public static String normalize(String key) {
        if (key == null) return null;
        String k = key.trim().toUpperCase();
        return KEY_FORMAT.matcher(k).matches() ? k : null;
    }

    /** "FR-A1B2-C3D4-E5F6-0789" -> "FR-A1B2-****-0789" (the firmware prints the same mask). */
    public static String mask(String key) {
        if (key.length() <= 10) return "****";
        return key.substring(0, 7) + "-****-" + key.substring(key.length() - 4);
    }

    /** Who a product key belongs to: userId is the account, or UNKNOWN_KEY / UNCLAIMED_KEY. devicePk is the fridge. */
    public static final class Owner {
        public final int userId;
        public final int devicePk;
        Owner(int userId, int devicePk) { this.userId = userId; this.devicePk = devicePk; }
    }

    /** Used by the ESP32 endpoint: the account and the fridge that this key belongs to (and marks the fridge as seen). */
    public static Owner owner(Connection c, String key) throws SQLException {
        int userId, devicePk;
        try (PreparedStatement ps = c.prepareStatement("SELECT device_pk, user_id FROM devices WHERE product_key = ?")) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return new Owner(UNKNOWN_KEY, -1);
                devicePk = rs.getInt(1);
                userId = rs.getInt(2);
                if (rs.wasNull()) return new Owner(UNCLAIMED_KEY, devicePk);
            }
        }
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE devices SET last_seen_at = SYSDATETIME() WHERE product_key = ?")) {
            ps.setString(1, key);
            ps.executeUpdate();
        }
        return new Owner(userId, devicePk);
    }

    /** true when at least one fridge is linked to the account. With none, the account's data is hidden (not deleted). */
    public static boolean hasFridge(Connection c, int userId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT TOP 1 1 FROM devices WHERE user_id = ?")) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public static boolean hasFridge(int userId) throws SQLException {
        try (Connection c = Db.get()) {
            return hasFridge(c, userId);
        }
    }

    private static void checkOwned(Connection c, int userId, int devicePk) throws SQLException, ApiException {
        try (PreparedStatement ps = c.prepareStatement("SELECT 1 FROM devices WHERE device_pk = ? AND user_id = ?")) {
            ps.setInt(1, devicePk);
            ps.setInt(2, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new ApiException(404, "Fridge not found");
            }
        }
    }

    /** Which fridge to SHOW: the one asked for (must be the account's, else 404), or the account's first fridge; null = none linked. */
    public static Integer pickForRead(Connection c, int userId, Integer wanted) throws SQLException, ApiException {
        if (wanted != null) {
            checkOwned(c, userId, wanted);
            return wanted;
        }
        try (PreparedStatement ps = c.prepareStatement("SELECT TOP 1 device_pk FROM devices WHERE user_id = ? ORDER BY device_pk")) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Integer.valueOf(rs.getInt(1)) : null;
            }
        }
    }

    /** Which fridge to CHANGE: the one asked for, or the only one. 409 with no fridge, 400 CHOOSE_FRIDGE when there are several. */
    public static int pickForWrite(Connection c, int userId, Integer wanted) throws SQLException, ApiException {
        if (wanted != null) {
            checkOwned(c, userId, wanted);
            return wanted;
        }
        List<Integer> ids = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT TOP 2 device_pk FROM devices WHERE user_id = ? ORDER BY device_pk")) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) ids.add(rs.getInt(1));
            }
        }
        if (ids.isEmpty())
            throw new ApiException(409, "No fridge is linked to your account. Link one under My fridges first.", "NO_FRIDGE");
        if (ids.size() > 1)
            throw new ApiException(400, "Choose which fridge (send 'device').", "CHOOSE_FRIDGE");
        return ids.get(0);
    }

    /**
     * When an account links its FIRST fridge, the food, alerts and readings that no fridge owns yet
     * (old data, from before fridges had their own inventory) now belong to that fridge.
     */
    private static void adoptOldData(Connection c, int userId) throws SQLException {
        int count = 0, devicePk = -1;
        try (PreparedStatement ps = c.prepareStatement("SELECT device_pk FROM devices WHERE user_id = ?")) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) { count++; devicePk = rs.getInt(1); }
            }
        }
        if (count != 1) return;
        for (String table : new String[]{"inventory_batches", "alerts", "sensor_readings"}) {
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE " + table + " SET device_pk = ? WHERE user_id = ? AND device_pk IS NULL")) {
                ps.setInt(1, devicePk);
                ps.setInt(2, userId);
                ps.executeUpdate();
            }
        }
    }

    /** For actions that change data: 409 NO_FRIDGE when the account has no linked fridge. */
    public static void requireFridge(int userId) throws SQLException, ApiException {
        if (!hasFridge(userId))
            throw new ApiException(409, "No fridge is linked to your account. Link one under My fridges first.", "NO_FRIDGE");
    }

    /** Throws 404 if the key does not exist, 409 if it already belongs to an account. */
    public static void checkAvailable(Connection c, String key) throws SQLException, ApiException {
        try (PreparedStatement ps = c.prepareStatement("SELECT user_id FROM devices WHERE product_key = ?")) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new ApiException(404, "Unknown product key", "UNKNOWN_KEY");
                rs.getInt(1);
                if (!rs.wasNull()) throw new ApiException(409, "This product key is already linked to an account", "KEY_TAKEN");
            }
        }
    }

    /** Links a free key to an account. Only one account can ever own a key (the WHERE makes it atomic). */
    public static void claim(Connection c, int userId, String key, String name) throws SQLException, ApiException {
        int changed;
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE devices SET user_id = ?, claimed_at = SYSDATETIME(), device_name = COALESCE(?, device_name) "
              + "WHERE product_key = ? AND user_id IS NULL")) {
            ps.setInt(1, userId);
            ps.setString(2, name == null || name.isEmpty() ? null : name);
            ps.setString(3, key);
            changed = ps.executeUpdate();
        }
        if (changed == 0) checkAvailable(c, key);   // explains why: unknown (404) or taken (409)
        else adoptOldData(c, userId);
    }

    /**
     * Unlinks a fridge from the account: the key becomes free again (it can be linked to this or another account)
     * and the fridge is refused (403) until someone links it. The old readings stay in the account.
     */
    public static void unlink(int userId, long deviceId) throws SQLException, ApiException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "UPDATE devices SET user_id = NULL, claimed_at = NULL, device_name = NULL, last_seen_at = NULL "
              + "WHERE device_pk = ? AND user_id = ?")) {
            ps.setLong(1, deviceId);
            ps.setInt(2, userId);
            if (ps.executeUpdate() == 0) throw new ApiException(404, "Fridge not found");
        }
    }

    /** The fridges of one account (the key is masked). */
    public static List<Map<String, Object>> list(int userId) throws SQLException {
        String sql = "SELECT device_pk, product_key, device_name, CONVERT(varchar(19), last_seen_at, 120) AS last_seen, "
                + "DATEDIFF(SECOND, last_seen_at, SYSDATETIME()) AS age "
                + "FROM devices WHERE user_id = ? ORDER BY device_pk";
        List<Map<String, Object>> rows = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(Http.map(
                            "id", rs.getInt("device_pk"),
                            "key", mask(rs.getString("product_key")),
                            "name", rs.getString("device_name"),
                            "lastSeen", rs.getString("last_seen"),
                            "ageSeconds", rs.getObject("age")));
                }
            }
        }
        return rows;
    }
}
