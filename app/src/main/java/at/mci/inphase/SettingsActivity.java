package at.mci.inphase;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

import at.mci.inphase.ui.ToggleStyle;
import at.mci.inphase.health.DailyStatusSync;
import at.mci.inphase.health.HealthConnectManager;
import at.mci.inphase.health.PrivacySettings;
import at.mci.inphase.health.WearableDay;
import at.mci.inphase.health.WearableSources;
import at.mci.inphase.health.status.Domain;
import at.mci.inphase.health.status.SharingLevel;

/**
 * Athlete settings. Wearable section: connect or disconnect Health Connect, see last night's
 * values and where they come from. Privacy section: per domain, how much the coach sees.
 * Debug builds also link to the Health Connect test tools.
 */
public class SettingsActivity extends AppCompatActivity {

    /** Debug-only test screen (app/src/debug); missing in release builds. */
    private static final String DEV_TOOLS_ACTIVITY = "at.mci.inphase.health.HealthConnectDebugActivity";

    private HealthConnectManager healthConnect;
    private ActivityResultLauncher<Set<String>> permissionLauncher;

    private TextView tvConnection, tvRhr, tvHrv, tvSleep, tvNote;
    private View layoutLastNight;
    private Button btnConnect, btnManage, btnDisconnect;

    private LinearLayout layoutPrivacyDomains;
    private ProgressBar pbPrivacy;
    private final Map<Domain, SharingLevel> sharing = new EnumMap<>(Domain.class);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        MaterialToolbar toolbar = findViewById(R.id.topAppBar);
        toolbar.setNavigationOnClickListener(v -> finish());

        tvConnection = findViewById(R.id.tvWearableConnection);
        layoutLastNight = findViewById(R.id.layoutLastNight);
        tvRhr = findViewById(R.id.tvLastNightRhr);
        tvHrv = findViewById(R.id.tvLastNightHrv);
        tvSleep = findViewById(R.id.tvLastNightSleep);
        tvNote = findViewById(R.id.tvLastNightNote);
        btnConnect = findViewById(R.id.btnWearableConnect);
        btnManage = findViewById(R.id.btnWearableManage);
        btnDisconnect = findViewById(R.id.btnWearableDisconnect);

        healthConnect = new HealthConnectManager(this);
        permissionLauncher = registerForActivityResult(
                HealthConnectManager.permissionContract(),
                granted -> refresh());

        btnConnect.setOnClickListener(v -> permissionLauncher.launch(HealthConnectManager.READ_PERMISSIONS));
        btnManage.setOnClickListener(v -> openHealthConnect());
        btnDisconnect.setOnClickListener(v -> confirmDisconnect());

        layoutPrivacyDomains = findViewById(R.id.layoutPrivacyDomains);
        pbPrivacy = findViewById(R.id.pbPrivacy);
        loadPrivacy();

