package at.mci.inphase.health.status;

import androidx.annotation.Nullable;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Private cycle evaluation for the athlete: how her recovery, stress and vitals differ between
 * the cycle phases, compared with her overall average. Runs only on her device; nothing of it
 * is ever written for the coach.
 *
 * The phase of a day is the one she selected in the check-in; otherwise it is estimated from
 * the last recorded period start (days 1-5 menstruation, 6-13 follicular, 14-16 ovulation,
 * 17-35 luteal). Sick or injured days are left out.
 */
public final class CycleInsights {

    public enum Phase {
        MENSTRUATION("Menstruation"),
        FOLLICULAR("Follicular"),
        OVULATION("Ovulation"),
        LUTEAL("Luteal");

        public final String label;

        Phase(String label) {
            this.label = label;
        }

        @Nullable
        static Phase fromLabel(@Nullable String label) {
            if (label == null) return null;
            for (Phase p : values()) {
                if (p.label.equalsIgnoreCase(label.trim())) return p;
            }
            return null;
        }
    }

    /** Days needed in a phase before its averages are shown. */
    public static final int MIN_DAYS = 3;
    /** Cycle lengths outside this range are treated as gaps in the records. */
    static final int MIN_CYCLE = 21;
    static final int MAX_CYCLE = 40;
    public static final int DEFAULT_CYCLE = 28;

    /** Averages of one group of days; null fields mean no values. */
    public static final class Means {
        public int days;
        @Nullable public Double recovery;
        @Nullable public Double stress;
        @Nullable public Double hrv;
        @Nullable public Double restingHr;
        @Nullable public Double sleepMinutes;
    }

    public static final class Result {
        /** Over all days with a known phase */
        public final Means overall;
        public final Map<Phase, Means> byPhase;
        /** Phase of the last day of the history, null if unknown */
        @Nullable public final Phase currentPhase;
        @Nullable public final LocalDate lastPeriodStart;
        /** Average of her recorded cycle lengths, null with fewer than one complete cycle */
        @Nullable public final Double averageCycleLength;

        Result(Means overall, Map<Phase, Means> byPhase, @Nullable Phase currentPhase,
               @Nullable LocalDate lastPeriodStart, @Nullable Double averageCycleLength) {
            this.overall = overall;
            this.byPhase = Collections.unmodifiableMap(byPhase);
            this.currentPhase = currentPhase;
            this.lastPeriodStart = lastPeriodStart;
            this.averageCycleLength = averageCycleLength;
        }

        /** Expected start of the next period, from her own average cycle length if known. */
        @Nullable
        public LocalDate expectedNextPeriod() {
            if (lastPeriodStart == null) return null;
            long length = averageCycleLength == null ? DEFAULT_CYCLE : Math.round(averageCycleLength);
            return lastPeriodStart.plusDays(length);
        }
    }

    private CycleInsights() {
    }

    public static Result compute(List<DayInput> history) {
        TreeSet<LocalDate> starts = periodStarts(history);
        Map<Phase, List<DayInput>> groups = new EnumMap<>(Phase.class);
        List<DayInput> all = new ArrayList<>();
        Phase current = null;
        LocalDate lastDay = null;

        for (DayInput d : history) {
            Phase phase = phaseOf(d, starts);
            if (lastDay == null || d.date.isAfter(lastDay)) {
                lastDay = d.date;
                current = phase;
            }
            if (phase == null || d.isUnavailable()) continue;
            groups.computeIfAbsent(phase, p -> new ArrayList<>()).add(d);
            all.add(d);
        }

        Map<Phase, Means> byPhase = new EnumMap<>(Phase.class);
        for (Phase p : Phase.values()) {
            byPhase.put(p, means(groups.getOrDefault(p, Collections.emptyList())));
        }
        return new Result(means(all), byPhase, current,
                starts.isEmpty() ? null : starts.last(), averageCycleLength(starts));
    }

    /** First days of her periods: recorded start dates, or the first "Period" day of a run. */
    static TreeSet<LocalDate> periodStarts(List<DayInput> history) {
        TreeSet<LocalDate> raw = new TreeSet<>();
        TreeSet<LocalDate> periodDays = new TreeSet<>();
        for (DayInput d : history) {
            if (d.periodStartDate != null && !d.periodStartDate.isEmpty()) {
                try {
                    raw.add(LocalDate.parse(d.periodStartDate));
                } catch (Exception ignored) {
                    // Unreadable date: use the flow instead
                }
            }
            if ("Period".equalsIgnoreCase(d.cycleFlow)) periodDays.add(d.date);
        }
        for (LocalDate day : periodDays) {
            if (!periodDays.contains(day.minusDays(1))) raw.add(day);
        }
        // Starts a few days apart belong to the same period
        TreeSet<LocalDate> starts = new TreeSet<>();
        for (LocalDate start : raw) {
            LocalDate previous = starts.isEmpty() ? null : starts.last();
            if (previous == null || ChronoUnit.DAYS.between(previous, start) >= 15) starts.add(start);
        }
        return starts;
    }

    @Nullable
    static Phase phaseOf(DayInput d, TreeSet<LocalDate> starts) {
        Phase selected = Phase.fromLabel(d.cyclePhase);
        if (selected != null) return selected;
        LocalDate start = starts.floor(d.date);
        if (start == null) return null;
        long day = ChronoUnit.DAYS.between(start, d.date); // 0 = first day of the period
        if (day <= 4) return Phase.MENSTRUATION;
        if (day <= 12) return Phase.FOLLICULAR;
        if (day <= 15) return Phase.OVULATION;
        if (day <= MAX_CYCLE - 5) return Phase.LUTEAL;
        return null; // too long since the last recorded period
    }

    @Nullable
    static Double averageCycleLength(TreeSet<LocalDate> starts) {
        double sum = 0;
        int n = 0;
        LocalDate previous = null;
        for (LocalDate start : starts) {
            if (previous != null) {
                long length = ChronoUnit.DAYS.between(previous, start);
                if (length >= MIN_CYCLE && length <= MAX_CYCLE) {
                    sum += length;
                    n++;
                }
            }
            previous = start;
        }
        return n == 0 ? null : sum / n;
    }

    static Means means(List<DayInput> days) {
        Means m = new Means();
        m.days = days.size();
        m.recovery = mean(days, d -> srssMean(d, true));
        m.stress = mean(days, d -> srssMean(d, false));
        m.hrv = mean(days, d -> d.hrvRmssd);
        m.restingHr = mean(days, d -> d.restingHr);
        m.sleepMinutes = mean(days, d -> d.sleepMinutes == null ? null : d.sleepMinutes.doubleValue());
        return m;
    }

    @Nullable
    private static Double srssMean(DayInput d, boolean recovery) {
        double sum = 0;
        int n = 0;
        for (Map.Entry<KebItem, Integer> e : d.keb.entrySet()) {
            if (e.getKey().isRecovery == recovery && e.getValue() != null) {
                sum += e.getValue();
                n++;
            }
        }
        return n == 0 ? null : sum / n;
    }

    private interface Value {
        @Nullable
        Double of(DayInput d);
    }

    @Nullable
    private static Double mean(List<DayInput> days, Value value) {
        double sum = 0;
        int n = 0;
        for (DayInput d : days) {
            Double v = value.of(d);
            if (v != null) {
                sum += v;
                n++;
            }
        }
        return n == 0 ? null : sum / n;
    }
}
