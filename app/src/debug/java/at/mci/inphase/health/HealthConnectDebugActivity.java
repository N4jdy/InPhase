package at.mci.inphase.health;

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

import at.mci.inphase.R;

/**
 * Nur im Debug-Build, mit eigenem App-Icon "InPhase HC-Test".
 * Zum Ausprobieren von Health Connect, ohne die Screens der anderen anzufassen:
 * Berechtigungen anfragen, Testdaten einspielen, die letzten 30 Tage lesen.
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
        btnRead.setOnClickListener(v -> readDays());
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
            tvStatus.setText("Health Connect ist auf diesem Gerät nicht verfügbar.");
            return;
        }
        if (status == HealthConnectManager.STATUS_UPDATE_REQUIRED) {
            tvStatus.setText("Health Connect muss im Play Store aktualisiert werden.");
            return;
        }
        manager.getGrantedPermissions().whenComplete((granted, error) -> runOnUiThread(() -> {
            if (error != null) {
                tvStatus.setText("Fehler: " + error.getMessage());
                return;
            }
            int read = countGranted(granted, HealthConnectManager.READ_PERMISSIONS);
            int write = countGranted(granted, HealthConnectTestData.WRITE_PERMISSIONS);
            tvStatus.setText(String.format(Locale.GERMAN,
                    "Health Connect verfügbar\nLeserechte: %d von %d\nSchreibrechte (Testdaten): %d von %d",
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
        tvOutput.setText("Spiele Testdaten ein …");
        HealthConnectTestData.seed(this, DAYS).whenComplete((count, error) -> runOnUiThread(() -> {
            if (error != null) {
                tvOutput.setText("Fehler beim Schreiben: " + error.getMessage()
                        + "\n\nSind die Schreibrechte erteilt?");
                return;
            }
            tvOutput.setText(count + " Einträge geschrieben. Jetzt „Lesen“ tippen.");
        }));
    }

    private void readDays() {
        tvOutput.setText("Lese die letzten " + DAYS + " Tage …");
        manager.readDays(DAYS).whenComplete((days, error) -> runOnUiThread(() -> {
            if (error != null) {
                tvOutput.setText("Fehler beim Lesen: " + error.getMessage()
                        + "\n\nSind die Leserechte erteilt?");
                return;
            }
            tvOutput.setText(format(days));
        }));
    }

    private static String format(List<WearableDay> days) {
        StringBuilder sb = new StringBuilder("Datum       Ruhepuls  HRV    Schlaf\n");
        for (int i = days.size() - 1; i >= 0; i--) {
            WearableDay d = days.get(i);
            sb.append(d.getDate()).append("  ")
                    .append(pad(d.getRestingHr() == null ? "–" : String.format(Locale.GERMAN, "%.0f", d.getRestingHr()), 8))
                    .append(pad(d.getHrvRmssd() == null ? "–" : String.format(Locale.GERMAN, "%.1f", d.getHrvRmssd()), 7))
                    .append(d.getSleepMinutes() == null ? "–"
                            : String.format(Locale.GERMAN, "%d:%02d h", d.getSleepMinutes() / 60, d.getSleepMinutes() % 60))
                    .append('\n');
        }
        sb.append("\nQuellen:\n");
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
