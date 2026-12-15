package model;

/** The current state of the fridge (for the dashboard). */
public class FridgeStatus {
    public double tempLimit;
    public int tempAlarmAfterSec;
    public int doorAlarmAfterSec;
    public boolean hasData;
    public boolean fridgeLinked = true;   // false: no fridge is linked, so nothing is shown
    public String deviceId;
    public Double temperature;      // last valid temperature
    public Boolean sensorError;     // latest reading had no valid temperature
    public Boolean doorOpen;
    public String recordedAt;
    public Integer ageSeconds;      // seconds since the last reading
    public Boolean online;
    public Integer tempHighSeconds;
    public Integer doorOpenSeconds;
    public String state;            // OK, TEMPERATURE_ALARM, DOOR_ALARM, OFFLINE, SENSOR_ERROR, NO_DATA
}
