package service;

import model.Summary;
import util.ApiException;
import util.Config;
import util.Db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/** The numbers shown in the dashboard tiles. */
public final class SummaryService {
    private SummaryService() {}

    public static Summary get(int userId, Integer deviceWanted) throws SQLException, ApiException {
        String sql = "SELECT COUNT(*) AS batches, COALESCE(SUM(quantity), 0) AS units, "
                + "COALESCE(SUM(CASE WHEN expiration_date < CAST(SYSDATETIME() AS DATE) THEN 1 ELSE 0 END), 0) AS expired, "
                + "COALESCE(SUM(CASE WHEN expiration_date >= CAST(SYSDATETIME() AS DATE) "
                + "AND expiration_date <= DATEADD(DAY, ?, CAST(SYSDATETIME() AS DATE)) THEN 1 ELSE 0 END), 0) AS expiring "
                + "FROM inventory_batches WHERE quantity > 0 AND user_id = ? AND device_pk = ?";
        Summary s = new Summary();
        try (Connection c = Db.get()) {
            Integer devicePk = DeviceService.pickForRead(c, userId, deviceWanted);
            if (devicePk == null) return s;   // no linked fridge: all zeros
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setInt(1, Config.EXPIRING_DAYS);
                ps.setInt(2, userId);
                ps.setInt(3, devicePk);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    s.activeBatches = rs.getInt("batches");
                    s.totalUnits = rs.getInt("units");
                    s.expiredBatches = rs.getInt("expired");
                    s.expiringBatches = rs.getInt("expiring");
                }
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT COUNT(*) FROM alerts WHERE is_read = 0 AND user_id = ? AND device_pk = ?")) {
                ps.setInt(1, userId);
                ps.setInt(2, devicePk);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    s.unreadAlerts = rs.getInt(1);
                }
            }
        }
        return s;
    }
}
