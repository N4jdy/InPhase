package at.mci.inphase.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import at.mci.inphase.R;
import at.mci.inphase.health.status.StatusCalculator.SeriesPoint;
import at.mci.inphase.health.status.StatusLevel;

/**
 * Small daily chart for the statistics page: the athlete's values as dots (or bars),
 * her 4-week average as a dashed line and her usual range as a shaded band.
 * Each dot is coloured with the status level of that day.
 */
public class TrendChartView extends View {

    /** Formats a value for the y-axis labels. */
    public interface Formatter {
        String format(double value);
    }

    private final List<SeriesPoint> points = new ArrayList<>();
    private double bandRelative;
    private double bandAbsolute;
    private boolean bars;
    /** Fixed y range (e.g. 0-6 for questionnaire scales); null = fit to the data */
    @Nullable private Double fixedMin;
    @Nullable private Double fixedMax;
    private Formatter formatter = v -> String.format(Locale.ENGLISH, "%.0f", v);

    private final Paint bandPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint baselinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;

    // Reused while drawing (no allocations in onDraw)
    private final Path baselinePath = new Path();
    private final Path linePath = new Path();
    private final Path bandPath = new Path();
    private final RectF barRect = new RectF();
    private static final DateTimeFormatter DAY_FORMAT = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);

    public TrendChartView(Context context) {
        this(context, null);
    }

    public TrendChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;

        bandPaint.setStyle(Paint.Style.FILL);
        bandPaint.setColor(ContextCompat.getColor(context, R.color.status_green_bg));

        baselinePaint.setStyle(Paint.Style.STROKE);
        baselinePaint.setStrokeWidth(1.5f * dp);
        baselinePaint.setColor(ContextCompat.getColor(context, R.color.forest_green));
        baselinePaint.setPathEffect(new DashPathEffect(new float[]{5 * dp, 4 * dp}, 0));

        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(1.5f * dp);
        linePaint.setColor(ContextCompat.getColor(context, R.color.pastel_green));

        dotPaint.setStyle(Paint.Style.FILL);

        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setStrokeWidth(dp);
        gridPaint.setColor(ContextCompat.getColor(context, R.color.pastel_green_light));

        labelPaint.setColor(ContextCompat.getColor(context, R.color.text_light_gray));
        labelPaint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10, getResources().getDisplayMetrics()));
    }

    /**
     * @param bandRelative usual range as a fraction of the average (0.05 = ±5%), or 0
     * @param bandAbsolute usual range in units of the value (e.g. ±1 point), or 0
     * @param bars         draw bars from zero instead of dots and a line (training load)
     */
    public void setData(List<SeriesPoint> data, double bandRelative, double bandAbsolute, boolean bars, Formatter formatter) {
        points.clear();
        points.addAll(data);
        this.bandRelative = bandRelative;
        this.bandAbsolute = bandAbsolute;
        this.bars = bars;
        if (formatter != null) this.formatter = formatter;
        invalidate();
    }

    /** Uses a fixed y range instead of fitting it to the data. */
    public void setFixedRange(double min, double max) {
        fixedMin = min;
        fixedMax = max;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = resolveSize(Math.round(130 * dp), heightMeasureSpec);
        setMeasuredDimension(width, height);
    }

    private double band(double baseline) {
        return bandAbsolute > 0 ? bandAbsolute : baseline * bandRelative;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (points.isEmpty()) return;

        // Value range including the band, so the shading is always fully visible
        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;
        for (SeriesPoint p : points) {
            if (p.value != null) {
                min = Math.min(min, p.value);
                max = Math.max(max, p.value);
            }
            if (p.baseline != null) {
                min = Math.min(min, p.baseline - band(p.baseline));
                max = Math.max(max, p.baseline + band(p.baseline));
            }
        }
        if (min == Double.MAX_VALUE) return; // nothing to draw; the card shows a hint
        if (bars) min = 0;
        if (max - min < 1e-6) {
            max += 1;
            min = bars ? 0 : min - 1;
        }
        if (fixedMin != null && fixedMax != null) {
            min = fixedMin;
            max = fixedMax;
        } else {
            double pad = (max - min) * 0.1;
            if (!bars) min -= pad;
            max += pad;
        }

        float left = 40 * dp;
        float right = getWidth() - 6 * dp;
        float top = 8 * dp;
        float bottom = getHeight() - 20 * dp;
        int n = points.size();
        float slot = (right - left) / n;

        // Grid lines and y labels at min and max
        canvas.drawLine(left, top, right, top, gridPaint);
        canvas.drawLine(left, bottom, right, bottom, gridPaint);
        labelPaint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(formatter.format(max), left - 6 * dp, top + 4 * dp, labelPaint);
        canvas.drawText(formatter.format(min), left - 6 * dp, bottom, labelPaint);

        // Usual range: shaded band around the rolling 4-week average
        if (bandRelative > 0 || bandAbsolute > 0) {
            drawBand(canvas, min, max, top, bottom, left, slot);
        }

        // 4-week average (dashed)
        Path baseline = baselinePath;
        baseline.reset();
        boolean open = false;
        for (int i = 0; i < n; i++) {
            SeriesPoint p = points.get(i);
            if (p.baseline == null) {
                open = false;
                continue;
            }
            float x = left + slot * (i + 0.5f);
            float y = y(p.baseline, min, max, top, bottom);
            if (open) baseline.lineTo(x, y);
            else baseline.moveTo(x, y);
            open = true;
        }

        if (bars) {
            for (int i = 0; i < n; i++) {
                SeriesPoint p = points.get(i);
                if (p.value == null || p.value <= 0) continue;
                float cx = left + slot * (i + 0.5f);
                float half = Math.max(1.5f * dp, slot * 0.32f);
                dotPaint.setColor(color(p.level));
                barRect.set(cx - half, y(p.value, min, max, top, bottom), cx + half, bottom);
                canvas.drawRoundRect(barRect,
                        2 * dp, 2 * dp, dotPaint);
            }
            canvas.drawPath(baseline, baselinePaint);
        } else {
            canvas.drawPath(baseline, baselinePaint);
            Path line = linePath;
            line.reset();
            open = false;
            for (int i = 0; i < n; i++) {
                SeriesPoint p = points.get(i);
                if (p.value == null) {
                    open = false;
                    continue;
                }
                float x = left + slot * (i + 0.5f);
                float y = y(p.value, min, max, top, bottom);
                if (open) line.lineTo(x, y);
                else line.moveTo(x, y);
                open = true;
            }
            canvas.drawPath(line, linePaint);
            float radius = Math.min(3.5f * dp, slot * 0.4f);
            for (int i = 0; i < n; i++) {
                SeriesPoint p = points.get(i);
                if (p.value == null) continue;
                dotPaint.setColor(color(p.level));
                canvas.drawCircle(left + slot * (i + 0.5f), y(p.value, min, max, top, bottom), radius, dotPaint);
            }
        }

        // x labels: first day and today

        float labelY = getHeight() - 4 * dp;
        labelPaint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(points.get(0).date.format(DAY_FORMAT), left, labelY, labelPaint);
        labelPaint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(getContext().getString(R.string.stats_axis_today), right, labelY, labelPaint);
    }

    private void drawBand(Canvas canvas, double min, double max, float top, float bottom, float left, float slot) {
        int n = points.size();
        int i = 0;
        while (i < n) {
            if (points.get(i).baseline == null) {
                i++;
                continue;
            }
            int start = i;
            while (i < n && points.get(i).baseline != null) i++;
            int end = i - 1;

            Path path = bandPath;
            path.reset();
            for (int k = start; k <= end; k++) {
                double b = points.get(k).baseline;
                float x = left + slot * (k + (k == start ? 0f : 0.5f));
                if (k == end) x = left + slot * (k + 1f);
                float y = y(b + band(b), min, max, top, bottom);
                if (k == start) path.moveTo(x, y);
                else path.lineTo(x, y);
            }
            for (int k = end; k >= start; k--) {
                double b = points.get(k).baseline;
                float x = left + slot * (k + (k == end ? 1f : 0.5f));
                if (k == start) x = left + slot * k;
                path.lineTo(x, y(b - band(b), min, max, top, bottom));
            }
            path.close();
            canvas.drawPath(path, bandPaint);
        }
    }

    private static float y(double value, double min, double max, float top, float bottom) {
        return (float) (bottom - (value - min) / (max - min) * (bottom - top));
    }

    private int color(StatusLevel level) {
        switch (level) {
            case GREEN: return ContextCompat.getColor(getContext(), R.color.status_green);
            case YELLOW: return ContextCompat.getColor(getContext(), R.color.status_yellow);
            case RED: return ContextCompat.getColor(getContext(), R.color.status_red);
            default: return ContextCompat.getColor(getContext(), R.color.status_grey);
        }
    }
}
