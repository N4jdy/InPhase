package at.mci.inphase.health.status;

/** Vital signs from Health Connect and which direction of deviation is unfavourable. */
public enum VitalMetric {
    HRV("HRV", true),
    RESTING_HR("Resting HR", false),
    SLEEP("Sleep duration", true);

    public final String label;
    /** true: lower is worse (HRV, sleep); false: higher is worse (resting heart rate) */
    public final boolean lowerIsWorse;

    VitalMetric(String label, boolean lowerIsWorse) {
        this.label = label;
        this.lowerIsWorse = lowerIsWorse;
    }

    /** Relative deviation in the unfavourable direction (0.07 = 7% worse). Negative = better. */
    public double relativeWorse(double value, double baseline) {
        double dev = (value - baseline) / baseline;
        return lowerIsWorse ? -dev : dev;
    }
}
