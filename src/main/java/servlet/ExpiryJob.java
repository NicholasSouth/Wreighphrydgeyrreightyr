package servlet;

import service.AlertService;
import util.Config;
import util.Db;

import javax.servlet.ServletContextEvent;
import javax.servlet.ServletContextListener;
import javax.servlet.annotation.WebListener;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Starts with the web application. Once a minute it checks the inventory for expiring/expired
 * food and creates alerts, and deletes very old sensor readings.
 */
@WebListener
public class ExpiryJob implements ServletContextListener {

    private ScheduledExecutorService scheduler;

    @Override
    public void contextInitialized(ServletContextEvent event) {
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "fridge-expiry-job");
            t.setDaemon(true);
            return t;
        });
        scheduler.scheduleWithFixedDelay(this::run, 5, 60, TimeUnit.SECONDS);
    }

    private void run() {
        try (Connection c = Db.get()) {
            AlertService.evaluateInventory(c);
            try (PreparedStatement ps = c.prepareStatement(
                    "DELETE FROM sensor_readings WHERE recorded_at < DATEADD(DAY, ?, SYSDATETIME())")) {
                ps.setInt(1, -Config.KEEP_READINGS_DAYS);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            // never let an exception stop the schedule
            System.err.println("[Fridge] expiry job failed: " + e.getMessage());
        }
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        if (scheduler != null) scheduler.shutdownNow();
    }
}
