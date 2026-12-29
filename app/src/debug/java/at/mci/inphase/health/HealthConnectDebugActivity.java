package at.mci.inphase.health;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.appcompat.app.AppCompatActivity;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import at.mci.inphase.DailyReadinessActivity;
import at.mci.inphase.R;

/**
 * Debug builds only, with its own app icon "InPhase HC Test".
 * For trying out Health Connect without touching anyone else's screens:
 * request permissions, write and delete test data, read the last 30 days.
 */
public class HealthConnectDebugActivity extends AppCompatActivity {

    private static final int DAYS = 30;

    private HealthConnectManager manager;
    private TextView tvStatus;
    private TextView tvOutput;
    private ActivityResultLauncher<Set<String>> permissionLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_health_connect_debug);

        manager = new HealthConnectManager(this);
        tvStatus = findViewById(R.id.tvHcStatus);
        tvOutput = findViewById(R.id.tvHcOutput);
        Button btnPermissions = findViewById(R.id.btnHcPermissions);
        Button btnSeed = findViewById(R.id.btnHcSeed);
        Button btnRead = findViewById(R.id.btnHcRead);

        permissionLauncher = registerForActivityResult(
                HealthConnectManager.permissionContract(),
                granted -> refreshStatus());

        btnPermissions.setOnClickListener(v -> permissionLauncher.launch(allPermissions()));
        btnSeed.setOnClickListener(v -> seedTestData());
        findViewById(R.id.btnHcDelete).setOnClickListener(v -> confirmDeleteTestData());
        btnRead.setOnClickListener(v -> readDays());
        // Opens the check-in without logging in, to see the synced wearable values
        findViewById(R.id.btnHcCheckin).setOnClickListener(
                v -> startActivity(new Intent(this, DailyReadinessActivity.class)));
        // Reminders normally run at 9:00 / 18:00 / 20:00; this checks them right away
        findViewById(R.id.btnRunReminders).setOnClickListener(v -> {
            at.mci.inphase.reminders.Reminders.runChecksNow(this);
            tvOutput.setText("Reminder checks started. A notification appears only if something is missing.");
        });
        findViewById(R.id.btnPreviewCharts).setOnClickListener(v -> ChartPreview.show(this));
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    private Set<String> allPermissions() {
        Set<String> all = new HashSet<>(HealthConnectManager.READ_PERMISSIONS);
        all.addAll(HealthConnectTestData.WRITE_PERMISSIONS);
        return all;
    }

    private void refreshStatus() {
        int status = manager.getStatus();
        if (status == HealthConnectManager.STATUS_NOT_INSTALLED) {
            tvStatus.setText("Health Connect is not available on this device.");
            return;
        }
        if (status == HealthConnectManager.STATUS_UPDATE_REQUIRED) {
            tvStatus.setText("Please update Health Connect in the Play Store.");
            return;
        }
        manager.getGrantedPermissions().whenComplete((granted, error) -> runOnUiThread(() -> {
            if (error != null) {
                tvStatus.setText("Error: " + error.getMessage());
                return;
            }
            int read = countGranted(granted, HealthConnectManager.READ_PERMISSIONS);
            int write = countGranted(granted, HealthConnectTestData.WRITE_PERMISSIONS);
            tvStatus.setText(String.format(Locale.ENGLISH,
                    "Health Connect available\nRead permissions: %d of %d\nWrite permissions (test data): %d of %d",
                    read, HealthConnectManager.READ_PERMISSIONS.size(),
                    write, HealthConnectTestData.WRITE_PERMISSIONS.size()));
        }));
    }

    private static int countGranted(Set<String> granted, Set<String> wanted) {
        int n = 0;
        for (String p : wanted) {
            if (granted.contains(p)) n++;
        }
        return n;
    }

    private void seedTestData() {
        tvOutput.setText("Writing test data …");
        HealthConnectTestData.seed(this, DAYS).whenComplete((count, error) -> runOnUiThread(() -> {
            if (error != null) {
                tvOutput.setText("Could not write: " + error.getMessage()
                        + "\n\nAre the write permissions granted?");
                return;
            }
            tvOutput.setText(count + " records written. Now tap \"Read\".");
        }));
    }

    private void confirmDeleteTestData() {
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Delete test data?")
                .setMessage("Removes all resting heart rate, HRV and sleep values that InPhase wrote "
                        + "into Health Connect. Data from your watch apps stays untouched.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (dialog, which) -> deleteTestData())
                .show();
    }

    private void deleteTestData() {
        tvOutput.setText("Deleting test data …");
        HealthConnectTestData.delete(this).whenComplete((count, error) -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (error != null) {
                tvOutput.setText("Could not delete: " + error.getMessage()
                        + "\n\nAre the write permissions granted? (Button 1)");
                return;
            }
            tvOutput.setText(count == 0
                    ? "No test data found. Nothing was deleted."
                    : count + " test records deleted. Tap \"Read\" to check.");
        }));
    }

    private void readDays() {
        tvOutput.setText("Reading the last " + DAYS + " days …");
        manager.readDays(DAYS).whenComplete((days, error) -> runOnUiThread(() -> {
            if (error != null) {
                tvOutput.setText("Could not read: " + error.getMessage()
                        + "\n\nAre the read permissions granted?");
                return;
            }
            tvOutput.setText(format(days));
        }));
    }

    private static String format(List<WearableDay> days) {
        StringBuilder sb = new StringBuilder("Date        RHR       HRV    Sleep\n");
        for (int i = days.size() - 1; i >= 0; i--) {
            WearableDay d = days.get(i);
            sb.append(d.getDate()).append("  ")
                    .append(pad(d.getRestingHr() == null ? "–" : String.format(Locale.ENGLISH, "%.0f", d.getRestingHr()), 8))
                    .append(pad(d.getHrvRmssd() == null ? "–" : String.format(Locale.ENGLISH, "%.1f", d.getHrvRmssd()), 7))
                    .append(d.getSleepMinutes() == null ? "–"
                            : String.format(Locale.ENGLISH, "%d:%02d h", d.getSleepMinutes() / 60, d.getSleepMinutes() % 60))
                    .append('\n');
        }
        sb.append("\nSources:\n");
        for (WearableDay d : days) {
            for (Map.Entry<String, List<String>> e : d.getSources().entrySet()) {
                String line = "  " + e.getKey() + ": " + e.getValue() + "\n";
                if (sb.indexOf(line) < 0) sb.append(line);
            }
        }
        return sb.toString();
    }

    private static String pad(String s, int width) {
        StringBuilder sb = new StringBuilder(s);
        while (sb.length() < width) sb.append(' ');
        return sb.toString();
    }
}
