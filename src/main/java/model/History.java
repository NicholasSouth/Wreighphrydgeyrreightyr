package model;

import java.util.List;

/** Chart data: the points plus the temperature limit line. */
public class History {
    public int hours;
    public double limit;
    public List<HistoryPoint> points;
}
