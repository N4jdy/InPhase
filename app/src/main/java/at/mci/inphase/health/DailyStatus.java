package at.mci.inphase.health;

import androidx.annotation.Keep;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Firestore document dailyStatus/{userID}_{yyyy-MM-dd}: the only thing the coach reads
 * about an athlete's daily state. Contains only what the athlete shares; "overall"
 * still takes all domains into account.
 */
@Keep
public class DailyStatus {

    private String userID;
    private String teamID;
    private String date;                                  // "yyyy-MM-dd"
    private String overall;                               // "green" | "yellow" | "red" | "grey"
    private Map<String, String> domains = new HashMap<>(); // only domains the athlete shares
    private List<String> reasons = new ArrayList<>();      // only from fully shared domains
    private List<String> flags = new ArrayList<>();        // e.g. "no_checkin"
    private long updatedAt;

    // Empty constructor required by Firestore
    public DailyStatus() {
    }

    public static String documentId(String userID, String date) {
        return userID + "_" + date;
    }

    public String getUserID() { return userID; }
    public void setUserID(String userID) { this.userID = userID; }

    public String getTeamID() { return teamID; }
    public void setTeamID(String teamID) { this.teamID = teamID; }

    public String getDate() { return date; }
    public void setDate(String date) { this.date = date; }

    public String getOverall() { return overall; }
    public void setOverall(String overall) { this.overall = overall; }

    public Map<String, String> getDomains() { return domains; }
    public void setDomains(Map<String, String> domains) { this.domains = domains; }

    public List<String> getReasons() { return reasons; }
    public void setReasons(List<String> reasons) { this.reasons = reasons; }

    public List<String> getFlags() { return flags; }
    public void setFlags(List<String> flags) { this.flags = flags; }

    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
}
