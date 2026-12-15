package model;

/** One reading sent by the ESP32. */
public class SensorReading {
    public long readingId;
    public String deviceId;
    public Double temperature;      // null when the probe failed
    public boolean doorOpen;
    public String recordedAt;
}
