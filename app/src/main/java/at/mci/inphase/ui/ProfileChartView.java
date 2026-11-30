package at.mci.inphase.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import at.mci.inphase.R;
import at.mci.inphase.health.status.KebItem;
import at.mci.inphase.health.status.StatusLevel;

/**
 * Evaluation plot of one SRSS check-in, laid out like the KEB form: one row per dimension with
 * the 0-6 scale, the answer as a coloured dot, the personal average as a dashed mark and the usual
 * range (average ± band) shaded. The dots of each block are joined into a profile line.
 */
public class ProfileChartView extends View {

    /** One dimension of the profile. */
    public static final class Row {
        public final String label;
        @Nullable public final Double value;
        @Nullable public final Double baseline;
        public final StatusLevel level;
        public final boolean recovery;

        public Row(String label, @Nullable Double value, @Nullable Double baseline, StatusLevel level, boolean recovery) {
            this.label = label;
            this.value = value;
            this.baseline = baseline;
            this.level = level;
            this.recovery = recovery;
        }
    }

    private static final String[] SCALE_NUMBERS = {"0", "1", "2", "3", "4", "5", "6"};
    private static final float AXIS_HEIGHT = 20f;
    private static final float HEADER_HEIGHT = 28f;
    private static final float ROW_HEIGHT = 36f;
    private static final float VALUE_WIDTH = 30f;

    private final List<Row> rows = new ArrayList<>();
    private final List<CharSequence> fittedLabels = new ArrayList<>();
    private final List<String> valueTexts = new ArrayList<>();
    private float[] rowCenters = new float[0];
    private float[] headerBaselines = new float[0];
    private String[] headerTexts = new String[0];
    private double band;
    private String recoveryTitle = "";
    private String stressTitle = "";

    private final float dp;
    private final TextPaint labelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint headerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bandPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint baselinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint profilePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path profilePath = new Path();
    private final RectF bandRect = new RectF();

    public ProfileChartView(Context context) {
        this(context, null);
    }

    public ProfileChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;

        labelPaint.setColor(ContextCompat.getColor(context, R.color.text_dark));
        labelPaint.setTextSize(sp(12.5f));

        headerPaint.setColor(ContextCompat.getColor(context, R.color.forest_green));
        headerPaint.setTextSize(sp(12));
        headerPaint.setFakeBoldText(true);
        headerPaint.setLetterSpacing(0.05f);

        axisPaint.setColor(ContextCompat.getColor(context, R.color.text_light_gray));
        axisPaint.setTextSize(sp(10));
        axisPaint.setTextAlign(Paint.Align.CENTER);

        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeWidth(1.5f * dp);
        trackPaint.setColor(ContextCompat.getColor(context, R.color.pastel_green));

        tickPaint.setStyle(Paint.Style.FILL);
        tickPaint.setColor(ContextCompat.getColor(context, R.color.pastel_green));

        bandPaint.setStyle(Paint.Style.FILL);
        bandPaint.setColor(ContextCompat.getColor(context, R.color.status_green_bg));

        baselinePaint.setStyle(Paint.Style.STROKE);
        baselinePaint.setStrokeWidth(2f * dp);
        baselinePaint.setColor(ContextCompat.getColor(context, R.color.forest_green));
        baselinePaint.setPathEffect(new DashPathEffect(new float[]{3 * dp, 2.5f * dp}, 0));

        profilePaint.setStyle(Paint.Style.STROKE);
        profilePaint.setStrokeWidth(1.5f * dp);
        profilePaint.setColor(ContextCompat.getColor(context, R.color.text_light_gray));

        dotPaint.setStyle(Paint.Style.FILL);

