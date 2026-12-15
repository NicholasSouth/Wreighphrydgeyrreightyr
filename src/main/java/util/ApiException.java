package util;

import java.util.Map;

/**
 * Thrown by the service layer when a request cannot be done (unknown barcode, not enough stock...).
 * It carries the HTTP status that the servlet should answer with.
 */
public class ApiException extends Exception {
    private static final long serialVersionUID = 1L;

    private final int status;
    private final String code;
    private final transient Map<String, Object> extra;

    public ApiException(int status, String message) {
        this(status, message, null, null);
    }

    public ApiException(int status, String message, String code) {
        this(status, message, code, null);
    }

    public ApiException(int status, String message, String code, Map<String, Object> extra) {
        super(message);
        this.status = status;
        this.code = code;
        this.extra = extra;
    }

    public int getStatus() { return status; }
    public String getCode() { return code; }
    public Map<String, Object> getExtra() { return extra; }
}
