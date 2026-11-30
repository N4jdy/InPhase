package at.mci.inphase.health.status;

/**
 * All thresholds in one place, so the team can tune them after the first test weeks.
 * Values as agreed in the status concept (30 Nov 2026).
 */
public final class StatusConfig {

    /** Number of days the personal baseline is averaged over */
    public int baselineDays = 28;
    /** Minimum number of days with values for a baseline, otherwise GREY */
    public int minBaselineValues = 14;

    /** Vital signs are assessed as an average over this many days (including today) */
    public int vitalAverageDays = 3;
    /** Deviation in the unfavourable direction for yellow / red (0.05 = 5%) */
    public double vitalYellow = 0.05;
    public double vitalRed = 0.10;

    /** SRSS: points (scale 0–6) less favourable than the personal average */
    public double kebYellowPoints = 1.0;
    public double kebRedPoints = 2.0;

    /** Load: ratio of 7-day load to 28-day load (ACWR) */
    public int loadAcuteDays = 7;
    public int loadChronicDays = 28;
    public double loadYellow = 1.3;
    public double loadRed = 1.5;

    public static StatusConfig defaults() {
        return new StatusConfig();
    }
}
