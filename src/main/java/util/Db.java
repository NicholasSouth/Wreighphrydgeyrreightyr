package util;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/** Opens JDBC connections. Always use it in try-with-resources so the connection is closed. */
public final class Db {
    private Db() {}

    static {
        try {
            Class.forName(Config.DB_DRIVER);
        } catch (ClassNotFoundException e) {
            System.err.println("[Fridge] JDBC driver not found: " + Config.DB_DRIVER
                    + " (is the Microsoft SQL Server JDBC jar (mssql-jdbc) in WEB-INF/lib?)");
        }
    }

    public static Connection get() throws SQLException {
        return DriverManager.getConnection(Config.DB_URL, Config.DB_USER, Config.DB_PASS);
    }
}
