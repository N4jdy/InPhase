package at.mci.inphase.model;

import androidx.annotation.Keep;

import java.util.HashMap;
import java.util.Map;

@Keep
public class DailyReadiness {
    private String readinessID;
    private String userID;
    private String date; // Format: "YYYY-MM-DD"
    private long submittedAt;

    // Short Recovery and Stress Scale (SRSS): KebItem name -> 0..6
    private Map<String, Integer> srss = new HashMap<>();

    // Legacy subjective values (scale 1-5) from the first check-in version
    private int sleepQuality;
    private int fatigue;
    private int muscleSoreness;
    private int stressLevel;
    private int mood;

    // Wearable / Import
    public static final String VITALS_WEARABLE = "wearable"; // synced via Health Connect
    public static final String VITALS_MANUAL = "manual";     // typed in by the athlete
    public static final String VITALS_MIXED = "mixed";       // one synced, one typed in

    private int restingHeartRate;
    private double sleepDurationHours;
    /** HRV (RMSSD) in ms, typed in by hand when the watch app does not share it; null if not given. */
    private Double hrvRmssd;
    private String vitalsSource; // VITALS_*, null if no vitals were recorded

    // "available", "sick" or "injured"; the coach only learns "not available"
    private String availability;

    // Cycle data & privacy
    private String menstrualCyclePhase; // "Follicular", "Ovulation", "Luteal", "Menstruation"
    private String cycleFlow; // "None", "Spotting", "Period"
    private String periodStartDate; // "YYYY-MM-DD" if Period is recorded
    private Integer physicalPain; // 0..6 scale, null if not answered
    private boolean isCycleDataPrivate; // true = coach does not see the cycle phase!

    // Computed result
    private int readinessScore;
    private String trafficLight; // "Green", "Yellow", "Red"

    // Empty constructor for Firebase
    public DailyReadiness() {
    }

    // Getters and setters
    public String getReadinessID() { return readinessID; }
    public void setReadinessID(String readinessID) { this.readinessID = readinessID; }

    public String getUserID() { return userID; }
    public void setUserID(String userID) { this.userID = userID; }

    public String getDate() { return date; }
    public void setDate(String date) { this.date = date; }

    public long getSubmittedAt() { return submittedAt; }
    public void setSubmittedAt(long submittedAt) { this.submittedAt = submittedAt; }

    public Map<String, Integer> getSrss() { return srss; }
    public void setSrss(Map<String, Integer> srss) { this.srss = srss; }

    public int getSleepQuality() { return sleepQuality; }
    public void setSleepQuality(int sleepQuality) { this.sleepQuality = sleepQuality; }

    public int getFatigue() { return fatigue; }
    public void setFatigue(int fatigue) { this.fatigue = fatigue; }

    public int getMuscleSoreness() { return muscleSoreness; }
    public void setMuscleSoreness(int muscleSoreness) { this.muscleSoreness = muscleSoreness; }

    public int getStressLevel() { return stressLevel; }
    public void setStressLevel(int stressLevel) { this.stressLevel = stressLevel; }

    public int getMood() { return mood; }
    public void setMood(int mood) { this.mood = mood; }

    public int getRestingHeartRate() { return restingHeartRate; }
    public void setRestingHeartRate(int restingHeartRate) { this.restingHeartRate = restingHeartRate; }

    public double getSleepDurationHours() { return sleepDurationHours; }
    public Double getHrvRmssd() { return hrvRmssd; }
    public void setHrvRmssd(Double hrvRmssd) { this.hrvRmssd = hrvRmssd; }
    public void setSleepDurationHours(double sleepDurationHours) { this.sleepDurationHours = sleepDurationHours; }

    public String getVitalsSource() { return vitalsSource; }
    public void setVitalsSource(String vitalsSource) { this.vitalsSource = vitalsSource; }

    public String getAvailability() { return availability; }
    public void setAvailability(String availability) { this.availability = availability; }

    public String getMenstrualCyclePhase() { return menstrualCyclePhase; }
    public void setMenstrualCyclePhase(String menstrualCyclePhase) { this.menstrualCyclePhase = menstrualCyclePhase; }

    public String getCycleFlow() { return cycleFlow; }
    public void setCycleFlow(String cycleFlow) { this.cycleFlow = cycleFlow; }

    public String getPeriodStartDate() { return periodStartDate; }
    public void setPeriodStartDate(String periodStartDate) { this.periodStartDate = periodStartDate; }

    public Integer getPhysicalPain() { return physicalPain; }
    public void setPhysicalPain(Integer physicalPain) { this.physicalPain = physicalPain; }

    public boolean isCycleDataPrivate() { return isCycleDataPrivate; }
    public void setCycleDataPrivate(boolean cycleDataPrivate) { isCycleDataPrivate = cycleDataPrivate; }

    public int getReadinessScore() { return readinessScore; }
    public void setReadinessScore(int readinessScore) { this.readinessScore = readinessScore; }

    public String getTrafficLight() { return trafficLight; }
    public void setTrafficLight(String trafficLight) { this.trafficLight = trafficLight; }
}