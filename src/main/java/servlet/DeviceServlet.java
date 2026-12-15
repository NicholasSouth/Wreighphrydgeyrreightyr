package servlet;

import com.google.gson.JsonObject;
import service.DeviceService;
import util.ApiException;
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
 * GET  /api/devices : the fridges linked to the logged-in account
 * POST /api/devices : {"productKey":"FR-....","name":"Kitchen fridge"} links a fridge to the account
 * DELETE /api/devices/{id} : unlinks a fridge from the account (its key becomes free again)
 */
@WebServlet("/api/devices/*")
public class DeviceServlet extends HttpServlet {
    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        try {
            Http.json(resp, 200, DeviceService.list(Auth.userId(req)));
        } catch (SQLException e) {
            Http.fail(resp, e);
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        JsonObject b = Http.body(req, resp);
        if (b == null) return;
        String key, name;
        try {
            key = DeviceService.normalize(Http.str(b, "productKey"));
            name = Http.str(b, "name");
            if (key == null) throw new IllegalArgumentException("That product key does not look right");
            if (name != null && name.length() > 60) throw new IllegalArgumentException("'name' is too long");
        } catch (IllegalArgumentException e) {
            Http.error(resp, 400, e.getMessage());
            return;
        }
        try (Connection c = Db.get()) {
            DeviceService.claim(c, Auth.userId(req), key, name);
            Http.json(resp, 201, Http.map("ok", true));
        } catch (SQLException | ApiException e) {
            Http.fail(resp, e);
        }
    }

    @Override
    protected void doDelete(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        long id = Http.pathId(req);
        if (id < 0) {
            Http.error(resp, 400, "Use DELETE /api/devices/{id}");
            return;
        }
        try {
            DeviceService.unlink(Auth.userId(req), id);
            Http.json(resp, 200, Http.map("ok", true));
        } catch (SQLException | ApiException e) {
            Http.fail(resp, e);
        }
    }
}
