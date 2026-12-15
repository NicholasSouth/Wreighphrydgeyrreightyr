package servlet;

import service.SummaryService;
import util.ApiException;
import util.Auth;
import util.Http;

import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.SQLException;

/** GET /api/summary[?device=ID] : the numbers shown in the dashboard tiles, for one fridge. */
@WebServlet("/api/summary")
public class SummaryServlet extends HttpServlet {
    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        try {
            Http.json(resp, 200, SummaryService.get(Auth.userId(req), Http.optIntParam(req, "device")));
        } catch (SQLException | ApiException e) {
            Http.fail(resp, e);
        }
    }
}
