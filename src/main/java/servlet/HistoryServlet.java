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

/** GET /api/history?hours=1[&device=ID] : temperature history of one fridge for the chart. */
@WebServlet("/api/history")
public class HistoryServlet extends HttpServlet {
    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        try {
            Http.json(resp, 200, SensorService.history(Auth.userId(req), Http.intParam(req, "hours", 1, 1, 168), Http.optIntParam(req, "device")));
        } catch (SQLException | ApiException e) {
            Http.fail(resp, e);
        }
    }
}
