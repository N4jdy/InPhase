package at.mci.inphase;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;

import java.util.Collections;
import java.util.Set;

import at.mci.inphase.health.HealthConnectManager;
import at.mci.inphase.health.WearableDay;
import at.mci.inphase.health.WearableSources;

/**
 * Athlete settings. Wearable section: connect or disconnect Health Connect, see last night's
 * values and where they come from. Debug builds also link to the Health Connect test tools.
 */
public class SettingsActivity extends AppCompatActivity {

    /** Debug-only test screen (app/src/debug); missing in release builds. */
    private static final String DEV_TOOLS_ACTIVITY = "at.mci.inphase.health.HealthConnectDebugActivity";

    private HealthConnectManager healthConnect;
    private ActivityResultLauncher<Set<String>> permissionLauncher;

    private TextView tvConnection, tvRhr, tvHrv, tvSleep, tvNote;
    private View layoutLastNight;
    private Button btnConnect, btnManage, btnDisconnect;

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

        setupDevTools();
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
