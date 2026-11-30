package at.mci.inphase.model;

import androidx.annotation.Keep;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.Map;

/**
 * Firestore document weeklyCheckins/{userID}_{weekStart}: the weekly ARSS (AEB) answers.
 * Private like the daily check-in: only the athlete can read it.
 */
@Keep
public class WeeklyCheckin {

    public static final String COLLECTION = "weeklyCheckins";

    private String userID;
    private String weekStart; // Monday of the week, "yyyy-MM-dd"
    private long submittedAt;
    private Map<String, Integer> items = new HashMap<>();  // ArssEvaluator.itemKey -> 0..6
    private Map<String, Double> scales = new HashMap<>();  // KebItem name -> mean of its 4 items

    public WeeklyCheckin() {
    }

    /** Monday of the week [date] belongs to. */
    public static LocalDate weekStart(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    public static String documentId(String userID, LocalDate weekStart) {
        return userID + "_" + weekStart;
    }

    public String getUserID() { return userID; }
    public void setUserID(String userID) { this.userID = userID; }

    public String getWeekStart() { return weekStart; }
    public void setWeekStart(String weekStart) { this.weekStart = weekStart; }

    public long getSubmittedAt() { return submittedAt; }
    public void setSubmittedAt(long submittedAt) { this.submittedAt = submittedAt; }

    public Map<String, Integer> getItems() { return items; }
    public void setItems(Map<String, Integer> items) { this.items = items; }

    public Map<String, Double> getScales() { return scales; }
    public void setScales(Map<String, Double> scales) { this.scales = scales; }
}
