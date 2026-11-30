package at.mci.inphase.health.status;

/**
 * The 8 items of the Short Recovery and Stress Scale (SRSS; German original: KEB),
 * developed in the REGman project. Kellmann, M. &amp; Kölling, S. (2019). Recovery and
 * Stress in Sport: A Manual for Testing and Assessment. Routledge.
 * Scale: 0 (does not apply at all) to 6 (fully applies).
 *
 * Only the dimension names used for scoring live here. The item texts with their
 * example adjectives go into the check-in screen verbatim from the source, unmodified.
 */
public enum KebItem {
    PHYSICAL_PERFORMANCE("Physical Performance Capability", true),
    MENTAL_PERFORMANCE("Mental Performance Capability", true),
    EMOTIONAL_BALANCE("Emotional Balance", true),
    OVERALL_RECOVERY("Overall Recovery", true),
    MUSCULAR_STRESS("Muscular Stress", false),
    LACK_OF_ACTIVATION("Lack of Activation", false),
    EMOTIONAL_IMBALANCE("Emotional Imbalance", false),
    OVERALL_STRESS("Overall Stress", false);

    public static final int MIN = 0;
    public static final int MAX = 6;

    public final String label;
    /** true: recovery item (lower is worse); false: stress item (higher is worse) */
    public final boolean isRecovery;

    KebItem(String label, boolean isRecovery) {
        this.label = label;
        this.isRecovery = isRecovery;
    }

    /** How many points [value] is less favourable than [baseline]. Negative = more favourable. */
    public double pointsWorse(double value, double baseline) {
        return isRecovery ? baseline - value : value - baseline;
    }
}
