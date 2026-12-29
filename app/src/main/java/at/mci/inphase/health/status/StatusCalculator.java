package at.mci.inphase.health.status;

import androidx.annotation.Nullable;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Computes an athlete's daily status from questionnaire, vital signs and load,
 * each compared with her own 4-week average. Plain Java without Android dependencies,
 * so it can be covered by unit tests.
 *
 * Rules (status concept, 30 Nov 2026):
 * - Vital: 3-day average vs. the 28 days before those 3 days (no overlap, so bad days do not
 *   dilute their own baseline); yellow from 5%, red from 10% worse.
 * - Subjective (SRSS): each item on its own vs. the personal average; yellow if 2 items are
 *   at least 1 point worse or 1 item at least 2 points worse; red if 2 items are at least
 *   2 points worse.
 * - Load: 7-day load vs. 28-day load; yellow from 1.3, red from 1.5.
 * - Overall: red only when confirmed by a second domain (REGman: a questionnaire alone is
 *   not a decision criterion). All domains count, including private ones.
 */
public class StatusCalculator {

    public static final String FLAG_NO_CHECKIN = "no_checkin";
    /** The athlete marked herself as sick or injured (the coach does not see which). */
    public static final String FLAG_UNAVAILABLE = "unavailable";

    private static final double EPS = 1e-9;

    private final StatusConfig config;

    public StatusCalculator(StatusConfig config) {
        this.config = config;
    }

    public StatusCalculator() {
        this(StatusConfig.defaults());
    }

    /**
     * @param history all known days of the athlete, any order, gaps allowed
     * @param date    the day to compute the status for
     */
    public StatusResult compute(Collection<DayInput> history, LocalDate date) {
        Map<LocalDate, DayInput> byDate = new HashMap<>();
        for (DayInput d : history) {
            byDate.put(d.date, d);
        }

        Map<Domain, DomainResult> domains = new EnumMap<>(Domain.class);
        domains.put(Domain.SUBJECTIVE, subjective(byDate, date));
        domains.put(Domain.VITAL, vital(byDate, date));
        domains.put(Domain.LOAD, load(byDate, date));

        Set<String> flags = new LinkedHashSet<>();
        DayInput today = byDate.get(date);
        if (today == null || !today.hasCheckin()) {
            flags.add(FLAG_NO_CHECKIN);
        }
        if (today != null && today.isUnavailable()) {
            flags.add(FLAG_UNAVAILABLE);
        }

        return new StatusResult(date, overall(domains.values()), domains, flags);
    }

    // ---------------------------------------------------------------- Vital

    DomainResult vital(Map<LocalDate, DayInput> byDate, LocalDate date) {
        StatusLevel level = StatusLevel.GREY;
        List<Finding> findings = new ArrayList<>();

        for (VitalMetric metric : VitalMetric.values()) {
            Double baseline = baselineMean(byDate, date, config.vitalAverageDays, d -> d.vital(metric));
            Double recent = windowMean(byDate, date, config.vitalAverageDays, d -> d.vital(metric));
            if (baseline == null || recent == null || baseline <= 0) continue;

            double worse = metric.relativeWorse(recent, baseline);
            StatusLevel metricLevel = byThreshold(worse, config.vitalYellow, config.vitalRed);
            level = StatusLevel.worse(level, metricLevel);
            if (metricLevel == StatusLevel.YELLOW || metricLevel == StatusLevel.RED) {
                findings.add(Finding.vital(metric, worse, metricLevel));
            }
        }
        return new DomainResult(Domain.VITAL, level, findings);
    }

    // ---------------------------------------------------------------- Subjective (SRSS)

    DomainResult subjective(Map<LocalDate, DayInput> byDate, LocalDate date) {
        DayInput today = byDate.get(date);
        if (today == null || !today.hasCheckin()) {
            return DomainResult.grey(Domain.SUBJECTIVE);
        }

        int itemsCompared = 0;
        int itemsYellow = 0; // at least kebYellowPoints worse
        int itemsRed = 0;    // at least kebRedPoints worse
        List<Finding> findings = new ArrayList<>();

        for (KebItem item : KebItem.values()) {
            Integer value = today.keb.get(item);
            if (value == null) continue;
            Double baseline = baselineMean(byDate, date, 1, d -> {
                Integer v = d.keb.get(item);
                return v == null ? null : v.doubleValue();
            });
            if (baseline == null) continue;

            itemsCompared++;
            double worse = item.pointsWorse(value, baseline);
            if (worse + EPS >= config.kebRedPoints) {
                itemsRed++;
                itemsYellow++;
                findings.add(Finding.keb(item, worse, StatusLevel.RED));
            } else if (worse + EPS >= config.kebYellowPoints) {
                itemsYellow++;
                findings.add(Finding.keb(item, worse, StatusLevel.YELLOW));
            }
        }

        if (itemsCompared == 0) {
            return DomainResult.grey(Domain.SUBJECTIVE); // baseline still being built
        }
        StatusLevel level;
        if (itemsRed >= 2) {
            level = StatusLevel.RED;
        } else if (itemsRed >= 1 || itemsYellow >= 2) {
            level = StatusLevel.YELLOW;
        } else {
            level = StatusLevel.GREEN;
            findings.clear(); // a single small deviation is not a finding
        }
        return new DomainResult(Domain.SUBJECTIVE, level, findings);
    }

