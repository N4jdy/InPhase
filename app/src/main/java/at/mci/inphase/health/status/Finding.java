package at.mci.inphase.health.status;

import java.util.Locale;

/** A single notable value, e.g. "HRV 14% below 4-week average". */
public class Finding {

    public final Domain domain;
    public final String label;       // e.g. "HRV" or "Muscular Stress"
    public final StatusLevel level;
    public final String text;        // ready-made sentence for the UI and dailyStatus.reasons

    public Finding(Domain domain, String label, StatusLevel level, String text) {
        this.domain = domain;
        this.label = label;
        this.level = level;
        this.text = text;
    }

    static Finding vital(VitalMetric metric, double relativeWorse, StatusLevel level) {
        String direction = metric.lowerIsWorse ? "below" : "above";
        String text = String.format(Locale.ENGLISH, "%s %.0f%% %s 4-week average (3-day average)",
                metric.label, Math.abs(relativeWorse) * 100, direction);
        return new Finding(Domain.VITAL, metric.label, level, text);
    }

    static Finding keb(KebItem item, double pointsWorse, StatusLevel level) {
        String direction = item.isRecovery ? "lower" : "higher";
        String text = String.format(Locale.ENGLISH, "%s %.1f points %s than usual",
                item.label, pointsWorse, direction);
        return new Finding(Domain.SUBJECTIVE, item.label, level, text);
    }

    static Finding load(double ratio, StatusLevel level) {
        String text = String.format(Locale.ENGLISH, "Load ratio 7 days / 28 days = %.2f", ratio);
        return new Finding(Domain.LOAD, "Load", level, text);
    }
}
