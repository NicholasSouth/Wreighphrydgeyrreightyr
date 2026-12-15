package servlet;

import service.SensorService;
import util.ApiException;
import util.Auth;
import util.Http;

import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.SQLException;

/** GET /api/status[?device=ID] : the current state of one fridge (default: the one that reported last). */
@WebServlet("/api/status")
public class StatusServlet extends HttpServlet {
    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        try {
            Http.json(resp, 200, SensorService.status(Auth.userId(req), Http.optIntParam(req, "device")));
        } catch (SQLException | ApiException e) {
            Http.fail(resp, e);
        }
    }
}