    // ---------------------------------------------------------------- Load

    DomainResult load(Map<LocalDate, DayInput> byDate, LocalDate date) {
        double acuteSum = 0;
        double chronicSum = 0;
        int knownDays = 0;
        for (int i = 0; i < config.loadChronicDays; i++) {
            DayInput d = byDate.get(date.minusDays(i));
            if (d == null || d.load == null) continue; // unknown counts like a rest day
            knownDays++;
            chronicSum += d.load;
            if (i < config.loadAcuteDays) acuteSum += d.load;
        }
        if (knownDays < config.minBaselineValues || chronicSum <= 0) {
            return DomainResult.grey(Domain.LOAD);
        }

        double acute = acuteSum / config.loadAcuteDays;
        double chronic = chronicSum / config.loadChronicDays;
        double ratio = acute / chronic;

        StatusLevel level;
        if (ratio + EPS >= config.loadRed) level = StatusLevel.RED;
        else if (ratio + EPS >= config.loadYellow) level = StatusLevel.YELLOW;
        else level = StatusLevel.GREEN;

        List<Finding> findings = new ArrayList<>();
        if (level != StatusLevel.GREEN) findings.add(Finding.load(ratio, level));
        return new DomainResult(Domain.LOAD, level, findings);
    }

    // ---------------------------------------------------------------- Overall

    /** Red needs confirmation: two red domains, or one red plus at least one yellow. */
    static StatusLevel overall(Collection<DomainResult> domains) {
        int red = 0, yellow = 0, green = 0;
        for (DomainResult d : domains) {
            switch (d.level) {
                case RED: red++; break;
                case YELLOW: yellow++; break;
                case GREEN: green++; break;
                default: break;
            }
        }
        if (red >= 2 || (red == 1 && yellow >= 1)) return StatusLevel.RED;
        if (red + yellow >= 1) return StatusLevel.YELLOW;
        if (green >= 1) return StatusLevel.GREEN;
        return StatusLevel.GREY;
    }

    // ---------------------------------------------------------------- Time series (statistics)

    /** One day of a statistics chart: the raw value, the personal baseline and its colour. */
    public static final class SeriesPoint {
        public final LocalDate date;
        @Nullable public final Double value;
        /** Personal 4-week average the value is compared with; null while it is being built */
        @Nullable public final Double baseline;
        public final StatusLevel level;

        public SeriesPoint(LocalDate date, @Nullable Double value, @Nullable Double baseline, StatusLevel level) {
            this.date = date;
            this.value = value;
            this.baseline = baseline;
            this.level = level;
        }
    }

    public StatusConfig config() {
        return config;
    }

