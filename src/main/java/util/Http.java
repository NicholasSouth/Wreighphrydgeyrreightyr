package util;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Small helpers shared by all servlets (JSON in, JSON out). */
public final class Http {
    private Http() {}

    public static final Gson GSON = new GsonBuilder().serializeNulls().disableHtmlEscaping().create();

    // Output 
    public static void json(HttpServletResponse resp, int status, Object body) throws IOException {
        resp.setStatus(status);
        resp.setContentType("application/json");
        resp.setCharacterEncoding("UTF-8");
        resp.setHeader("Cache-Control", "no-store");
        resp.getWriter().write(GSON.toJson(body));
    }

    /** map("a", 1, "b", "x") builds {"a":1,"b":"x"} and keeps the order. */
    public static Map<String, Object> map(Object... keyValues) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            m.put((String) keyValues[i], keyValues[i + 1]);
        }
        return m;
    }

    public static void error(HttpServletResponse resp, int status, String message) throws IOException {
        json(resp, status, map("error", message));
    }

    /** Answers for any exception thrown by a service: ApiException -> its status, others -> 500. */
    public static void fail(HttpServletResponse resp, Exception e) throws IOException {
        if (e instanceof ApiException) {
            ApiException a = (ApiException) e;
            Map<String, Object> body = map("error", a.getMessage());
            if (a.getCode() != null) body.put("code", a.getCode());
            if (a.getExtra() != null) body.putAll(a.getExtra());
            json(resp, a.getStatus(), body);
        } else {
            e.printStackTrace(); // appears in the Eclipse Console / Tomcat log
            error(resp, 500, "Server error. Please try again.");   // details stay in the server log, not in the browser
        }
    }

    // Input 
    /** Reads the request body as a JSON object. Sends 400 and returns null if it is not one. */
    public static JsonObject body(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        req.setCharacterEncoding("UTF-8");
        try {
            JsonElement e = JsonParser.parseReader(req.getReader());
            if (e != null && e.isJsonObject()) {
                return e.getAsJsonObject();
            }
        } catch (JsonParseException ex) {
            // fall through to the 400 below
        }
        error(resp, 400, "Request body must be a JSON object");
        return null;
    }

    private static JsonPrimitive prim(JsonObject o, String key) {
        JsonElement e = o.get(key);
        if (e == null || e.isJsonNull()) return null;
        if (!e.isJsonPrimitive()) throw new IllegalArgumentException("'" + key + "' has the wrong type");
        return e.getAsJsonPrimitive();
    }

    /** Text value or null when missing. Throws IllegalArgumentException when invalid. */
    public static String str(JsonObject o, String key) {
        JsonPrimitive p = prim(o, key);
        return p == null ? null : p.getAsString().trim();
    }

    public static Integer integer(JsonObject o, String key) {
        JsonPrimitive p = prim(o, key);
        if (p == null) return null;
        try {
            return Integer.valueOf(p.getAsString().trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("'" + key + "' must be a whole number");
        }
    }

    public static Double dbl(JsonObject o, String key) {
        JsonPrimitive p = prim(o, key);
        if (p == null) return null;
        try {
            return Double.valueOf(p.getAsString().trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("'" + key + "' must be a number");
        }
    }

    public static Boolean bool(JsonObject o, String key) {
        JsonPrimitive p = prim(o, key);
        if (p == null) return null;
        String s = p.getAsString().trim();
        if (s.equalsIgnoreCase("true")) return Boolean.TRUE;
        if (s.equalsIgnoreCase("false")) return Boolean.FALSE;
        throw new IllegalArgumentException("'" + key + "' must be true or false");
    }

    /** Date in the form 2026-12-31. */
    public static LocalDate date(String value, String key) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException | NullPointerException e) {
            throw new IllegalArgumentException("'" + key + "' must be a date like 2026-12-31");
        }
    }

    /** For URLs like /api/inventory/12 : returns 12, or -1 when there is no valid number. */
    public static long pathId(HttpServletRequest req) {
        String p = req.getPathInfo();
        if (p == null) return -1;
        p = p.replaceAll("^/+|/+$", "");
        try {
            return Long.parseLong(p);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Optional whole-number parameter: null when it is missing or not a number. */
    public static Integer optIntParam(HttpServletRequest req, String name) {
        try {
            return Integer.valueOf(req.getParameter(name).trim());
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static int intParam(HttpServletRequest req, String name, int fallback, int min, int max) {
        try {
            int v = Integer.parseInt(req.getParameter(name));
            return Math.max(min, Math.min(max, v));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
