package at.mci.inphase.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;

import com.google.android.material.button.MaterialButton;

import at.mci.inphase.R;

/** InPhase look for buttons in a MaterialButtonToggleGroup that are created in code (green, not the Material purple). */
public final class ToggleStyle {

    private ToggleStyle() {
    }

    public static void apply(MaterialButton button) {
        Context context = button.getContext();
        int dp = Math.round(context.getResources().getDisplayMetrics().density);
        int[][] states = {{android.R.attr.state_checked}, {}};
        button.setBackgroundTintList(new ColorStateList(states, new int[]{
                context.getColor(R.color.forest_green), Color.TRANSPARENT}));
        button.setTextColor(new ColorStateList(states, new int[]{
                Color.WHITE, context.getColor(R.color.text_dark)}));
        button.setStrokeColor(ColorStateList.valueOf(context.getColor(R.color.pastel_green)));
        button.setStrokeWidth(dp);
        button.setRippleColor(ColorStateList.valueOf(context.getColor(R.color.mint_soft_bg)));
        button.setInsetTop(0);
        button.setInsetBottom(0);
    }
}