    /**
     * Daily values of one vital sign. The colour is the same rule as in the status:
     * 3-day average vs. the 28 days before it.
     */
    public List<SeriesPoint> vitalSeries(Collection<DayInput> history, VitalMetric metric, LocalDate from, LocalDate to) {
        Map<LocalDate, DayInput> byDate = index(history);
        ValueOf valueOf = d -> d.vital(metric);
        List<SeriesPoint> points = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            DayInput day = byDate.get(date);
            Double value = day == null ? null : valueOf.get(day);
            Double baseline = baselineMean(byDate, date, config.vitalAverageDays, valueOf);
            Double recent = windowMean(byDate, date, config.vitalAverageDays, valueOf);
            StatusLevel level = StatusLevel.GREY;
            if (value != null && baseline != null && recent != null && baseline > 0) {
                level = byThreshold(metric.relativeWorse(recent, baseline), config.vitalYellow, config.vitalRed);
            }
            points.add(new SeriesPoint(date, value, baseline, level));
        }
        return points;
    }

    /**
     * Daily mean of the four SRSS recovery items ([recovery] = true) or the four stress items.
     * Coloured by how many points that mean is less favourable than usual (1 = yellow, 2 = red).
     */
    public List<SeriesPoint> srssSeries(Collection<DayInput> history, boolean recovery, LocalDate from, LocalDate to) {
        Map<LocalDate, DayInput> byDate = index(history);
        ValueOf valueOf = d -> {
            double sum = 0;
            int n = 0;
            for (Map.Entry<KebItem, Integer> e : d.keb.entrySet()) {
                if (e.getKey().isRecovery != recovery || e.getValue() == null) continue;
                sum += e.getValue();
                n++;
            }
            return n == 0 ? null : sum / n;
        };
        List<SeriesPoint> points = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            DayInput day = byDate.get(date);
            Double value = day == null ? null : valueOf.get(day);
            Double baseline = baselineMean(byDate, date, 1, valueOf);
            StatusLevel level = StatusLevel.GREY;
            if (value != null && baseline != null) {
                double worse = recovery ? baseline - value : value - baseline;
                level = byThreshold(worse, config.kebYellowPoints, config.kebRedPoints);
            }
            points.add(new SeriesPoint(date, value, baseline, level));
        }
        return points;
    }

    /**
     * Daily answers of one SRSS item, compared with the mean of that item over the 28 days before
     * (1 point less favourable = yellow, 2 = red; same thresholds as the status).
     */
    public List<SeriesPoint> srssItemSeries(Collection<DayInput> history, KebItem item, LocalDate from, LocalDate to) {
        Map<LocalDate, DayInput> byDate = index(history);
        ValueOf valueOf = d -> {
            Integer v = d.keb.get(item);
            return v == null ? null : v.doubleValue();
        };
        List<SeriesPoint> points = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            DayInput day = byDate.get(date);
            Double value = day == null ? null : valueOf.get(day);
            Double baseline = baselineMean(byDate, date, 1, valueOf);
            StatusLevel level = StatusLevel.GREY;
            if (value != null && baseline != null) {
                level = byThreshold(item.pointsWorse(value, baseline), config.kebYellowPoints, config.kebRedPoints);
            }
            points.add(new SeriesPoint(date, value, baseline, level));
        }
        return points;
    }

    /** Daily load (RPE × minutes) with the 28-day daily average; coloured by the load ratio of that day. */
    public List<SeriesPoint> loadSeries(Collection<DayInput> history, LocalDate from, LocalDate to) {
        Map<LocalDate, DayInput> byDate = index(history);
        List<SeriesPoint> points = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            DayInput day = byDate.get(date);
            Double value = day == null ? null : day.load;
            double chronicSum = 0;
            int knownDays = 0;
            for (int i = 0; i < config.loadChronicDays; i++) {
                DayInput d = byDate.get(date.minusDays(i));
                if (d == null || d.load == null) continue;
                knownDays++;
                chronicSum += d.load;
            }
            Double baseline = knownDays >= config.minBaselineValues ? chronicSum / config.loadChronicDays : null;
            points.add(new SeriesPoint(date, value, baseline, load(byDate, date).level));
        }
        return points;
    }

    private static Map<LocalDate, DayInput> index(Collection<DayInput> history) {
        Map<LocalDate, DayInput> byDate = new HashMap<>();
        for (DayInput d : history) byDate.put(d.date, d);
        return byDate;
    }

    // ---------------------------------------------------------------- Helpers

    interface ValueOf {
        @Nullable Double get(DayInput d);
    }

    /**
     * Mean over baselineDays days, starting [offset] days before [date]
     * (offset 1 = the 28 days before today). Null if there are too few values.
     */
    @Nullable
    Double baselineMean(Map<LocalDate, DayInput> byDate, LocalDate date, int offset, ValueOf valueOf) {
        double sum = 0;
        int n = 0;
        for (int i = offset; i < offset + config.baselineDays; i++) {
            DayInput d = byDate.get(date.minusDays(i));
            // Days of illness or injury are not part of her usual range
            Double v = d == null || d.isUnavailable() ? null : valueOf.get(d);
            if (v != null) {
                sum += v;
                n++;
            }
        }
        return n >= config.minBaselineValues ? sum / n : null;
    }

    /** Mean of [date] and the days-1 days before it; null if none of them has a value. */
    @Nullable
    static Double windowMean(Map<LocalDate, DayInput> byDate, LocalDate date, int days, ValueOf valueOf) {
        double sum = 0;
        int n = 0;
        for (int i = 0; i < days; i++) {
            DayInput d = byDate.get(date.minusDays(i));
            Double v = d == null ? null : valueOf.get(d);
            if (v != null) {
                sum += v;
                n++;
            }
        }
        return n == 0 ? null : sum / n;
    }

    private static StatusLevel byThreshold(double worse, double yellow, double red) {
        if (worse + EPS >= red) return StatusLevel.RED;
        if (worse + EPS >= yellow) return StatusLevel.YELLOW;
        return StatusLevel.GREEN;
    }
}
