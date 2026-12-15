package servlet;

import util.Auth;
import util.Http;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.annotation.WebFilter;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.io.IOException;

/**
 * Checks login and request types before routes run; device readings authenticate in their own servlet.
 */
@WebFilter("/*")
public class AuthFilter implements Filter {

	@Override
	public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
			throws IOException, ServletException {
		HttpServletRequest req = (HttpServletRequest) request;
		HttpServletResponse resp = (HttpServletResponse) response;

		// Decoded path without context name
		String path = req.getServletPath() + (req.getPathInfo() == null ? "" : req.getPathInfo());
		String method = req.getMethod();
		boolean isApi = path.startsWith("/api/");
		boolean readOnly = method.equals("GET") || method.equals("HEAD") || method.equals("OPTIONS");

		// Require JSON on non-read API calls to block cross-site form requests
		if (isApi && !readOnly) {
			String ct = req.getContentType();
			if (ct == null || !ct.toLowerCase().startsWith("application/json")) {
				Http.error(resp, 415, "Content-Type must be application/json");
				return;
			}
		}

		boolean open = path.equals("/login.jsp")
				|| path.equals("/wifi-setup.html")
				|| path.startsWith("/styles/")
				|| path.startsWith("/scripts/")
				|| path.startsWith("/api/auth/")
				|| (path.equals("/api/readings") && method.equals("POST"));

		if (!open) {
			HttpSession s = req.getSession(false);
			boolean loggedIn = s != null && s.getAttribute(Auth.SESSION_USER) != null;
			if (!loggedIn) {
				if (isApi) {
					Http.error(resp, 401, "Please log in");
				} else {
					resp.sendRedirect(req.getContextPath() + "/login.jsp");
				}
				return;
			}
		}
		resp.setHeader("X-Content-Type-Options", "nosniff");
		chain.doFilter(request, response);
	}
}