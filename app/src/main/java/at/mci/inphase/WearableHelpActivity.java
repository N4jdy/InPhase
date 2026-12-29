package at.mci.inphase;

import android.content.ActivityNotFoundException;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.ChipGroup;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import at.mci.inphase.health.HealthConnectManager;
import at.mci.inphase.health.WearableSources;

/**
 * "Vitals not showing?": checks each step from the watch app to InPhase on this phone
 * (Health Connect, InPhase's permissions, which values arrive from which app) and explains
 * how to set it up.
 */
public class WearableHelpActivity extends AppCompatActivity {

    private static final int DAYS = 7;

    private HealthConnectManager healthConnect;
    private LinearLayout layoutChecks;
    private MaterialButton btnAllow, btnOpenHc, btnRecheck;
    private ActivityResultLauncher<Set<String>> permissionLauncher;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_wearable_help);

        MaterialToolbar toolbar = findViewById(R.id.topAppBar);
        toolbar.setNavigationOnClickListener(v -> finish());

        healthConnect = new HealthConnectManager(this);
        layoutChecks = findViewById(R.id.layoutHelpChecks);
        btnAllow = findViewById(R.id.btnHelpAllow);
        btnOpenHc = findViewById(R.id.btnHelpOpenHc);
        btnRecheck = findViewById(R.id.btnHelpRecheck);
        buildSteps(findViewById(R.id.layoutHelpSteps));
        buildBrands(findViewById(R.id.layoutHelpBrands));
        buildTips(findViewById(R.id.layoutHelpTips));

        permissionLauncher = registerForActivityResult(
                HealthConnectManager.permissionContract(), granted -> runCheck());
        btnAllow.setOnClickListener(v -> permissionLauncher.launch(HealthConnectManager.REQUESTED_PERMISSIONS));
        btnOpenHc.setOnClickListener(v -> openHealthConnect());
        btnRecheck.setOnClickListener(v -> runCheck());
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Also after coming back from Health Connect or the watch app
        runCheck();
    }

    private void runCheck() {
        layoutChecks.removeAllViews();
        btnAllow.setVisibility(View.GONE);
        btnRecheck.setEnabled(false);
        addRow(Mark.WAIT, getString(R.string.wearable_help_checking), null);

        int status = healthConnect.getStatus();
        if (status != HealthConnectManager.STATUS_AVAILABLE) {
            layoutChecks.removeAllViews();
            addRow(Mark.FAIL, getString(status == HealthConnectManager.STATUS_UPDATE_REQUIRED
                    ? R.string.wearable_help_hc_update : R.string.wearable_help_hc_missing), null);
            btnOpenHc.setVisibility(View.GONE);
            btnRecheck.setEnabled(true);
            return;
        }
        btnOpenHc.setVisibility(View.VISIBLE);

        healthConnect.getGrantedPermissions().whenComplete((granted, error) -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            boolean allowed = granted != null && granted.containsAll(HealthConnectManager.READ_PERMISSIONS);
            if (!allowed) {
                layoutChecks.removeAllViews();
                addRow(Mark.OK, getString(R.string.wearable_help_hc_ok), null);
                addRow(Mark.FAIL, getString(R.string.wearable_help_perm_missing), null);
                btnAllow.setVisibility(View.VISIBLE);
                btnRecheck.setEnabled(true);
                return;
            }
            healthConnect.diagnose(DAYS).whenComplete((diagnosis, readError) -> runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                layoutChecks.removeAllViews();
                addRow(Mark.OK, getString(R.string.wearable_help_hc_ok), null);
                addRow(Mark.OK, getString(R.string.wearable_help_perm_ok), null);
                if (readError != null || diagnosis == null || diagnosis.error != null) {
                    String message = diagnosis != null && diagnosis.error != null ? diagnosis.error
                            : String.valueOf(readError);
                    addRow(Mark.FAIL, getString(R.string.wearable_help_read_error, message), null);
                } else {
                    addType(R.string.wearable_help_type_rhr, diagnosis.restingHr);
                    addType(R.string.wearable_help_type_hrv, diagnosis.hrv);
                    addType(R.string.wearable_help_type_sleep, diagnosis.sleep);
                    if (diagnosis.heartRate == null) {
                        addRow(Mark.WARN, getString(R.string.wearable_help_type_hr),
                                getString(R.string.wearable_help_hr_not_allowed));
                        btnAllow.setVisibility(View.VISIBLE);
                    } else {
                        addType(R.string.wearable_help_type_hr, diagnosis.heartRate);
                    }
                }
                btnRecheck.setEnabled(true);
            }));
        }));
    }

    private void addType(int titleRes, @Nullable HealthConnectManager.TypeReport report) {
        if (report == null || report.count == 0) {
            addRow(Mark.WARN, getString(titleRes), getString(R.string.wearable_help_type_none));
            return;
        }
        List<String> apps = new ArrayList<>();
        for (Map.Entry<String, Integer> e : report.sources.entrySet()) {
            apps.add(WearableSources.appName(this, e.getKey()) + " (" + e.getValue() + ")");
        }
        addRow(Mark.OK, getString(titleRes), getResources().getQuantityString(
                R.plurals.wearable_help_type_found, report.count, report.count,
                TextUtils.join(", ", apps), formatTime(report.latest)));
    }

    private String formatTime(@Nullable java.time.Instant time) {
        if (time == null) return getString(R.string.settings_value_missing);
        ZonedDateTime local = time.atZone(ZoneId.systemDefault());
        LocalDate day = local.toLocalDate();
        String clock = local.format(DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH));
        if (day.equals(LocalDate.now())) return "today " + clock;
        if (day.equals(LocalDate.now().minusDays(1))) return "yesterday " + clock;
        return local.format(DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.ENGLISH));
    }

    private enum Mark { OK, WARN, FAIL, WAIT }

    private void addRow(Mark mark, String title, @Nullable String detail) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(8), 0, dp(4));

        TextView icon = new TextView(this);
        icon.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        icon.setMinWidth(dp(28));
        icon.setTypeface(icon.getTypeface(), android.graphics.Typeface.BOLD);
        switch (mark) {
            case OK:
                icon.setText("✓");
                icon.setTextColor(ContextCompat.getColor(this, R.color.forest_green));
                break;
            case WARN:
                icon.setText("!");
                icon.setTextColor(ContextCompat.getColor(this, R.color.warning_text));
                break;
            case FAIL:
                icon.setText("✗");
                icon.setTextColor(ContextCompat.getColor(this, R.color.error_color));
                break;
            default:
                icon.setText("…");
                icon.setTextColor(ContextCompat.getColor(this, R.color.text_light_gray));
        }
        row.addView(icon);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tvTitle.setTextColor(ContextCompat.getColor(this, R.color.text_dark));
        texts.addView(tvTitle);
        if (detail != null) {
            TextView tvDetail = new TextView(this);
            tvDetail.setText(detail);
            tvDetail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            tvDetail.setTextColor(ContextCompat.getColor(this, R.color.text_light_gray));
            texts.addView(tvDetail);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        layoutChecks.addView(row);
    }

    // ---- Static help: setup steps, one expandable row per watch brand, tips ----

    /** How much of a value a brand shares with Health Connect. */
    private enum Share { YES, PARTLY, NO }

    private static final class Brand {
        final String name;
        final int pathRes, noteRes;
        final Share sleep, restingHr, hrv, heartRate;

        Brand(String name, int pathRes, int noteRes, Share sleep, Share restingHr, Share hrv, Share heartRate) {
            this.name = name;
            this.pathRes = pathRes;
            this.noteRes = noteRes;
            this.sleep = sleep;
            this.restingHr = restingHr;
            this.hrv = hrv;
            this.heartRate = heartRate;
        }
    }

    // What each app shares with Health Connect, as of 2026; can change with app updates
    private static final Brand[] BRANDS = {
            new Brand("COROS", R.string.wearable_help_coros_path, R.string.wearable_help_coros_note,
                    Share.YES, Share.PARTLY, Share.PARTLY, Share.YES),
            new Brand("WHOOP", R.string.wearable_help_whoop_path, R.string.wearable_help_whoop_note,
                    Share.YES, Share.PARTLY, Share.NO, Share.YES),
            new Brand("Garmin", R.string.wearable_help_garmin_path, R.string.wearable_help_garmin_note,
                    Share.YES, Share.PARTLY, Share.NO, Share.YES),
            new Brand("Polar", R.string.wearable_help_polar_path, R.string.wearable_help_polar_note,
                    Share.YES, Share.PARTLY, Share.NO, Share.PARTLY),
            new Brand("Suunto", R.string.wearable_help_suunto_path, R.string.wearable_help_suunto_note,
                    Share.NO, Share.NO, Share.NO, Share.YES),
    };

    private void buildSteps(LinearLayout container) {
        int[][] steps = {
                {R.string.wearable_help_step1_title, R.string.wearable_help_step1_body},
                {R.string.wearable_help_step2_title, R.string.wearable_help_step2_body},
                {R.string.wearable_help_step3_title, R.string.wearable_help_step3_body},
                {R.string.wearable_help_step4_title, R.string.wearable_help_step4_body},
        };
        for (int i = 0; i < steps.length; i++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(10), 0, 0);

            TextView number = new TextView(this);
            number.setText(String.valueOf(i + 1));
            number.setGravity(android.view.Gravity.CENTER);
            number.setTextColor(ContextCompat.getColor(this, R.color.white));
            number.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            number.setTypeface(Typeface.DEFAULT_BOLD);
            number.setBackgroundResource(R.drawable.bg_help_step_number);
            LinearLayout.LayoutParams numberParams = new LinearLayout.LayoutParams(dp(28), dp(28));
            numberParams.setMarginEnd(dp(14));
            row.addView(number, numberParams);

            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.addView(text(getString(steps[i][0]), 15, R.color.text_dark, true));
            texts.addView(text(getString(steps[i][1]), 13, R.color.text_light_gray, false));
            row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            container.addView(row);
        }
    }

    private void buildBrands(LinearLayout container) {
        for (int i = 0; i < BRANDS.length; i++) {
            Brand brand = BRANDS[i];
            if (i > 0) {
                View divider = new View(this);
                divider.setBackgroundColor(ContextCompat.getColor(this, R.color.pastel_green));
                container.addView(divider, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));
            }

            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setPadding(0, dp(12), 0, dp(12));

            LinearLayout header = new LinearLayout(this);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(android.view.Gravity.CENTER_VERTICAL);
            header.addView(text(brand.name, 16, R.color.text_dark, true),
                    new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            ImageView chevron = new ImageView(this);
            chevron.setImageResource(R.drawable.ic_chevron_right);
            chevron.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.text_light_gray)));
            header.addView(chevron, new LinearLayout.LayoutParams(dp(24), dp(24)));
            item.addView(header);

            ChipGroup chips = new ChipGroup(this);
            chips.setChipSpacingHorizontal(dp(6));
            chips.setChipSpacingVertical(dp(6));
            chips.addView(chip(R.string.wearable_help_chip_sleep, brand.sleep));
            chips.addView(chip(R.string.wearable_help_chip_rhr, brand.restingHr));
            chips.addView(chip(R.string.wearable_help_chip_hrv, brand.hrv));
            chips.addView(chip(R.string.wearable_help_chip_hr, brand.heartRate));
            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            chipParams.topMargin = dp(8);
            item.addView(chips, chipParams);

            LinearLayout details = new LinearLayout(this);
            details.setOrientation(LinearLayout.VERTICAL);
            details.setVisibility(View.GONE);
            TextView whereLabel = text(getString(R.string.wearable_help_where), 12, R.color.text_light_gray, true);
            whereLabel.setPadding(0, dp(12), 0, dp(2));
            details.addView(whereLabel);
            details.addView(text(getString(brand.pathRes), 14, R.color.forest_green, true));
            TextView note = text(getString(brand.noteRes), 13, R.color.text_dark, false);
            note.setPadding(0, dp(8), 0, 0);
            details.addView(note);
            item.addView(details);

            item.setClickable(true);
            item.setFocusable(true);
            TypedValue ripple = new TypedValue();
            getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
            item.setForeground(ContextCompat.getDrawable(this, ripple.resourceId));
            item.setOnClickListener(v -> {
                boolean open = details.getVisibility() != View.VISIBLE;
                details.setVisibility(open ? View.VISIBLE : View.GONE);
                chevron.animate().rotation(open ? 90f : 0f).setDuration(150).start();
            });
            container.addView(item);
        }
    }

    private void buildTips(LinearLayout container) {
        int[][] tips = {
                {R.string.wearable_help_tip_new_title, R.string.wearable_help_tip_new_body},
                {R.string.wearable_help_tip_check_title, R.string.wearable_help_tip_check_body},
                {R.string.wearable_help_tip_manual_title, R.string.wearable_help_tip_manual_body},
                {R.string.wearable_help_tip_estimate_title, R.string.wearable_help_tip_estimate_body},
                {R.string.wearable_help_tip_sources_title, R.string.wearable_help_tip_sources_body},
                {R.string.wearable_help_tip_battery_title, R.string.wearable_help_tip_battery_body},
                {R.string.wearable_help_tip_privacy_title, R.string.wearable_help_tip_privacy_body},
        };
        for (int[] tip : tips) {
            TextView title = text(getString(tip[0]), 14, R.color.text_dark, true);
            title.setPadding(0, dp(12), 0, dp(2));
            container.addView(title);
            container.addView(text(getString(tip[1]), 13, R.color.text_light_gray, false));
        }
    }

    private TextView chip(int labelRes, Share share) {
        TextView chip = new TextView(this);
        String mark;
        int bg, fg;
        switch (share) {
            case YES:
                mark = "✓ ";
                bg = R.color.pastel_green_light;
                fg = R.color.forest_green;
                break;
            case PARTLY:
                mark = "~ ";
                bg = R.color.help_chip_partly_bg;
                fg = R.color.warning_text;
                break;
            default:
                mark = "✗ ";
                bg = R.color.help_chip_no_bg;
                fg = R.color.text_light_gray;
        }
        chip.setText(mark + getString(labelRes));
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        chip.setTypeface(Typeface.DEFAULT_BOLD);
        chip.setTextColor(ContextCompat.getColor(this, fg));
        chip.setBackgroundResource(R.drawable.bg_help_chip);
        chip.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, bg)));
        chip.setPadding(dp(10), dp(4), dp(10), dp(4));
        return chip;
    }

    private TextView text(String value, int sizeSp, int colorRes, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(value);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        tv.setTextColor(ContextCompat.getColor(this, colorRes));
        tv.setLineSpacing(dp(2), 1f);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void openHealthConnect() {
        try {
            startActivity(healthConnect.settingsIntent());
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.settings_wearable_unavailable, Toast.LENGTH_SHORT).show();
        }
    }
}
