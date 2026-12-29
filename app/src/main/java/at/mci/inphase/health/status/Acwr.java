package at.mci.inphase.health.status;

import androidx.annotation.Nullable;

import java.time.LocalDate;
import java.util.Map;

/**
 * Acute:chronic workload ratio: the average daily load of the last 7 days divided by that of
 * the last 28 days (both including today). Around 0.8-1.3 the load rises in step with what the
 * athlete is used to; above 1.5 it rises much faster, which is linked to a higher injury risk.
 */
public final class Acwr {

    public enum Zone { LOW, OPTIMAL, ELEVATED, HIGH }

    /** Ratings needed for at least this many days before a ratio is shown. */
    public static final int MIN_HISTORY_DAYS = 21;

    public final double acute;
    public final double chronic;
    public final double ratio;
    public final Zone zone;

    private Acwr(double acute, double chronic) {
        this.acute = acute;
        this.chronic = chronic;
        this.ratio = acute / chronic;
        this.zone = zoneOf(ratio);
    }

    static Zone zoneOf(double ratio) {
        if (ratio < 0.8) return Zone.LOW;
        if (ratio <= 1.3) return Zone.OPTIMAL;
        if (ratio <= 1.5) return Zone.ELEVATED;
        return Zone.HIGH;
    }

    /**
     * @param loadByDay   summed session load (RPE × minutes) per day; missing days are rest days
     * @param firstRating day of the athlete's first rating, null if she never rated a session
     * @return null if there is not enough history yet or no load in the last 4 weeks
     */
    @Nullable
    public static Acwr compute(Map<LocalDate, Double> loadByDay, LocalDate today, @Nullable LocalDate firstRating) {
        if (firstRating == null || firstRating.isAfter(today.minusDays(MIN_HISTORY_DAYS - 1L))) return null;
        double acuteSum = 0;
        double chronicSum = 0;
        for (int i = 0; i < 28; i++) {
            Double load = loadByDay.get(today.minusDays(i));
            double value = load == null ? 0 : load;
            chronicSum += value;
            if (i < 7) acuteSum += value;
        }
        if (chronicSum <= 0) return null;
        return new Acwr(acuteSum / 7.0, chronicSum / 28.0);
    }
}
