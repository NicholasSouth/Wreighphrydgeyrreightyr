package servlet;

import com.google.gson.JsonObject;
import service.DeviceService;
import service.SensorService;
import util.Auth;
import util.Db;
import util.Http;

import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * POST /api/readings  : the ESP32 sends {"productKey":"FR-...","deviceId":"fridge01","temperature":5.2,"doorOpen":false}
 *                       The product key decides which account receives the reading. No login is needed for this call.
 * GET  /api/readings  : (logged in) the last readings of your own fridge, handy to check that data is arriving
 */
@WebServlet("/api/readings")
public class ReadingServlet extends HttpServlet {
    private static final long serialVersionUID = 1L;

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        JsonObject b = Http.body(req, resp);
        if (b == null) return;

        String productKey, deviceId;
        Double temp;
        boolean door;
        try {
            productKey = DeviceService.normalize(Http.str(b, "productKey"));
            deviceId = Http.str(b, "deviceId");
            if (deviceId == null || deviceId.isEmpty()) deviceId = "fridge01";
            if (deviceId.length() > 50) throw new IllegalArgumentException("'deviceId' is too long");
            temp = Http.dbl(b, "temperature");           // may be missing when the probe failed
            Boolean d = Http.bool(b, "doorOpen");
            if (d == null) throw new IllegalArgumentException("'doorOpen' is required");
            door = d;
        } catch (IllegalArgumentException e) {
            Http.error(resp, 400, e.getMessage());
            return;
        }
        if (productKey == null) {
            Http.error(resp, 401, "A valid 'productKey' is required");
            return;
        }

        try (Connection c = Db.get()) {
            DeviceService.Owner owner = DeviceService.owner(c, productKey);
            int userId = owner.userId;
            if (userId == DeviceService.UNKNOWN_KEY) {
                Http.error(resp, 401, "Unknown product key");
                return;
            }
            if (userId == DeviceService.UNCLAIMED_KEY) {
                Http.error(resp, 403, "This product key is not linked to an account yet");
                return;
            }
            boolean accepted = SensorService.saveReading(userId, owner.devicePk, deviceId, temp, door);
            Http.json(resp, 201, Http.map("ok", true, "temperatureAccepted", accepted));
        } catch (SQLException e) {
            Http.fail(resp, e);
        }
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        try {
            Http.json(resp, 200, SensorService.recent(Auth.userId(req), Http.intParam(req, "limit", 20, 1, 500)));
        } catch (SQLException e) {
            Http.fail(resp, e);
        }
    }
}
