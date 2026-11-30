package at.mci.inphase.health.status;

/**
 * The 8 items of the Short Recovery and Stress Scale (SRSS; German original: KEB),
 * developed in the REGman project. Kellmann, M. &amp; Kölling, S. (2019). Recovery and
 * Stress in Sport: A Manual for Testing and Assessment. Routledge.
 * Scale: 0 (does not apply at all) to 6 (fully applies).
 *
 * Only the dimension names used for scoring and charts live here. The example adjectives
 * shown in the check-in are in res/values/strings_srss.xml.
 */
public enum KebItem {
    PHYSICAL_PERFORMANCE("Physical Performance Capability", "Physical capability", true),
    MENTAL_PERFORMANCE("Mental Performance Capability", "Mental capability", true),
    EMOTIONAL_BALANCE("Emotional Balance", "Emotional balance", true),
    OVERALL_RECOVERY("Overall Recovery", "Overall recovery", true),
    MUSCULAR_STRESS("Muscular Stress", "Muscular stress", false),
    LACK_OF_ACTIVATION("Lack of Activation", "Lack of activation", false),
    EMOTIONAL_IMBALANCE("Emotional Imbalance", "Emotional imbalance", false),
    OVERALL_STRESS("Overall Stress", "Overall stress", false);

    public static final int MIN = 0;
    public static final int MAX = 6;

    public final String label;
    /** Shorter name for charts */
    public final String shortLabel;
    /** true: recovery item (lower is worse); false: stress item (higher is worse) */
    public final boolean isRecovery;

    KebItem(String label, String shortLabel, boolean isRecovery) {
        this.label = label;
        this.shortLabel = shortLabel;
        this.isRecovery = isRecovery;
    }

    /** How many points [value] is less favourable than [baseline]. Negative = more favourable. */
    public double pointsWorse(double value, double baseline) {
        return isRecovery ? baseline - value : value - baseline;
    }
}
