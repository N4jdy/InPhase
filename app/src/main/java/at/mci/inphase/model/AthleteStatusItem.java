package at.mci.inphase.model;

import androidx.annotation.Nullable;

import at.mci.inphase.health.DailyStatus;
import at.mci.inphase.health.status.StatusCalculator;
import at.mci.inphase.health.status.StatusLevel;

/** One athlete in a coach list, with today's dailyStatus if the athlete's app has written one. */
public class AthleteStatusItem {

    private final User athlete;
    @Nullable
    private DailyStatus status;

    public AthleteStatusItem(User athlete) {
        this.athlete = athlete;
    }

    public User getAthlete() {
        return athlete;
    }

    @Nullable
    public DailyStatus getStatus() {
        return status;
    }

    public void setStatus(@Nullable DailyStatus status) {
        this.status = status;
    }

    /** Overall level; GREY if there is no status today. */
    public StatusLevel getLevel() {
        if (status == null || status.getOverall() == null) return StatusLevel.GREY;
        for (StatusLevel level : StatusLevel.values()) {
            if (level.key.equals(status.getOverall())) return level;
        }
        return StatusLevel.GREY;
    }

    public boolean hasCheckedInToday() {
        return status != null
                && (status.getFlags() == null || !status.getFlags().contains(StatusCalculator.FLAG_NO_CHECKIN));
    }

    /** She marked herself as sick or injured today. */
    public boolean isUnavailable() {
        return status != null && status.getFlags() != null
                && status.getFlags().contains(StatusCalculator.FLAG_UNAVAILABLE);
    }

    /**
     * Sort order for the coach: who needs attention first.
     * Not available, red, yellow, no check-in today, no statement yet (grey), green.
     */
    public int needRank() {
        StatusLevel level = getLevel();
        if (isUnavailable()) return 0;
        if (level == StatusLevel.RED) return 1;
        if (level == StatusLevel.YELLOW) return 2;
        if (!hasCheckedInToday()) return 3;
        if (level == StatusLevel.GREY) return 4;
        return 5;
    }
}
