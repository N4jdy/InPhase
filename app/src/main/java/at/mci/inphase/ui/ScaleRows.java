package at.mci.inphase.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;

import at.mci.inphase.R;
import at.mci.inphase.health.status.KebItem;

/** Builds questionnaire rows: a label and a 0-6 toggle group (SRSS daily, ARSS weekly). */
public final class ScaleRows {

    private ScaleRows() {
    }

    /** Adds a label and a 0-6 toggle group to [container] and returns the group. */
    public static MaterialButtonToggleGroup add(LinearLayout container, CharSequence label, boolean first) {
        Context context = container.getContext();
        int dp = Math.round(context.getResources().getDisplayMetrics().density);

        TextView tvLabel = new TextView(context);
        tvLabel.setText(label);
        tvLabel.setTextSize(15);
        tvLabel.setTypeface(tvLabel.getTypeface(), Typeface.BOLD);
        tvLabel.setTextColor(context.getColor(R.color.text_dark));
        tvLabel.setPadding(0, first ? 0 : 14 * dp, 0, 6 * dp);
        container.addView(tvLabel);

        MaterialButtonToggleGroup group = new MaterialButtonToggleGroup(context);
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        for (int value = KebItem.MIN; value <= KebItem.MAX; value++) {
            MaterialButton button = new MaterialButton(context, null,
                    com.google.android.material.R.attr.materialButtonOutlinedStyle);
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
        return group;
    }

    /** Green sub-heading, e.g. the scale name above its ARSS items. */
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
