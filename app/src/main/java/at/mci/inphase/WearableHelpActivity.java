package at.mci.inphase;

import android.content.ActivityNotFoundException;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;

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
        ((TextView) findViewById(R.id.tvHelpSetup)).setText(R.string.wearable_help_setup_body);
        ((TextView) findViewById(R.id.tvHelpTips)).setText(R.string.wearable_help_tips_body);

        permissionLauncher = registerForActivityResult(
                HealthConnectManager.permissionContract(), granted -> runCheck());
        btnAllow.setOnClickListener(v -> permissionLauncher.launch(HealthConnectManager.READ_PERMISSIONS));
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
