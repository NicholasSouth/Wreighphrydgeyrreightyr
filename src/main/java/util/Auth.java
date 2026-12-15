package util;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;

/** Who is logged in. AuthFilter makes sure nobody reaches a servlet without a login. */
public final class Auth {
    private Auth() {}

    public static final String SESSION_USER = "userId";
    public static final String SESSION_EMAIL = "email";

    /** The id of the logged-in user. */
    public static int userId(HttpServletRequest req) {
        HttpSession s = req.getSession(false);
        Object v = s == null ? null : s.getAttribute(SESSION_USER);
        if (v instanceof Integer) return (Integer) v;
        throw new IllegalStateException("Not logged in (is AuthFilter active?)");
    }
}