        valuePaint.setColor(ContextCompat.getColor(context, R.color.text_dark));
        valuePaint.setTextSize(sp(13));
        valuePaint.setFakeBoldText(true);
        valuePaint.setTextAlign(Paint.Align.RIGHT);
    }

    private float sp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, getResources().getDisplayMetrics());
    }

    /**
     * @param data          rows in display order (recovery block, then stress block)
     * @param band          usual range around the average, in points (e.g. 1.0)
     * @param recoveryTitle heading above the recovery rows
     * @param stressTitle   heading above the stress rows
     */
    public void setData(List<Row> data, double band, String recoveryTitle, String stressTitle) {
        rows.clear();
        rows.addAll(data);
        this.band = band;
        this.recoveryTitle = recoveryTitle;
        this.stressTitle = stressTitle;

        valueTexts.clear();
        for (Row row : rows) {
            valueTexts.add(row.value == null ? "–" : String.format(Locale.ENGLISH, "%.0f", row.value));
        }

        // Vertical layout: axis, then per block a heading and its rows
        rowCenters = new float[rows.size()];
        List<Float> headers = new ArrayList<>();
        List<String> titles = new ArrayList<>();
        float y = AXIS_HEIGHT * dp;
        Boolean section = null;
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (section == null || section != row.recovery) {
                section = row.recovery;
                headers.add(y + 18 * dp);
                titles.add(row.recovery ? this.recoveryTitle : this.stressTitle);
                y += HEADER_HEIGHT * dp;
            }
            rowCenters[i] = y + ROW_HEIGHT * dp / 2f;
            y += ROW_HEIGHT * dp;
        }
        headerBaselines = new float[headers.size()];
        for (int i = 0; i < headers.size(); i++) headerBaselines[i] = headers.get(i);
        headerTexts = titles.toArray(new String[0]);

        fitLabels(getWidth());
        requestLayout();
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        float height = AXIS_HEIGHT * dp + 4 * dp;
        if (rowCenters.length > 0) height = rowCenters[rowCenters.length - 1] + ROW_HEIGHT * dp / 2f + 4 * dp;
        setMeasuredDimension(width, resolveSize(Math.round(height), heightMeasureSpec));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        fitLabels(w);
    }

    private float labelWidth(int width) {
        return width * 0.44f;
    }

    /** Shortens labels that do not fit (done here, not in onDraw, to avoid allocations while drawing). */
    private void fitLabels(int width) {
        fittedLabels.clear();
        float available = Math.max(0, labelWidth(width) - 6 * dp);
        for (Row row : rows) {
            fittedLabels.add(width == 0 ? row.label
                    : TextUtils.ellipsize(row.label, labelPaint, available, TextUtils.TruncateAt.END));
        }
    }

    private float scaleLeft() {
        return labelWidth(getWidth()) + 10 * dp;
    }

    private float scaleRight() {
        return getWidth() - VALUE_WIDTH * dp - 10 * dp;
    }

    private float xOf(double value) {
        double clamped = Math.max(KebItem.MIN, Math.min(KebItem.MAX, value));
        return (float) (scaleLeft() + (clamped - KebItem.MIN) / (KebItem.MAX - KebItem.MIN) * (scaleRight() - scaleLeft()));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (rows.isEmpty() || fittedLabels.size() != rows.size()) return;
        float left = scaleLeft();
        float right = scaleRight();

        // Scale numbers 0..6 on top
        for (int v = KebItem.MIN; v <= KebItem.MAX; v++) {
            canvas.drawText(SCALE_NUMBERS[v - KebItem.MIN], xOf(v), 13 * dp, axisPaint);
        }
        for (int i = 0; i < headerBaselines.length; i++) {
            canvas.drawText(headerTexts[i], 0, headerBaselines[i], headerPaint);
        }

        // Track, usual range and average per row
        float textOffset = labelPaint.getTextSize() / 3f;
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            float cy = rowCenters[i];
            canvas.drawText(fittedLabels.get(i), 0, fittedLabels.get(i).length(), 0, cy + textOffset, labelPaint);
            canvas.drawLine(left, cy, right, cy, trackPaint);
            for (int v = KebItem.MIN; v <= KebItem.MAX; v++) {
                canvas.drawCircle(xOf(v), cy, 2.5f * dp, tickPaint);
            }
            if (row.baseline != null) {
                bandRect.set(xOf(row.baseline - band), cy - 9 * dp, xOf(row.baseline + band), cy + 9 * dp);
                canvas.drawRoundRect(bandRect, 9 * dp, 9 * dp, bandPaint);
                float bx = xOf(row.baseline);
                canvas.drawLine(bx, cy - 11 * dp, bx, cy + 11 * dp, baselinePaint);
            }
            canvas.drawText(valueTexts.get(i), getWidth(), cy + textOffset, valuePaint);
        }

        // Profile line per block, then the dots on top
        profilePath.reset();
        boolean open = false;
        Boolean section = null;
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (section == null || section != row.recovery) {
                section = row.recovery;
                open = false;
            }
            if (row.value == null) {
                open = false;
                continue;
            }
            float x = xOf(row.value);
            if (open) profilePath.lineTo(x, rowCenters[i]);
            else profilePath.moveTo(x, rowCenters[i]);
            open = true;
        }
        canvas.drawPath(profilePath, profilePaint);

        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (row.value == null) continue;
            dotPaint.setColor(color(row.level));
            canvas.drawCircle(xOf(row.value), rowCenters[i], 7 * dp, dotPaint);
        }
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
