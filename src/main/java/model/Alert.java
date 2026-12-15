package model;

/** A notification shown in the web app. */
public class Alert {
    public int alertId;
    public String type;             // TEMPERATURE, DOOR, EXPIRING, EXPIRED, OUT_OF_STOCK
    public String message;
    public String createdAt;
    public boolean isRead;
}
