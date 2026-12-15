package servlet;

import com.google.gson.JsonObject;
import service.AlertService;
import util.ApiException;
import util.Auth;
import util.Http;

import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.SQLException;

/**
 * GET /api/alerts: list fridge notifications, newest first
 * POST /api/alerts/read: mark one alert or all alerts for a fridge as read
 */
@WebServlet("/api/alerts/*")
public class AlertServlet extends HttpServlet {
	private static final long serialVersionUID = 1L;

	@Override
	protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
		try {
			boolean unreadOnly = "1".equals(req.getParameter("unread"));
			Http.json(resp, 200, AlertService.list(Auth.userId(req), Http.optIntParam(req, "device"), unreadOnly, Http.intParam(req, "limit", 50, 1, 500)));
		} catch (SQLException | ApiException e) {
			Http.fail(resp, e);
		}
	}

	@Override
	protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
		if (!"/read".equals(req.getPathInfo())) {
			Http.error(resp, 404, "Use POST /api/alerts/read");
			return;
		}
		JsonObject b = Http.body(req, resp);
		if (b == null) return;
		Integer id, device;
		try {
			device = Http.integer(b, "device");
			id = Http.integer(b, "id");
			Boolean all = Http.bool(b, "all");
			if (all != null && all) id = null;
			else if (id == null) throw new IllegalArgumentException("Send 'id' or 'all': true");
		} catch (IllegalArgumentException e) {
			Http.error(resp, 400, e.getMessage());
			return;
		}
		try {
			Http.json(resp, 200, Http.map("ok", true, "updated", AlertService.markRead(Auth.userId(req), device, id)));
		} catch (SQLException | ApiException e) {
			Http.fail(resp, e);
		}
	}
}