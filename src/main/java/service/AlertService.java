package service;

import model.Alert;
import util.ApiException;
import util.Config;
import util.Db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

/**
 * Alerts: the rules that create them, and listing / marking them as read.
 *
 * Every alert has a unique "alert_key" (for example DOOR:1234 where 1234 is the id of the first
 * reading of that "door open" episode), so the same problem raises ONE alert, not one every 5 seconds.
 *
 * All time maths is done by SQL Server (SYSDATETIME(), DATEDIFF) so Java and database time zones cannot disagree.
 */
public final class AlertService {
    private AlertService() {}

    /** A period in which a condition (high temperature / door open) has been continuously true. */
    static final class Episode {
        final long startReadingId;
        final int seconds;        // from first to latest reading of the episode
        final double latestTemp;  // only meaningful for temperature episodes

        Episode(long startReadingId, int seconds, double latestTemp) {
            this.startReadingId = startReadingId;
            this.seconds = seconds;
            this.latestTemp = latestTemp;
        }
    }

    // ------------------------------------------------------------------
    // Listing
    // ------------------------------------------------------------------

    /** The alerts of ONE fridge (the one asked for, or the account's first), newest first. */
    public static List<Alert> list(int userId, Integer deviceWanted, boolean unreadOnly, int limit)
            throws SQLException, ApiException {
        try (Connection c = Db.get()) {
            List<Alert> rows = new ArrayList<>();
            Integer devicePk = DeviceService.pickForRead(c, userId, deviceWanted);
            if (devicePk == null) return rows;   // no linked fridge: nothing is shown (alerts are kept)
            String sql = "SELECT TOP (?) alert_id, alert_type, message, "
                    + "CONVERT(varchar(19), created_at, 120) AS created_at, is_read FROM alerts WHERE user_id = ? AND device_pk = ? "
                    + (unreadOnly ? "AND is_read = 0 " : "")
                    + "ORDER BY alert_id DESC";
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setInt(1, limit);
                ps.setInt(2, userId);
                ps.setInt(3, devicePk);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        Alert a2 = new Alert();
                        a2.alertId = rs.getInt("alert_id");
                        a2.type = rs.getString("alert_type");
                        a2.message = rs.getString("message");
                        a2.createdAt = rs.getString("created_at");
                        a2.isRead = rs.getBoolean("is_read");
                        rows.add(a2);
                    }
                }
            }
            return rows;
        }
    }

    /** Marks one alert (id) or all alerts of the fridge (id == null) as read. Returns how many rows changed. */
    public static int markRead(int userId, Integer deviceWanted, Integer id) throws SQLException, ApiException {
        try (Connection c = Db.get()) {
            Integer devicePk = DeviceService.pickForRead(c, userId, deviceWanted);
            if (devicePk == null) return 0;
            String sql = id == null ? "UPDATE alerts SET is_read = 1 WHERE user_id = ? AND device_pk = ? AND is_read = 0"
                                    : "UPDATE alerts SET is_read = 1 WHERE user_id = ? AND device_pk = ? AND alert_id = ?";
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setInt(1, userId);
                ps.setInt(2, devicePk);
                if (id != null) ps.setInt(3, id);
                return ps.executeUpdate();
            }
        }
    }

    // ------------------------------------------------------------------
    // Sensor rules (called after every reading from the ESP32)
    // ------------------------------------------------------------------

    /** Temperature has been above the limit continuously, or null if it is normal. */
    /** " AND device_pk = 7" (or "IS NULL" for readings with no fridge): keeps one fridge's episode apart from the others. An int, so safe in SQL. */
    static String dev(Integer devicePk) {
        return devicePk == null ? " AND device_pk IS NULL" : " AND device_pk = " + devicePk;
    }

    static Episode tempEpisode(Connection c, int userId, Integer devicePk) throws SQLException {
        Double latest = null;
        try (PreparedStatement ps = c.prepareStatement("SELECT TOP 1 temperature FROM sensor_readings "
                + "WHERE user_id = ?" + dev(devicePk) + " AND temperature IS NOT NULL ORDER BY reading_id DESC")) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) latest = rs.getDouble(1);
            }
        }
        if (latest == null || latest <= Config.TEMP_LIMIT_C) return null;

        String sql = "SELECT MIN(reading_id), DATEDIFF(SECOND, MIN(recorded_at), MAX(recorded_at)) "
                + "FROM sensor_readings WHERE user_id = ?" + dev(devicePk) + " AND temperature > ? AND reading_id > "
                + "(SELECT COALESCE(MAX(reading_id), 0) FROM sensor_readings "
                + " WHERE user_id = ?" + dev(devicePk) + " AND temperature IS NOT NULL AND temperature <= ?)";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ps.setDouble(2, Config.TEMP_LIMIT_C);
            ps.setInt(3, userId);
            ps.setDouble(4, Config.TEMP_LIMIT_C);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && rs.getLong(1) > 0) {
                    return new Episode(rs.getLong(1), rs.getInt(2), latest);
                }
            }
        }
        return null;
    }

    /** The door has been open continuously, or null if it is closed. */
    static Episode doorEpisode(Connection c, int userId, Integer devicePk) throws SQLException {
        boolean open = false;
        try (PreparedStatement ps = c.prepareStatement("SELECT TOP 1 door_open FROM sensor_readings "
                + "WHERE user_id = ?" + dev(devicePk) + " ORDER BY reading_id DESC")) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) open = rs.getBoolean(1);
            }
        }
        if (!open) return null;

        String sql = "SELECT MIN(reading_id), DATEDIFF(SECOND, MIN(recorded_at), MAX(recorded_at)) "
                + "FROM sensor_readings WHERE user_id = ?" + dev(devicePk) + " AND reading_id > "
                + "(SELECT COALESCE(MAX(reading_id), 0) FROM sensor_readings WHERE user_id = ?" + dev(devicePk) + " AND door_open = 0)";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ps.setInt(2, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && rs.getLong(1) > 0) {
                    return new Episode(rs.getLong(1), rs.getInt(2), 0);
                }
            }
        }
        return null;
    }

    public static void evaluateSensors(Connection c, int userId, int devicePk) throws SQLException {
        Episode t = tempEpisode(c, userId, devicePk);
        if (t != null && t.seconds >= Config.TEMP_ALARM_AFTER_SEC) {
            insertAlert(c, userId, devicePk, "TEMPERATURE",
                    String.format("Temperature above %.1f °C for %d s (now %.1f °C)",
                            Config.TEMP_LIMIT_C, t.seconds, t.latestTemp),
                    "TEMPERATURE:" + t.startReadingId);
        }
        Episode d = doorEpisode(c, userId, devicePk);
        if (d != null && d.seconds >= Config.DOOR_ALARM_AFTER_SEC) {
            insertAlert(c, userId, devicePk, "DOOR",
                    "Door has been open for " + d.seconds + " s",
                    "DOOR:" + d.startReadingId);
        }
    }

    // ------------------------------------------------------------------
    // Inventory rules (called by the scheduled job and after every inventory change)
    // ------------------------------------------------------------------

    /** Checks the food of ALL accounts and fridges (each alert is created for the owner of the batch, with its fridge). */
    public static void evaluateInventory(Connection c) throws SQLException {
        String base = "SELECT b.batch_id, b.user_id, b.device_pk, p.product_name, b.quantity, b.unit, "
                + "CONVERT(varchar(10), b.expiration_date, 23) AS d, "
                + "DATEDIFF(DAY, CAST(SYSDATETIME() AS DATE), b.expiration_date) AS days_left "
                + "FROM inventory_batches b JOIN products p ON p.product_id = b.product_id "
                + "WHERE b.quantity > 0 AND ";

        // Read the rows first, then insert the alerts (SQL Server: do not run a second
        // statement on the same connection while a result set is still being read).
        List<Object[]> expired = new ArrayList<>();   // {message, key, userId, devicePk or null}
        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(base + "b.expiration_date < CAST(SYSDATETIME() AS DATE)")) {
            while (rs.next()) {
                int dp = rs.getInt("device_pk");
                Integer devicePk = rs.wasNull() ? null : Integer.valueOf(dp);
                expired.add(new Object[]{
                        rs.getString("product_name") + " (" + rs.getInt("quantity") + " "
                                + rs.getString("unit") + ") expired on " + rs.getString("d"),
                        "EXPIRED:" + rs.getInt("batch_id") + ":" + rs.getString("d"),
                        rs.getInt("user_id"), devicePk});
            }
        }
        for (Object[] a : expired) insertAlert(c, (Integer) a[2], (Integer) a[3], "EXPIRED", (String) a[0], (String) a[1]);

        String soon = base + "b.expiration_date >= CAST(SYSDATETIME() AS DATE) "
                + "AND b.expiration_date <= DATEADD(DAY, ?, CAST(SYSDATETIME() AS DATE))";
        List<Object[]> expiring = new ArrayList<>();  // {message, key, userId, devicePk or null}
        try (PreparedStatement ps = c.prepareStatement(soon)) {
            ps.setInt(1, Config.EXPIRING_DAYS);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int days = rs.getInt("days_left");
                    int dp = rs.getInt("device_pk");
                    Integer devicePk = rs.wasNull() ? null : Integer.valueOf(dp);
                    expiring.add(new Object[]{
                            rs.getString("product_name") + " (" + rs.getInt("quantity") + " "
                                    + rs.getString("unit") + ") expires "
                                    + (days == 0 ? "today" : "in " + days + (days == 1 ? " day" : " days"))
                                    + " (" + rs.getString("d") + ")",
                            "EXPIRING:" + rs.getInt("batch_id") + ":" + rs.getString("d"),
                            rs.getInt("user_id"), devicePk});
                }
            }
        }
        for (Object[] a : expiring) insertAlert(c, (Integer) a[2], (Integer) a[3], "EXPIRING", (String) a[0], (String) a[1]);
    }

    /** Alert when a product has no active batch left in this fridge. */
    public static void outOfStockIfNone(Connection c, int productId, int devicePk) throws SQLException {
        String sql = "SELECT p.user_id, p.product_name, "
                + "(SELECT COALESCE(SUM(quantity), 0) FROM inventory_batches WHERE product_id = p.product_id AND device_pk = ?) AS total "
                + "FROM products p WHERE p.product_id = ?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, devicePk);
            ps.setInt(2, productId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && rs.getInt("total") == 0) {
                    insertAlert(c, rs.getInt("user_id"), devicePk, "OUT_OF_STOCK", rs.getString("product_name") + " is out of stock", null);
                }
            }
        }
    }

    // ------------------------------------------------------------------

    /**
     * Inserts an alert of one fridge (devicePk may be null for old unassigned data). A repeated (same key) alert is silently ignored.
     * (SQL Server has no INSERT IGNORE, so the insert is guarded with NOT EXISTS. A NULL key is never
     * "equal" to anything, so alerts without a key are always inserted.)
     */
    static boolean insertAlert(Connection c, int userId, Integer devicePk, String type, String message, String key) throws SQLException {
        if (userId <= 0) return false;   // old rows that no account owns (see the migration step) get no alerts
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO alerts (user_id, device_pk, alert_type, message, alert_key) "
              + "SELECT ?, ?, ?, ?, ? WHERE NOT EXISTS (SELECT 1 FROM alerts WHERE alert_key = ?)")) {
            ps.setInt(1, userId);
            if (devicePk == null) ps.setNull(2, Types.INTEGER); else ps.setInt(2, devicePk);
            ps.setString(3, type);
            ps.setString(4, message.length() > 255 ? message.substring(0, 255) : message);
            ps.setString(5, key);
            ps.setString(6, key);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            // 2601 / 2627 = unique key violated: another request inserted the same alert at the same moment
            if (e.getErrorCode() == 2601 || e.getErrorCode() == 2627) return false;
            throw e;
        }
    }
}
