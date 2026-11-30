package at.mci.inphase.health;

import androidx.annotation.Keep;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Wearable values of one athlete for one calendar day.
 * Maps to a document in the Firestore collection "wearableDaily"
 * (document ID: {userID}_{date}). Fields without a measurement stay null.
 */
@Keep
public class WearableDay {

    public static final String CATEGORY_RECOVERY = "recovery"; // resting heart rate, HRV
    public static final String CATEGORY_SLEEP = "sleep";

    private String userID;
    private String date;            // format "yyyy-MM-dd", local time zone
    private Double restingHr;       // resting heart rate in bpm (daily mean)
    private Double hrvRmssd;        // HRV (RMSSD) in milliseconds (mean of the night)
    private Integer sleepMinutes;   // sleep duration excluding awake phases
    // category -> package names of the apps the values came from
    private Map<String, List<String>> sources = new HashMap<>();
    private long syncedAt;

    // Empty constructor required by Firestore
    public WearableDay() {
    }

    public WearableDay(String date) {
        this.date = date;
    }

    public boolean hasAnyValue() {
        return restingHr != null || hrvRmssd != null || sleepMinutes != null;
    }

    public void addSource(String category, String packageName) {
        List<String> list = sources.get(category);
        if (list == null) {
            list = new ArrayList<>();
            sources.put(category, list);
        }
        if (!list.contains(packageName)) {
            list.add(packageName);
        }
    }

    public String getUserID() { return userID; }
    public void setUserID(String userID) { this.userID = userID; }

    public String getDate() { return date; }
    public void setDate(String date) { this.date = date; }

    @Nullable public Double getRestingHr() { return restingHr; }
    public void setRestingHr(@Nullable Double restingHr) { this.restingHr = restingHr; }

    @Nullable public Double getHrvRmssd() { return hrvRmssd; }
    public void setHrvRmssd(@Nullable Double hrvRmssd) { this.hrvRmssd = hrvRmssd; }

    @Nullable public Integer getSleepMinutes() { return sleepMinutes; }
    public void setSleepMinutes(@Nullable Integer sleepMinutes) { this.sleepMinutes = sleepMinutes; }

    public Map<String, List<String>> getSources() { return sources; }
    public void setSources(Map<String, List<String>> sources) { this.sources = sources; }

    public long getSyncedAt() { return syncedAt; }
    public void setSyncedAt(long syncedAt) { this.syncedAt = syncedAt; }
}