        setupDevTools();
    }

    // ---------------------------------------------------------------- Privacy

    private void loadPrivacy() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;
        Handler main = new Handler(Looper.getMainLooper());
        // load() falls back to the defaults if the document is missing or unreadable
        PrivacySettings.load(user.getUid()).thenAccept(loaded -> main.post(() -> {
            if (isFinishing()) return;
            sharing.clear();
            sharing.putAll(loaded);
            pbPrivacy.setVisibility(View.GONE);
            buildPrivacyRows();
        }));
    }

    private void buildPrivacyRows() {
        layoutPrivacyDomains.removeAllViews();
        int dp = Math.round(getResources().getDisplayMetrics().density);
        for (Domain domain : Domain.values()) {
            TextView title = new TextView(this);
            title.setText(domain.label);
            title.setTextSize(15);
            title.setTypeface(title.getTypeface(), Typeface.BOLD);
            title.setTextColor(getColor(R.color.text_dark));
            title.setPadding(0, 18 * dp, 0, 0);
            layoutPrivacyDomains.addView(title);

            TextView desc = new TextView(this);
            desc.setText(privacyDescription(domain));
            desc.setTextSize(12);
            desc.setTextColor(getColor(R.color.text_light_gray));
            desc.setPadding(0, 2 * dp, 0, 8 * dp);
            layoutPrivacyDomains.addView(desc);

            MaterialButtonToggleGroup group = new MaterialButtonToggleGroup(this);
            group.setSingleSelection(true);
            group.setSelectionRequired(true);
            for (SharingLevel level : SharingLevel.values()) {
                MaterialButton button = new MaterialButton(this, null,
                        com.google.android.material.R.attr.materialButtonOutlinedStyle);
                button.setId(View.generateViewId());
                ToggleStyle.apply(button);
                button.setTag(level);
                button.setText(optionLabel(level));
                button.setTextSize(12);
                button.setMinWidth(0);
                button.setMinimumWidth(0);
                button.setPadding(4 * dp, 0, 4 * dp, 0);
                group.addView(button, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                if (level == sharing.get(domain)) group.check(button.getId());
            }
            layoutPrivacyDomains.addView(group, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView explain = new TextView(this);
            explain.setTextSize(12);
            explain.setTextColor(getColor(R.color.forest_green));
            explain.setPadding(0, 4 * dp, 0, 0);
            explain.setText(optionExplanation(sharing.get(domain)));
            layoutPrivacyDomains.addView(explain);

            group.addOnButtonCheckedListener((g, checkedId, isChecked) -> {
                if (!isChecked) return;
                SharingLevel level = (SharingLevel) g.findViewById(checkedId).getTag();
                if (level == sharing.get(domain)) return;
                explain.setText(optionExplanation(level));
                sharing.put(domain, level);
                savePrivacy();
            });
        }
    }

    private void savePrivacy() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;
        Handler main = new Handler(Looper.getMainLooper());
        PrivacySettings.save(user.getUid(), new EnumMap<>(sharing)).whenComplete((done, error) -> main.post(() -> {
            if (error != null) {
                Toast.makeText(this, R.string.privacy_save_failed, Toast.LENGTH_LONG).show();
                return;
            }
            // Rewrite today's coach view with the new filter
            DailyStatusSync.refreshToday(getApplicationContext());
            Toast.makeText(this, R.string.privacy_saved, Toast.LENGTH_SHORT).show();
        }));
    }

    private static int privacyDescription(Domain domain) {
        switch (domain) {
            case SUBJECTIVE: return R.string.privacy_desc_subjective;
            case VITAL: return R.string.privacy_desc_vital;
            default: return R.string.privacy_desc_load;
        }
    }

    private static int optionLabel(SharingLevel level) {
        switch (level) {
            case SHARED: return R.string.privacy_option_shared;
            case WARNING_ONLY: return R.string.privacy_option_warning;
            default: return R.string.privacy_option_private;
        }
    }

    private static int optionExplanation(SharingLevel level) {
        if (level == null) level = SharingLevel.PRIVATE;
        switch (level) {
            case SHARED: return R.string.privacy_explain_shared;
            case WARNING_ONLY: return R.string.privacy_explain_warning;
            default: return R.string.privacy_explain_private;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Also runs after coming back from Health Connect, where permissions may have changed
        refresh();
    }

    private void refresh() {
        int status = healthConnect.getStatus();
        if (status != HealthConnectManager.STATUS_AVAILABLE) {
            showConnection(R.string.settings_wearable_unavailable, false);
            layoutLastNight.setVisibility(View.GONE);
            btnConnect.setVisibility(View.GONE);
            btnManage.setVisibility(View.GONE);
            btnDisconnect.setVisibility(View.GONE);
            return;
        }

        healthConnect.getGrantedPermissions().whenComplete((granted, error) -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            Set<String> grantedSet = error == null ? granted : Collections.emptySet();
            boolean connected = grantedSet.containsAll(HealthConnectManager.READ_PERMISSIONS);
            boolean anyGranted = !Collections.disjoint(grantedSet, HealthConnectManager.READ_PERMISSIONS);

            showConnection(connected ? R.string.settings_wearable_connected
                    : R.string.settings_wearable_not_connected, connected);
            btnConnect.setVisibility(connected ? View.GONE : View.VISIBLE);
            btnManage.setVisibility(connected ? View.VISIBLE : View.GONE);
            btnDisconnect.setVisibility(anyGranted ? View.VISIBLE : View.GONE);

            if (connected) {
                loadLastNight();
            } else {
                layoutLastNight.setVisibility(View.GONE);
            }
        }));
    }

    private void showConnection(int textRes, boolean connected) {
        tvConnection.setText(textRes);
        tvConnection.setBackgroundResource(connected
                ? R.drawable.bg_score_pill_green
                : R.drawable.bg_score_pill_yellow);
    }

    private void loadLastNight() {
        healthConnect.readDays(1).whenComplete((days, error) -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (error != null || days == null || days.isEmpty()) {
                layoutLastNight.setVisibility(View.GONE);
                return;
            }
            WearableDay today = days.get(days.size() - 1);
            Double rhr = today.getRestingHr();
            Double hrv = today.getHrvRmssd();
            Integer sleep = today.getSleepMinutes();

            tvRhr.setText(rhr == null ? getString(R.string.settings_value_missing)
                    : getString(R.string.settings_value_rhr_format, Math.round(rhr)));
            tvHrv.setText(hrv == null ? getString(R.string.settings_value_missing)
                    : getString(R.string.settings_value_hrv_format, hrv));
            tvSleep.setText(sleep == null ? getString(R.string.settings_value_missing)
                    : getString(R.string.settings_value_sleep_format, sleep / 60, sleep % 60));

            boolean hasData = rhr != null || hrv != null || sleep != null;
            tvNote.setText(hasData
                    ? getString(R.string.settings_wearable_sources, WearableSources.label(this, today))
                    : getString(R.string.settings_wearable_no_data));
            layoutLastNight.setVisibility(View.VISIBLE);
        }));
    }

    private void openHealthConnect() {
        try {
            startActivity(healthConnect.settingsIntent());
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.settings_wearable_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmDisconnect() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.settings_wearable_disconnect)
                .setMessage(R.string.settings_wearable_disconnect_confirm)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.settings_wearable_disconnect, (d, w) ->
                        healthConnect.revokeAllPermissions().whenComplete((ok, error) -> runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            Toast.makeText(this, R.string.settings_wearable_disconnected, Toast.LENGTH_SHORT).show();
                            refresh();
                        })))
                .show();
    }

    /** Shows the developer tools card only if the debug test screen exists in this build. */
    private void setupDevTools() {
        Intent devTools = new Intent().setClassName(getPackageName(), DEV_TOOLS_ACTIVITY);
        if (getPackageManager().resolveActivity(devTools, 0) == null) return;
        findViewById(R.id.cardDevTools).setVisibility(View.VISIBLE);
        findViewById(R.id.btnDevTools).setOnClickListener(v -> startActivity(devTools));
    }
}
