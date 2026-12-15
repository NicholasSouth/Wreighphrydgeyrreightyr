package servlet;

import com.google.gson.JsonObject;
import service.AuthService;
import util.ApiException;
import util.Auth;
import util.Http;
import util.RateLimiter;

import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.io.IOException;
import java.sql.SQLException;

/**
 * POST /api/auth/register  {"email","password","productKey"(optional)}  -> sends a 6-digit code by email
 * POST /api/auth/verify    {"email","code"}                              -> verifies the email and logs in
 * POST /api/auth/resend    {"email"}                                     -> sends a new code
 * POST /api/auth/login     {"email","password"}
 * POST /api/auth/logout
 * GET  /api/auth/me                                                      -> {"email":...} or 401
 */
@WebServlet("/api/auth/*")
public class AuthServlet extends HttpServlet {
    private static final long serialVersionUID = 1L;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        HttpSession s = req.getSession(false);
        if ("/me".equals(req.getPathInfo()) && s != null && s.getAttribute(Auth.SESSION_USER) != null) {
            Http.json(resp, 200, Http.map("email", s.getAttribute(Auth.SESSION_EMAIL)));
        } else {
            Http.error(resp, 401, "Not logged in");
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String action = req.getPathInfo() == null ? "" : req.getPathInfo();

        if (action.equals("/logout")) {
            HttpSession s = req.getSession(false);
            if (s != null) s.invalidate();
            Http.json(resp, 200, Http.map("ok", true));
            return;
        }

        JsonObject b = Http.body(req, resp);
        if (b == null) return;
        String email, password, code, productKey, currentPassword, newPassword;
        try {
            email = Http.str(b, "email");
            password = Http.str(b, "password");
            code = Http.str(b, "code");
            productKey = Http.str(b, "productKey");
            currentPassword = Http.str(b, "currentPassword");
            newPassword = Http.str(b, "newPassword");
        } catch (IllegalArgumentException e) {
            Http.error(resp, 400, e.getMessage());
            return;
        }

        if (!RateLimiter.allowAuth(action, req.getRemoteAddr(), email)) {
            try {
                Http.fail(resp, new ApiException(429, "Too many requests. Please wait a few minutes and try again.", "RATE_LIMITED"));
            } catch (IOException e) { /* client went away */ }
            return;
        }

        try {
            switch (action) {
                case "/register":
                    AuthService.register(email, password, productKey);
                    Http.json(resp, 200, Http.map("ok", true, "next", "verify"));
                    break;
                case "/resend":
                    AuthService.resend(email);
                    Http.json(resp, 200, Http.map("ok", true));
                    break;
                case "/verify": {
                    AuthService.Verified v = AuthService.verify(email, code);
                    startSession(req, v.userId, v.email);
                    Http.json(resp, 200, Http.map("ok", true, "deviceLinked", v.deviceLinked));
                    break;
                }
                case "/login": {
                    int userId = AuthService.login(email, password);
                    startSession(req, userId, email.trim().toLowerCase());
                    Http.json(resp, 200, Http.map("ok", true));
                    break;
                }
                case "/forgot":
                    AuthService.requestReset(email);
                    Http.json(resp, 200, Http.map("ok", true));   // always the same answer
                    break;
                case "/reset":
                    AuthService.resetPassword(email, code, newPassword);
                    Http.json(resp, 200, Http.map("ok", true));
                    break;
                case "/change-password": {
                    HttpSession s = req.getSession(false);   // /api/auth/* is open in AuthFilter, so check the login here
                    if (s == null || !(s.getAttribute(Auth.SESSION_USER) instanceof Integer)) {
                        Http.error(resp, 401, "Please log in");
                        break;
                    }
                    AuthService.changePassword((Integer) s.getAttribute(Auth.SESSION_USER), currentPassword, newPassword);
                    Http.json(resp, 200, Http.map("ok", true));
                    break;
                }
                default:
                    Http.error(resp, 404, "Unknown action");
            }
        } catch (SQLException | ApiException e) {
            Http.fail(resp, e);
        }
    }

    /** A brand-new session on every login (so an old session id cannot be reused by someone else). */
    private static void startSession(HttpServletRequest req, int userId, String email) {
        HttpSession old = req.getSession(false);
        if (old != null) old.invalidate();
        HttpSession s = req.getSession(true);
        s.setAttribute(Auth.SESSION_USER, userId);
        s.setAttribute(Auth.SESSION_EMAIL, email);
        s.setMaxInactiveInterval(8 * 60 * 60);   // logged out after 8 hours without activity
    }
}
