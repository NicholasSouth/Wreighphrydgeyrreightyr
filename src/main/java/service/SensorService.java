package service;

import model.FridgeStatus;
import model.History;
import model.HistoryPoint;
import model.SensorReading;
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

/** Sensor data from the ESP32: saving readings, current status, history for the chart. */
public final class SensorService {
    private SensorService() {}

    /**
     * Saves a reading and checks the alert rules.
     * The DS18B20 only measures -55..125 C. -127 means "disconnected", 85 is its power-on value,
     * so those are stored as "no temperature".
     *
     * @return true if the temperature was valid and stored
     */
    public static boolean saveReading(int userId, int devicePk, String deviceId, Double temperature, boolean doorOpen) throws SQLException {
        Double temp = temperature;
        if (temp != null && (temp.isNaN() || temp < -55 || temp > 125 || temp == 85.0)) {
            temp = null;
        }
        try (Connection c = Db.get()) {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO sensor_readings (user_id, device_pk, device_id, temperature, door_open) VALUES (?, ?, ?, ?, ?)")) {
                ps.setInt(1, userId);
                ps.setInt(2, devicePk);
                ps.setString(3, deviceId);
                if (temp == null) ps.setNull(4, Types.DECIMAL); else ps.setDouble(4, temp);
                ps.setBoolean(5, doorOpen);
                ps.executeUpdate();
            }
            AlertService.evaluateSensors(c, userId, devicePk);
        }
        return temp != null;
    }

    /** The newest readings, newest first. */
    public static List<SensorReading> recent(int userId, int limit) throws SQLException {
        if (!DeviceService.hasFridge(userId)) return new ArrayList<>();
        String sql = "SELECT TOP (?) reading_id, device_id, temperature, door_open, "
                + "CONVERT(varchar(19), recorded_at, 120) AS recorded_at "
                + "FROM sensor_readings WHERE user_id = ? ORDER BY reading_id DESC";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, limit);
            ps.setInt(2, userId);
            List<SensorReading> rows = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    SensorReading r = new SensorReading();
                    r.readingId = rs.getLong("reading_id");
                    r.deviceId = rs.getString("device_id");
                    Object t = rs.getObject("temperature");   // null when the probe failed
                    r.temperature = t == null ? null : ((Number) t).doubleValue();
                    r.doorOpen = rs.getBoolean("door_open");
                    r.recordedAt = rs.getString("recorded_at");
                    rows.add(r);
                }
            }
            return rows;
        }
    }

    /**
     * Which fridge the dashboard talks about. 'wanted' = the fridge the person picked (must be theirs, else 404);
     * null = the fridge that sent the newest reading. The result is null when there are no readings, or when
     * old readings have no fridge (see sql/fixes_per_device.sql): "device_pk IS NULL" then matches those.
     */
    static Integer resolveDevice(Connection c, int userId, Integer wanted) throws SQLException, ApiException {
        if (wanted != null) {
            try (PreparedStatement ps = c.prepareStatement("SELECT 1 FROM devices WHERE device_pk = ? AND user_id = ?")) {
                ps.setInt(1, wanted);
                ps.setInt(2, userId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new ApiException(404, "Fridge not found");
                }
            }
            return wanted;
        }
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT TOP 1 device_pk FROM sensor_readings WHERE user_id = ? "
              + "AND (device_pk IS NULL OR device_pk IN (SELECT device_pk FROM devices WHERE user_id = ?)) ORDER BY reading_id DESC")) {
            ps.setInt(1, userId);
            ps.setInt(2, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    int v = rs.getInt(1);
                    return rs.wasNull() ? null : Integer.valueOf(v);
                }
            }
        }
        return null;
    }

    /** The current state of one fridge (the one asked for, or the one that reported last). */
    public static FridgeStatus status(int userId, Integer deviceWanted) throws SQLException, ApiException {
        FridgeStatus out = new FridgeStatus();
        out.tempLimit = Config.TEMP_LIMIT_C;
        out.tempAlarmAfterSec = Config.TEMP_ALARM_AFTER_SEC;
        out.doorAlarmAfterSec = Config.DOOR_ALARM_AFTER_SEC;

        try (Connection c = Db.get()) {
            if (!DeviceService.hasFridge(c, userId)) {   // no linked fridge: show "no data" (the readings are kept)
                out.hasData = false;
                out.fridgeLinked = false;
                out.state = "NO_DATA";
                return out;
            }
            Integer devicePk = resolveDevice(c, userId, deviceWanted);
            String dev = AlertService.dev(devicePk);
            Double lastTemp = null;
            try (PreparedStatement ps = c.prepareStatement("SELECT TOP 1 temperature FROM sensor_readings "
                    + "WHERE user_id = ?" + dev + " AND temperature IS NOT NULL ORDER BY reading_id DESC")) {
                ps.setInt(1, userId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) lastTemp = rs.getDouble(1);
                }
            }

            String sql = "SELECT TOP 1 device_id, temperature, door_open, "
                    + "CONVERT(varchar(19), recorded_at, 120) AS recorded_at, "
                    + "DATEDIFF(SECOND, recorded_at, SYSDATETIME()) AS age "
                    + "FROM sensor_readings WHERE user_id = ?" + dev + " ORDER BY reading_id DESC";
            String deviceId, recordedAt;
            boolean sensorError, doorOpen;
            int age;
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setInt(1, userId);
                try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    out.hasData = false;
                    out.state = "NO_DATA";
                    return out;
                }
                deviceId = rs.getString("device_id");
                sensorError = rs.getObject("temperature") == null;
                doorOpen = rs.getBoolean("door_open");
                recordedAt = rs.getString("recorded_at");
                age = Math.max(0, rs.getInt("age"));
                }
            }
            boolean online = age <= Config.OFFLINE_AFTER_SEC;

            AlertService.Episode t = AlertService.tempEpisode(c, userId, devicePk);
            AlertService.Episode d = AlertService.doorEpisode(c, userId, devicePk);
            boolean tempAlarm = t != null && t.seconds >= Config.TEMP_ALARM_AFTER_SEC;
            boolean doorAlarm = d != null && d.seconds >= Config.DOOR_ALARM_AFTER_SEC;

            out.hasData = true;
            out.deviceId = deviceId;
            out.temperature = lastTemp;
            out.sensorError = sensorError;
            out.doorOpen = doorOpen;
            out.recordedAt = recordedAt;
            out.ageSeconds = age;
            out.online = online;
            out.tempHighSeconds = t == null ? 0 : t.seconds;
            out.doorOpenSeconds = d == null ? 0 : d.seconds;
            out.state = !online ? "OFFLINE"
                    : tempAlarm ? "TEMPERATURE_ALARM"
                    : doorAlarm ? "DOOR_ALARM"
                    : sensorError ? "SENSOR_ERROR"
                    : "OK";
            return out;
        }
    }

    /**
     * Temperature history of one fridge for the chart (the one asked for, or the one that reported last).
     * The readings are averaged into at most ~300 points so a 24 hour chart stays light.
     */
    public static History history(int userId, int hours, Integer deviceWanted) throws SQLException, ApiException {
        int bucketSec = Math.max(5, hours * 3600 / 300);

        History h = new History();
        h.hours = hours;
        h.limit = Config.TEMP_LIMIT_C;
        h.points = new ArrayList<>();
        try (Connection c = Db.get()) {
            if (!DeviceService.hasFridge(c, userId)) return h;   // no linked fridge: empty chart
            String dev = AlertService.dev(resolveDevice(c, userId, deviceWanted));

            // hours, userId, device and bucketSec are integers (never text from the browser), so they are safe to put in the SQL
            // DATEDIFF_BIG(SECOND, '1970-01-01', x) = seconds since 1970 (SQL Server's UNIX_TIMESTAMP);
            // bigint / int is whole-number division, so it works like FLOOR(... / bucketSec).
            String sql = "SELECT CONVERT(varchar(19), MIN(recorded_at), 120) AS t, "
                    + "ROUND(AVG(temperature), 2) AS temperature, MAX(CAST(door_open AS INT)) AS door_open "
                    + "FROM sensor_readings WHERE user_id = " + userId + dev + " AND recorded_at >= DATEADD(HOUR, -" + hours + ", SYSDATETIME()) "
                    + "GROUP BY DATEDIFF_BIG(SECOND, '19700101', recorded_at) / " + bucketSec + " "
                    + "ORDER BY MIN(recorded_at)";
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
                while (rs.next()) {
                    HistoryPoint p = new HistoryPoint();
                    p.t = rs.getString("t");
                    Object t = rs.getObject("temperature");   // null when no valid reading in this slot
                    p.temperature = t == null ? null : ((Number) t).doubleValue();
                    p.doorOpen = rs.getInt("door_open") == 1;
                    h.points.add(p);
                }
            }
        }
        return h;
    }
}
