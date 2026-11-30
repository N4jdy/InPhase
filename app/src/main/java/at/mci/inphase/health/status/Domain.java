package at.mci.inphase.health.status;

/** The three domains that make up an athlete's daily status. */
public enum Domain {
    /** Daily questionnaire (SRSS) */
    SUBJECTIVE("subjective", "Subjective"),
    /** HRV, resting heart rate and sleep duration from Health Connect */
    VITAL("vital", "Vital signs"),
    /** Session RPE × minutes */
    LOAD("load", "Load");

    public final String key;
    public final String label;

    Domain(String key, String label) {
        this.key = key;
        this.label = label;
    }
}
