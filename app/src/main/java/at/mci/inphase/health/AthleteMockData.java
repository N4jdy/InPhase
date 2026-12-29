package at.mci.inphase.health;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;

import androidx.annotation.Nullable;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import at.mci.inphase.health.status.DayInput;
import at.mci.inphase.health.status.KebItem;

/**
 * Generates realistic mock data for an athlete over a given number of days (e.g. 30-60 days).
 * Ensures sleep duration, period info, vitals, SRSS, and pain inputs are fully populated.
 */
public final class AthleteMockData {

    public static final String DEMO_EMAIL = "demo@inphase.app";
    public static final String MOCK_EMAIL = "mock@inphase.app";

    private static final String PREFS_NAME = "inphase_mock_data";
    private static final String KEY_MOCK_ENABLED = "mock_data_enabled";

    private AthleteMockData() {
    }

    public static boolean isMockAccount(@Nullable String email) {
        if (email == null) return false;
        String trimmed = email.trim().toLowerCase(java.util.Locale.ROOT);
        return trimmed.equals(DEMO_EMAIL) || trimmed.equals(MOCK_EMAIL);
    }

    /** The developer switch only works in debug builds, never for real users of a release. */
    public static boolean isExplicitlyEnabled(Context context) {
        boolean debuggable = (context.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        if (!debuggable) return false;
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_MOCK_ENABLED, false);
    }

    public static void setExplicitlyEnabled(Context context, boolean enabled) {
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_MOCK_ENABLED, enabled).apply();
    }

    /** Mock data only for the two demo accounts or with the developer switch of a debug build. */
    public static boolean isActive(Context context, @Nullable String userEmail) {
        return isMockAccount(userEmail) || isExplicitlyEnabled(context);
    }

    /**
     * True if mock values would be mixed into a real athlete's data (developer switch). Such a
     * status must never be sent to the coach.
     */
    public static boolean isFakeForRealAccount(Context context, @Nullable String userEmail) {
        return !isMockAccount(userEmail) && isExplicitlyEnabled(context);
    }

    /**
     * Fills missing fields in history with mock values, but only if mock data is active
     * ({@link #isActive}). Real athletes without data simply see empty charts.
     */
    public static List<DayInput> populateIfMockActive(Context context, @Nullable String userEmail, List<DayInput> realHistory, int days) {
        boolean active = isActive(context, userEmail);

        if (!active) {
            return realHistory;
        }

        // Generate complete mock history
        List<DayInput> mockList = generate(days);
        if (realHistory == null || realHistory.isEmpty()) {
            return mockList;
        }

        // Merge mock values into realHistory for any missing fields
        Map<LocalDate, DayInput> mockByDate = new HashMap<>();
        for (DayInput m : mockList) {
            mockByDate.put(m.date, m);
        }

        for (DayInput real : realHistory) {
            DayInput mock = mockByDate.get(real.date);
            if (mock == null) continue;

            if (real.restingHr == null) real.restingHr = mock.restingHr;
            if (real.hrvRmssd == null) real.hrvRmssd = mock.hrvRmssd;
            if (real.sleepMinutes == null) real.sleepMinutes = mock.sleepMinutes;
            if (real.load == null) real.load = mock.load;

            if (real.keb.isEmpty()) {
                real.keb.putAll(mock.keb);
            }

            if (real.cycleFlow == null) real.cycleFlow = mock.cycleFlow;
            if (real.periodStartDate == null) real.periodStartDate = mock.periodStartDate;
            if (real.physicalPain == null) real.physicalPain = mock.physicalPain;
        }

        return realHistory;
    }

    /** Generates a list of [days] DayInput objects from (today - days + 1) to today. */
    public static List<DayInput> generate(int days) {
        List<DayInput> history = new ArrayList<>();
        LocalDate today = LocalDate.now();
        LocalDate first = today.minusDays(days - 1L);

        // Period started 12 days ago in demo data
        LocalDate periodStart = today.minusDays(12);
        String periodStartStr = periodStart.toString();

        Random rand = new Random(42); // fixed seed for consistent, realistic demo curves

        for (LocalDate d = first; !d.isAfter(today); d = d.plusDays(1)) {
            DayInput day = new DayInput(d);

            // 1. Resting Heart Rate (52..62 bpm, baseline ~56)
            day.restingHr = 52.0 + rand.nextDouble() * 8.0;

            // 2. HRV RMSSD (50..78 ms, baseline ~62)
            day.hrvRmssd = 52.0 + rand.nextDouble() * 24.0;

            // 3. Sleep Duration (6.5 .. 8.5 hours in minutes)
            day.sleepMinutes = 390 + rand.nextInt(120);

            // 4. Training Load (RPE x mins): 0 on rest days, 150..450 on training days
            boolean isRestDay = (d.getDayOfWeek().getValue() % 3 == 0);
            day.load = isRestDay ? 0.0 : (150.0 + rand.nextInt(300));

            // 5. SRSS 8 items (0..6)
            // Recovery items (Physical, Mental, Emotional, Overall) -> 3..5
            day.keb.put(KebItem.PHYSICAL_PERFORMANCE, 3 + rand.nextInt(3));
            day.keb.put(KebItem.MENTAL_PERFORMANCE, 3 + rand.nextInt(3));
            day.keb.put(KebItem.EMOTIONAL_BALANCE, 4 + rand.nextInt(2));
            day.keb.put(KebItem.OVERALL_RECOVERY, 3 + rand.nextInt(3));

            // Stress items (Muscular, Lack of Activation, Emotional Imbalance, Overall) -> 1..3
            day.keb.put(KebItem.MUSCULAR_STRESS, 1 + rand.nextInt(3));
            day.keb.put(KebItem.LACK_OF_ACTIVATION, 1 + rand.nextInt(3));
            day.keb.put(KebItem.EMOTIONAL_IMBALANCE, 1 + rand.nextInt(2));
            day.keb.put(KebItem.OVERALL_STRESS, 1 + rand.nextInt(3));

            // 6. Cycle & Physical Pain (Period 12 days ago with higher cramps around period)
            long daysFromPeriod = Math.abs(java.time.temporal.ChronoUnit.DAYS.between(d, periodStart));
            if (d.equals(periodStart)) {
                day.cycleFlow = "Period";
                day.periodStartDate = periodStartStr;
                day.physicalPain = 4; // severe cramps on period start
            } else if (daysFromPeriod <= 2 && d.isAfter(periodStart)) {
                day.cycleFlow = "Period";
                day.periodStartDate = periodStartStr;
                day.physicalPain = 3;
            } else if (daysFromPeriod == 3 && d.isAfter(periodStart)) {
                day.cycleFlow = "Spotting";
                day.periodStartDate = periodStartStr;
                day.physicalPain = 1;
            } else {
                day.cycleFlow = "None";
                day.periodStartDate = periodStartStr;
                day.physicalPain = rand.nextInt(2); // 0 or 1
            }

            history.add(day);
        }

        return history;
    }
}