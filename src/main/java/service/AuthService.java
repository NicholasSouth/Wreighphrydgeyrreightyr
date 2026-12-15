package service;

import util.ApiException;
import util.Config;
import util.Crypto;
import util.Db;
import util.Mailer;

import javax.mail.MessagingException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.regex.Pattern;

/** Accounts: register, email verification, login. All time maths is done by SQL Server (SYSDATETIME). */
public final class AuthService {
    private AuthService() {}

    private static final Pattern EMAIL = Pattern.compile("^[a-z0-9._%+-]+@[a-z0-9-]+(\\.[a-z0-9-]+)*\\.[a-z]{2,}$");

    /** What a successful verification returns. */
    public static final class Verified {
        public final int userId;
        public final String email;
        public final boolean deviceLinked;   // true when the product key typed at registration is now linked
        Verified(int userId, String email, boolean deviceLinked) {
            this.userId = userId; this.email = email; this.deviceLinked = deviceLinked;
        }
    }

    /** Lower-cases and checks an email address. */
    public static String cleanEmail(String email) throws ApiException {
        String e = email == null ? "" : email.trim().toLowerCase();
        if (e.length() > 254 || !EMAIL.matcher(e).matches()) throw new ApiException(400, "Enter a valid email address");
        return e;
    }

    // ------------------------------------------------------------------ register
    public static void register(String email, String password, String productKey) throws SQLException, ApiException {
        email = cleanEmail(email);
        checkNewPassword(password);
        String key = null;
        if (productKey != null && !productKey.trim().isEmpty()) {
            key = DeviceService.normalize(productKey);
            if (key == null) throw new ApiException(400, "That product key does not look right");
        }

        try (Connection c = Db.get()) {
            if (key != null) DeviceService.checkAvailable(c, key);

            Integer userId = null;
            boolean verified = false, pending = false;
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT user_id, email_verified, "
                  + "CASE WHEN verify_expires IS NOT NULL AND verify_expires > SYSDATETIME() THEN 1 ELSE 0 END AS pending "
                  + "FROM users WHERE email = ?")) {
                ps.setString(1, email);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) { userId = rs.getInt(1); verified = rs.getBoolean(2); pending = rs.getInt(3) == 1; }
                }
            }
            if (verified) throw new ApiException(409, "This email is already registered. Please log in.", "EMAIL_TAKEN");
            // Someone is already verifying this address with a code that still works. Keep their password (a stranger
            // must not be able to swap it), send no second email, and let the page go to the code step.
            if (userId != null && pending)
                throw new ApiException(409, "A code was already sent to this email.", "PENDING_VERIFICATION");

            if (userId == null) {
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO users (email, password_hash, pending_key) VALUES (?, ?, ?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, email);
                    ps.setString(2, Crypto.hash(password));
                    ps.setString(3, key);
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) { keys.next(); userId = keys.getInt(1); }
                } catch (SQLException e) {
                    if (e.getErrorCode() == 2601 || e.getErrorCode() == 2627)   // two requests at the same moment
                        throw new ApiException(409, "This email is already registered", "EMAIL_TAKEN");
                    throw e;
                }
            } else {
                // Registration repeated for an account that is still unverified. The password is only replaced
                // when the old code has expired, so a stranger cannot swap the password of someone who is
                // in the middle of verifying.
                try (PreparedStatement ps = c.prepareStatement(
                        "UPDATE users SET password_hash = ?, pending_key = ? WHERE user_id = ? "
                      + "AND (verify_expires IS NULL OR verify_expires < SYSDATETIME())")) {
                    ps.setString(1, Crypto.hash(password));
                    ps.setString(2, key);
                    ps.setInt(3, userId);
                    ps.executeUpdate();
                }
            }
            sendCode(c, userId, email);
        }
    }

    // ------------------------------------------------------------------ send / resend the code
    /** Creates a new code, stores only its hash, and emails it. At most one email per RESEND_AFTER_SEC. */
    private static void sendCode(Connection c, int userId, String email) throws SQLException, ApiException {
        String code = Crypto.newCode();
        int changed;
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE users SET verify_hash = ?, verify_expires = DATEADD(MINUTE, ?, SYSDATETIME()), "
              + "verify_attempts = 0, verify_sent_at = SYSDATETIME() "
              + "WHERE user_id = ? AND (verify_sent_at IS NULL OR verify_sent_at <= DATEADD(SECOND, ?, SYSDATETIME()))")) {
            ps.setString(1, codeHash(userId, code));
            ps.setInt(2, Config.CODE_MINUTES);
            ps.setInt(3, userId);
            ps.setInt(4, -Config.RESEND_AFTER_SEC);
            changed = ps.executeUpdate();
        }
        if (changed == 0)
            throw new ApiException(429, "A code was just sent. Please wait a minute before asking for another.", "TOO_SOON");
        try {
            Mailer.sendCode(email, code);
        } catch (MessagingException e) {
            System.err.println("[Fridge] could not send email: " + e.getMessage());
            try (PreparedStatement ps = c.prepareStatement("UPDATE users SET verify_sent_at = NULL WHERE user_id = ?")) {
                ps.setInt(1, userId);   // allow an immediate retry
                ps.executeUpdate();
            }
            throw new ApiException(502, "The email could not be sent. Try again later.", "MAIL_FAILED");
        }
    }

    /** "Send me a new code". Silent when the email is unknown or already verified. */
    public static void resend(String email) throws SQLException, ApiException {
        email = cleanEmail(email);
        try (Connection c = Db.get()) {
            int userId = -1;
            boolean verified = true;
            try (PreparedStatement ps = c.prepareStatement("SELECT user_id, email_verified FROM users WHERE email = ?")) {
                ps.setString(1, email);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) { userId = rs.getInt(1); verified = rs.getBoolean(2); }
                }
            }
            if (userId > 0 && !verified) sendCode(c, userId, email);
        }
    }

    // ------------------------------------------------------------------ verify
    public static Verified verify(String email, String code) throws SQLException, ApiException {
        email = cleanEmail(email);
        if (code == null || !code.trim().matches("\\d{6}")) throw new ApiException(400, "Enter the 6-digit code");
        code = code.trim();

        try (Connection c = Db.get()) {
            int userId = -1, attempts = 0;
            boolean verified = false, expired = true;
            String hash = null, pendingKey = null;
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT user_id, email_verified, verify_hash, verify_attempts, pending_key, "
                  + "CASE WHEN verify_expires IS NOT NULL AND verify_expires > SYSDATETIME() THEN 0 ELSE 1 END AS expired "
                  + "FROM users WHERE email = ?")) {
                ps.setString(1, email);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        userId = rs.getInt("user_id");
                        verified = rs.getBoolean("email_verified");
                        hash = rs.getString("verify_hash");
                        attempts = rs.getInt("verify_attempts");
                        pendingKey = rs.getString("pending_key");
                        expired = rs.getInt("expired") == 1;
                    }
                }
            }
            if (userId < 0) throw new ApiException(400, "Wrong code", "BAD_CODE");
            if (verified) throw new ApiException(409, "This email is already verified. Please log in.", "ALREADY_VERIFIED");
            if (hash == null || expired)
                throw new ApiException(400, "This code has expired. Ask for a new one.", "CODE_EXPIRED");
            int counted;   // count this try in the same statement that checks the limit, so parallel guesses cannot beat it
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE users SET verify_attempts = verify_attempts + 1 WHERE user_id = ? AND verify_attempts < ?")) {
                ps.setInt(1, userId);
                ps.setInt(2, Config.CODE_MAX_ATTEMPTS);
                counted = ps.executeUpdate();
            }
            if (counted == 0)
                throw new ApiException(429, "Too many wrong codes. Ask for a new one.", "TOO_MANY_ATTEMPTS");
            if (!Crypto.same(hash.trim(), codeHash(userId, code))) throw new ApiException(400, "Wrong code", "BAD_CODE");

            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE users SET email_verified = 1, verify_hash = NULL, verify_expires = NULL, "
                  + "verify_attempts = 0, pending_key = NULL WHERE user_id = ?")) {
                ps.setInt(1, userId);
                ps.executeUpdate();
            }
            boolean linked = false;
            if (pendingKey != null) {
                try {
                    DeviceService.claim(c, userId, pendingKey, null);
                    linked = true;
                } catch (ApiException e) {
                    // someone else linked the key in the meantime: the account still works, the key can be added later
                }
            }
            return new Verified(userId, email, linked);
        }
    }

    // ------------------------------------------------------------------ login
    /** Returns the user id, or throws 401 (wrong data), 403 NOT_VERIFIED, 429 (locked). */
    public static int login(String email, String password) throws SQLException, ApiException {
        email = email == null ? "" : email.trim().toLowerCase();
        if (password == null) password = "";

        try (Connection c = Db.get()) {
            int userId = -1;
            String hash = null;
            boolean verified = false, locked = false;
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT user_id, password_hash, email_verified, "
                  + "CASE WHEN locked_until IS NOT NULL AND locked_until > SYSDATETIME() THEN 1 ELSE 0 END AS locked "
                  + "FROM users WHERE email = ?")) {
                ps.setString(1, email);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        userId = rs.getInt("user_id");
                        hash = rs.getString("password_hash");
                        verified = rs.getBoolean("email_verified");
                        locked = rs.getInt("locked") == 1;
                    }
                }
            }
            if (userId < 0) {
                Crypto.verify(password, Crypto.DUMMY_HASH);   // same waiting time as a real check
                throw new ApiException(401, "Wrong email or password", "BAD_LOGIN");
            }
            if (locked)
                throw new ApiException(429, "Too many wrong passwords. Try again in " + Config.LOCK_MINUTES + " minutes.", "LOCKED");

            if (!Crypto.verify(password, hash)) {
                registerFailure(c, userId);
                throw new ApiException(401, "Wrong email or password", "BAD_LOGIN");
            }
            if (!verified) throw new ApiException(403, "Please verify your email first", "NOT_VERIFIED");

            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE users SET failed_logins = 0, locked_until = NULL WHERE user_id = ?")) {
                ps.setInt(1, userId);
                ps.executeUpdate();
            }
            return userId;
        }
    }

    // ------------------------------------------------------------------ shared helpers
    private static void checkNewPassword(String password) throws ApiException {
        if (password == null || password.length() < 8 || password.length() > 100)
            throw new ApiException(400, "The password must be 8 to 100 characters");
    }

    /** One wrong password: count it, and lock the account after MAX_FAILED_LOGINS in a row. */
    private static void registerFailure(Connection c, int userId) throws SQLException {
        // In SQL Server every expression on the right of SET sees the OLD row, so "failed_logins + 1" is the old value + 1.
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE users SET "
              + "locked_until = CASE WHEN failed_logins + 1 >= ? THEN DATEADD(MINUTE, ?, SYSDATETIME()) ELSE locked_until END, "
              + "failed_logins = CASE WHEN failed_logins + 1 >= ? THEN 0 ELSE failed_logins + 1 END "
              + "WHERE user_id = ?")) {
            ps.setInt(1, Config.MAX_FAILED_LOGINS);
            ps.setInt(2, Config.LOCK_MINUTES);
            ps.setInt(3, Config.MAX_FAILED_LOGINS);
            ps.setInt(4, userId);
            ps.executeUpdate();
        }
    }

    // ------------------------------------------------------------------ forgot password
    /**
     * "I forgot my password": emails a 6-digit reset code. The answer is always the same, whether the
     * account exists or not (and whether the email could be sent or not), so nobody can use this
     * form to find out which emails have an account. Only verified accounts get a code.
     */
    public static void requestReset(String email) throws SQLException, ApiException {
        email = cleanEmail(email);
        try (Connection c = Db.get()) {
            int userId = -1;
            boolean verified = false;
            try (PreparedStatement ps = c.prepareStatement("SELECT user_id, email_verified FROM users WHERE email = ?")) {
                ps.setString(1, email);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) { userId = rs.getInt(1); verified = rs.getBoolean(2); }
                }
            }
            if (userId < 0 || !verified) return;

            String code = Crypto.newCode();
            int changed;
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE users SET reset_hash = ?, reset_expires = DATEADD(MINUTE, ?, SYSDATETIME()), "
                  + "reset_attempts = 0, reset_sent_at = SYSDATETIME() "
                  + "WHERE user_id = ? AND (reset_sent_at IS NULL OR reset_sent_at <= DATEADD(SECOND, ?, SYSDATETIME()))")) {
                ps.setString(1, resetHash(userId, code));
                ps.setInt(2, Config.CODE_MINUTES);
                ps.setInt(3, userId);
                ps.setInt(4, -Config.RESEND_AFTER_SEC);
                changed = ps.executeUpdate();
            }
            if (changed == 0) return;   // a code was sent less than a minute ago: stay silent (no email bombing)
            try {
                Mailer.sendResetCode(email, code);
            } catch (MessagingException e) {
                System.err.println("[Fridge] could not send reset email: " + e.getMessage());
                try (PreparedStatement ps = c.prepareStatement("UPDATE users SET reset_sent_at = NULL WHERE user_id = ?")) {
                    ps.setInt(1, userId);   // allow an immediate retry
                    ps.executeUpdate();
                }
            }
        }
    }

    /** Checks the reset code and sets the new password. The account is unlocked too. */
    public static void resetPassword(String email, String code, String newPassword) throws SQLException, ApiException {
        email = cleanEmail(email);
        checkNewPassword(newPassword);
        if (code == null || !code.trim().matches("\\d{6}")) throw new ApiException(400, "Enter the 6-digit code");
        code = code.trim();

        try (Connection c = Db.get()) {
            int userId = -1;
            boolean verified = false, expired = true;
            String hash = null;
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT user_id, email_verified, reset_hash, "
                  + "CASE WHEN reset_expires IS NOT NULL AND reset_expires > SYSDATETIME() THEN 0 ELSE 1 END AS expired "
                  + "FROM users WHERE email = ?")) {
                ps.setString(1, email);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        userId = rs.getInt("user_id");
                        verified = rs.getBoolean("email_verified");
                        hash = rs.getString("reset_hash");
                        expired = rs.getInt("expired") == 1;
                    }
                }
            }
            // unknown email, unverified account or no reset asked: all look the same
            if (userId < 0 || !verified || hash == null) throw new ApiException(400, "Wrong code", "BAD_CODE");
            if (expired) throw new ApiException(400, "This code has expired. Ask for a new one.", "CODE_EXPIRED");

            int counted;   // count this try in the same statement that checks the limit, so parallel guesses cannot beat it
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE users SET reset_attempts = reset_attempts + 1 WHERE user_id = ? AND reset_attempts < ?")) {
                ps.setInt(1, userId);
                ps.setInt(2, Config.CODE_MAX_ATTEMPTS);
                counted = ps.executeUpdate();
            }
            if (counted == 0) throw new ApiException(429, "Too many wrong codes. Ask for a new one.", "TOO_MANY_ATTEMPTS");
            if (!Crypto.same(hash.trim(), resetHash(userId, code))) throw new ApiException(400, "Wrong code", "BAD_CODE");

            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE users SET password_hash = ?, reset_hash = NULL, reset_expires = NULL, reset_attempts = 0, "
                  + "failed_logins = 0, locked_until = NULL WHERE user_id = ?")) {
                ps.setString(1, Crypto.hash(newPassword));
                ps.setInt(2, userId);
                ps.executeUpdate();
            }
        }
    }

    // ------------------------------------------------------------------ change password (logged in)
    public static void changePassword(int userId, String currentPassword, String newPassword) throws SQLException, ApiException {
        checkNewPassword(newPassword);
        if (currentPassword == null) currentPassword = "";
        try (Connection c = Db.get()) {
            String hash = null;
            boolean locked = false;
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT password_hash, CASE WHEN locked_until IS NOT NULL AND locked_until > SYSDATETIME() THEN 1 ELSE 0 END AS locked "
                  + "FROM users WHERE user_id = ?")) {
                ps.setInt(1, userId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) { hash = rs.getString(1); locked = rs.getInt(2) == 1; }
                }
            }
            if (hash == null) throw new ApiException(401, "Please log in");
            if (locked)
                throw new ApiException(429, "Too many wrong passwords. Try again in " + Config.LOCK_MINUTES + " minutes.", "LOCKED");
            if (!Crypto.verify(currentPassword, hash)) {
                registerFailure(c, userId);   // someone at an unlocked computer cannot guess the password forever
                throw new ApiException(400, "The current password is wrong", "BAD_PASSWORD");
            }
            if (currentPassword.equals(newPassword)) throw new ApiException(400, "The new password must be different");

            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE users SET password_hash = ?, failed_logins = 0, locked_until = NULL WHERE user_id = ?")) {
                ps.setString(1, Crypto.hash(newPassword));
                ps.setInt(2, userId);
                ps.executeUpdate();
            }
        }
    }

    private static String resetHash(int userId, String code) {
        return Crypto.sha256Hex(userId + ":reset:" + code);
    }

    /** Codes are stored as SHA-256(userId:code), so a database leak does not reveal them. */
    private static String codeHash(int userId, String code) {
        return Crypto.sha256Hex(userId + ":" + code);
    }
}
