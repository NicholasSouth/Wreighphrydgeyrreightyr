package util;

import javax.mail.Authenticator;
import javax.mail.Message;
import javax.mail.MessagingException;
import javax.mail.PasswordAuthentication;
import javax.mail.Session;
import javax.mail.Transport;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;
import java.util.Properties;

/** Sends the verification email through SMTP (Gmail by default). */
public final class Mailer {
    private Mailer() {}

    public static void sendCode(String to, String code) throws MessagingException {
        send(to, "Your Wreighphrydgeyrreightyr verification code",
                "Your verification code is: " + code + "\n\n"
              + "It works for " + Config.CODE_MINUTES + " minutes.\n"
              + "If you did not create an account, you can ignore this email.");
    }

    public static void sendResetCode(String to, String code) throws MessagingException {
        send(to, "Your Wreighphrydgeyrreightyr password reset code",
                "Your password reset code is: " + code + "\n\n"
              + "It works for " + Config.CODE_MINUTES + " minutes.\n"
              + "If you did not ask to reset your password, you can ignore this email: your password has not changed.");
    }

    private static void send(String to, String subject, String text) throws MessagingException {
        // Not configured yet: print the message in the console so you can test without an email account.
        if ("CHANGE_ME".equals(Config.SMTP_PASS)) {
            System.out.println("[Fridge] EMAIL NOT CONFIGURED. Message for " + to + ": " + subject + " | " + text.replace("\n", " "));
            return;
        }

        Properties p = new Properties();
        p.put("mail.smtp.host", Config.SMTP_HOST);
        p.put("mail.smtp.port", String.valueOf(Config.SMTP_PORT));
        p.put("mail.smtp.auth", "true");
        p.put("mail.smtp.starttls.enable", "true");
        p.put("mail.smtp.connectiontimeout", "8000");
        p.put("mail.smtp.timeout", "8000");
        p.put("mail.smtp.writetimeout", "8000");

        Session session = Session.getInstance(p, new Authenticator() {
            @Override
            protected PasswordAuthentication getPasswordAuthentication() {
                return new PasswordAuthentication(Config.SMTP_USER, Config.SMTP_PASS);
            }
        });

        MimeMessage m = new MimeMessage(session);
        m.setFrom(new InternetAddress(Config.MAIL_FROM));
        m.setRecipient(Message.RecipientType.TO, new InternetAddress(to));
        m.setSubject(subject, "UTF-8");
        m.setText(text, "UTF-8");
        Transport.send(m);
    }
}
