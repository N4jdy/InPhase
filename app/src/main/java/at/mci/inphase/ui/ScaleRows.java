package at.mci.inphase.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;

import at.mci.inphase.R;
import at.mci.inphase.health.status.KebItem;

/** Builds questionnaire rows: a label, optional examples, a 0-6 toggle group and its anchors. */
public final class ScaleRows {

    private ScaleRows() {
    }

    /**
     * Adds a label, the example adjectives (if any), a 0-6 toggle group and, with [anchors],
     * the scale anchors below it. Returns the toggle group.
     */
    public static MaterialButtonToggleGroup add(LinearLayout container, CharSequence label,
                                                @Nullable CharSequence examples, boolean anchors, boolean first) {
        Context context = container.getContext();
        int dp = Math.round(context.getResources().getDisplayMetrics().density);
        boolean hasExamples = examples != null && examples.length() > 0;

        TextView tvLabel = new TextView(context);
        tvLabel.setText(label);
        tvLabel.setTextSize(15);
        tvLabel.setTypeface(tvLabel.getTypeface(), Typeface.BOLD);
        tvLabel.setTextColor(context.getColor(R.color.text_dark));
        tvLabel.setPadding(0, first ? 0 : 18 * dp, 0, hasExamples ? 2 * dp : 6 * dp);
        container.addView(tvLabel);

        if (hasExamples) {
            TextView tvExamples = new TextView(context);
            tvExamples.setText(examples);
            tvExamples.setTextSize(13);
            tvExamples.setTypeface(tvExamples.getTypeface(), Typeface.ITALIC);
            tvExamples.setTextColor(context.getColor(R.color.text_light_gray));
            tvExamples.setPadding(0, 0, 0, 8 * dp);
            container.addView(tvExamples);
        }

        MaterialButtonToggleGroup group = new MaterialButtonToggleGroup(context);
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        for (int value = KebItem.MIN; value <= KebItem.MAX; value++) {
            MaterialButton button = new MaterialButton(context);
            button.setId(View.generateViewId());
            ToggleStyle.apply(button);
            button.setText(String.valueOf(value));
            button.setTag(value);
            button.setMinWidth(0);
            button.setMinimumWidth(0);
            button.setPadding(0, 0, 0, 0);
            group.addView(button, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        group.setContentDescription(label);
        container.addView(group, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (anchors) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, 4 * dp, 0, 0);
            row.addView(anchor(context, R.string.srss_anchor_low, Gravity.START),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(anchor(context, R.string.srss_anchor_high, Gravity.END),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            container.addView(row);
        }
        return group;
    }

    private static TextView anchor(Context context, int text, int gravity) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextSize(11);
        tv.setGravity(gravity);
        tv.setTextColor(context.getColor(R.color.text_light_gray));
        return tv;
    }

    /** A row of single-choice buttons, e.g. available / sick / injured. Tags are the values. */
    public static MaterialButtonToggleGroup addChoices(LinearLayout container, CharSequence[] labels,
                                                       Object[] values, int checkedIndex) {
        Context context = container.getContext();
        int dp = Math.round(context.getResources().getDisplayMetrics().density);
        MaterialButtonToggleGroup group = new MaterialButtonToggleGroup(context);
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        for (int i = 0; i < labels.length; i++) {
            MaterialButton button = new MaterialButton(context);
            button.setId(View.generateViewId());
            ToggleStyle.apply(button);
            button.setText(labels[i]);
            button.setTag(values[i]);
            button.setTextSize(13);
            button.setMinWidth(0);
            button.setMinimumWidth(0);
            button.setPadding(2 * dp, 0, 2 * dp, 0);
            group.addView(button, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (i == checkedIndex) group.check(button.getId());
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = 8 * dp;
        container.addView(group, params);
        return group;
    }

    /** Tag of the checked button, or null. */
    @Nullable
    public static Object checkedTag(MaterialButtonToggleGroup group) {
        int checkedId = group.getCheckedButtonId();
        return checkedId == View.NO_ID ? null : group.findViewById(checkedId).getTag();
    }

    /** Checks the button whose tag equals [value], if there is one. */
    public static void checkTag(MaterialButtonToggleGroup group, Object value) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (value.equals(child.getTag())) group.check(child.getId());
        }
    }

    /** Green sub-heading, e.g. "Recovery" above the recovery items. */
    public static void addHeading(LinearLayout container, CharSequence text, boolean first) {
        Context context = container.getContext();
        int dp = Math.round(context.getResources().getDisplayMetrics().density);
        TextView heading = new TextView(context);
        heading.setText(text);
        heading.setTextSize(13);
        heading.setAllCaps(true);
        heading.setLetterSpacing(0.05f);
        heading.setTypeface(heading.getTypeface(), Typeface.BOLD);
        heading.setTextColor(context.getColor(R.color.forest_green));
        heading.setPadding(0, first ? 0 : 24 * dp, 0, 0);
        container.addView(heading);
    }

    /** Small grey line, e.g. the scale anchors. */
    public static void addNote(LinearLayout container, CharSequence text) {
        Context context = container.getContext();
        int dp = Math.round(context.getResources().getDisplayMetrics().density);
        TextView note = new TextView(context);
        note.setText(text);
        note.setTextSize(12);
        note.setTextColor(context.getColor(R.color.text_light_gray));
        note.setPadding(0, 12 * dp, 0, 0);
        container.addView(note);
    }

    /** Selected value, or null if nothing is selected. */
    @Nullable
    public static Integer selected(MaterialButtonToggleGroup group) {
        int checkedId = group.getCheckedButtonId();
        if (checkedId == View.NO_ID) return null;
        Object tag = group.findViewById(checkedId).getTag();
        return tag instanceof Integer ? (Integer) tag : null;
    }

    /** Checks the button for [value], if there is one. */
    public static void select(MaterialButtonToggleGroup group, int value) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (Integer.valueOf(value).equals(child.getTag())) group.check(child.getId());
        }
    }
}
