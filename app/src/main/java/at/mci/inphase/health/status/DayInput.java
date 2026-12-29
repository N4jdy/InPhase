package at.mci.inphase.health.status;

import androidx.annotation.Nullable;

import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Map;

/**
 * All raw data of one athlete for one day, as used by the status calculation.
 * Missing values stay null.
 */
public class DayInput {

    public final LocalDate date;

    @Nullable public Double restingHr;     // bpm
    @Nullable public Double hrvRmssd;      // ms
    @Nullable public Integer sleepMinutes;
    /** Sum of session RPE × minutes of all sessions; 0 on rest days, null if unknown */
    @Nullable public Double load;
    /** SRSS answers (0–6); empty if no check-in was done that day */
    public final Map<KebItem, Integer> keb = new EnumMap<>(KebItem.class);

    @Nullable public String cycleFlow;      // "None", "Spotting", "Period"
    @Nullable public String periodStartDate; // "YYYY-MM-DD"
    @Nullable public Integer physicalPain;   // 0..6
    /** Cycle phase the athlete selected in the check-in, e.g. "Luteal"; null if not given */
    @Nullable public String cyclePhase;
    /** "available", "sick" or "injured"; null if not given (counts as available) */
    @Nullable public String availability;

    public DayInput(LocalDate date) {
        this.date = date;
    }

    /** Sick or injured: the day says nothing about her usual state and stays out of baselines. */
    public boolean isUnavailable() {
        return "sick".equals(availability) || "injured".equals(availability);
    }

    public boolean hasCheckin() {
        return !keb.isEmpty() || cycleFlow != null || physicalPain != null;
    }

    @Nullable
    public Double vital(VitalMetric metric) {
        switch (metric) {
            case HRV: return hrvRmssd;
            case RESTING_HR: return restingHr;
            case SLEEP: return sleepMinutes == null ? null : sleepMinutes.doubleValue();
            default: return null;
        }
    }
}
