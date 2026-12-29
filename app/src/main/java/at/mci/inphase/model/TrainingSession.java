package at.mci.inphase.model;

import androidx.annotation.Keep;

@Keep
public class TrainingSession {
    private String sessionID;
    private String teamID;
    private long dateTime; // Timestamp
    private int plannedDuration; // Planned duration in minutes
    private int plannedRpe; // Intended intensity 1-10 set by the coach; 0 = not set
    private String sessionType; // "Team_Training", "Match", "Gym", "Recovery", "Run"
    private String title;
    private String notes; // Optional

    // Cancellation information
    private boolean cancelled = false;
    private String cancellationReason = "";
    private long cancelledAt = 0L;

    // Empty constructor for Firebase
    public TrainingSession() {
    }

    // Getters and setters
    public String getSessionID() {
        return sessionID;
    }

    public void setSessionID(String sessionID) {
        this.sessionID = sessionID;
    }

    public String getTeamID() {
        return teamID;
    }

    public void setTeamID(String teamID) {
        this.teamID = teamID;
    }

    public long getDateTime() {
        return dateTime;
    }

    public void setDateTime(long dateTime) {
        this.dateTime = dateTime;
    }

    public int getPlannedDuration() {
        return plannedDuration;
    }

    public void setPlannedDuration(int plannedDuration) {
        this.plannedDuration = plannedDuration;
    }

    public int getPlannedRpe() {
        return plannedRpe;
    }

    public void setPlannedRpe(int plannedRpe) {
        this.plannedRpe = plannedRpe;
    }

    public String getSessionType() {
        return sessionType;
    }

    public void setSessionType(String sessionType) {
        this.sessionType = sessionType;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public boolean isCancelled() {
        return cancelled;
    }

    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
    }

    public String getCancellationReason() {
        return cancellationReason;
    }

    public void setCancellationReason(String cancellationReason) {
        this.cancellationReason = cancellationReason;
    }

    public long getCancelledAt() {
        return cancelledAt;
    }

    public void setCancelledAt(long cancelledAt) {
        this.cancelledAt = cancelledAt;
    }

    // Calculates the planned end time in milliseconds.
    public long calculateEndTime() {
        return dateTime + Math.max(0, plannedDuration) * 60_000L;
    }

    // Determines whether the session is scheduled in the future.
    public boolean isUpcomingAt(long currentTimeMillis) {
        return !cancelled
                && dateTime > 0
                && currentTimeMillis < dateTime;
    }

    // Determines whether the session is currently in progress.
    public boolean isInProgressAt(long currentTimeMillis) {
        return !cancelled
                && dateTime > 0
                && currentTimeMillis >= dateTime
                && currentTimeMillis < calculateEndTime();
    }

    // Determines whether the session is eligible for rating.
    public boolean canRateAt(long currentTimeMillis) {
        return !cancelled
                && dateTime > 0
                && currentTimeMillis >= calculateEndTime();
    }
}

