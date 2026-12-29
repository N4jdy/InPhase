package at.mci.inphase;

import android.app.DatePickerDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.gms.tasks.Task;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import at.mci.inphase.health.DailyStatusSync;
import at.mci.inphase.health.HealthConnectManager;
import at.mci.inphase.health.WearableDay;
import at.mci.inphase.model.DailyReadiness;

/**
 * Adds resting heart rate, HRV and sleep for an earlier night by hand, e.g. for nights before
 * the watch app shared its data with Health Connect. Stored in readiness/{uid}_{date}; a day
 * without a check-in gets a document marked "vitalsOnly". Health Connect values take priority
 * (see AthleteHistory), so these entries only fill gaps.
 */
public class VitalsEntryActivity extends AppCompatActivity {

    /** Optional "yyyy-MM-dd"; defaults to yesterday. */
    public static final String EXTRA_DATE = "date";
    /** How far back values can be added. */
    static final int MAX_DAYS_BACK = 60;

    private static final int MIN_RHR = 25, MAX_RHR = 150;
    private static final int MIN_HRV = 5, MAX_HRV = 250;
    private static final int MAX_SLEEP_HOURS = 16;
    private static final long OFFLINE_FALLBACK_MS = 6000;

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private HealthConnectManager healthConnect;

    private MaterialButton btnDate, btnSave, btnClear;
    private TextView tvHealthConnect;
    private EditText etRhr, etHrv, etSleep;
    private TextInputLayout tilRhr, tilHrv, tilSleep;
    private ProgressBar progress;

    private LocalDate date;
    /** Answers for an older date (user switched dates meanwhile) are dropped. */
    private int request;
    @Nullable
    private DocumentSnapshot existing;
    private boolean saveFinished;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_vitals_entry);

        MaterialToolbar toolbar = findViewById(R.id.topAppBar);
        toolbar.setNavigationOnClickListener(v -> finish());

        healthConnect = new HealthConnectManager(this);
        btnDate = findViewById(R.id.btnVitalsDate);
        btnSave = findViewById(R.id.btnVitalsSave);
        btnClear = findViewById(R.id.btnVitalsClear);
        tvHealthConnect = findViewById(R.id.tvVitalsHealthConnect);
        etRhr = findViewById(R.id.etVitalsRhr);
        etHrv = findViewById(R.id.etVitalsHrv);
        etSleep = findViewById(R.id.etVitalsSleep);
        tilRhr = findViewById(R.id.tilVitalsRhr);
        tilHrv = findViewById(R.id.tilVitalsHrv);
        tilSleep = findViewById(R.id.tilVitalsSleep);
        progress = findViewById(R.id.pbVitals);

        date = initialDate(getIntent().getStringExtra(EXTRA_DATE));
        btnDate.setOnClickListener(v -> pickDate());
        btnSave.setOnClickListener(v -> save());
        btnClear.setOnClickListener(v -> clear());
        loadDate();
    }

    /** The given date if it lies in the allowed range, otherwise yesterday. */
    static LocalDate initialDate(@Nullable String extra) {
        LocalDate yesterday = LocalDate.now().minusDays(1);
        try {
            LocalDate d = extra == null ? yesterday : LocalDate.parse(extra);
            if (d.isAfter(yesterday) || d.isBefore(LocalDate.now().minusDays(MAX_DAYS_BACK))) return yesterday;
            return d;
        } catch (Exception e) {
            return yesterday;
        }
    }

    private void pickDate() {
        DatePickerDialog dialog = new DatePickerDialog(this, (view, year, month, day) -> {
            date = LocalDate.of(year, month + 1, day);
            loadDate();
        }, date.getYear(), date.getMonthValue() - 1, date.getDayOfMonth());
        dialog.getDatePicker().setMaxDate(toMillis(LocalDate.now().minusDays(1)));
        dialog.getDatePicker().setMinDate(toMillis(LocalDate.now().minusDays(MAX_DAYS_BACK)));
        dialog.show();
    }

    private static long toMillis(LocalDate d) {
        return d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private void loadDate() {
        int current = ++request;
        btnDate.setText(date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH)));
        existing = null;
        btnClear.setVisibility(View.GONE);
        for (EditText e : new EditText[]{etRhr, etHrv, etSleep}) e.setText("");
        for (TextInputLayout t : new TextInputLayout[]{tilRhr, tilHrv, tilSleep}) t.setError(null);
        loadHealthConnect(current);

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;
        doc(user).get().addOnSuccessListener(snapshot -> {
            if (isFinishing() || current != request || !snapshot.exists()) return;
            existing = snapshot;
            Long rhr = snapshot.getLong("restingHeartRate");
            Double hrv = snapshot.getDouble("hrvRmssd");
            Double sleep = snapshot.getDouble("sleepDurationHours");
            if (rhr != null && rhr > 0) etRhr.setText(String.valueOf(rhr));
            if (hrv != null && hrv > 0) etHrv.setText(String.valueOf(Math.round(hrv)));
            if (sleep != null && sleep > 0) etSleep.setText(String.format(Locale.US, "%.1f", sleep));
            boolean hasEntries = (rhr != null && rhr > 0) || (hrv != null && hrv > 0) || (sleep != null && sleep > 0);
            btnClear.setVisibility(hasEntries ? View.VISIBLE : View.GONE);
        });
    }

    /** Shows what Health Connect has for the night, so it is clear what the entries add. */
    private void loadHealthConnect(int current) {
        if (healthConnect.getStatus() != HealthConnectManager.STATUS_AVAILABLE) {
            tvHealthConnect.setText(R.string.vitals_entry_hc_off);
            return;
        }
        tvHealthConnect.setText(R.string.vitals_entry_hc_loading);
        int days = (int) ChronoUnit.DAYS.between(date, LocalDate.now()) + 1;
        Handler main = new Handler(Looper.getMainLooper());
        healthConnect.getGrantedPermissions().thenCompose(granted ->
                granted.containsAll(HealthConnectManager.READ_PERMISSIONS)
                        ? healthConnect.readDays(days)
                        : java.util.concurrent.CompletableFuture.completedFuture(null)
        ).whenComplete((list, error) -> main.post(() -> {
            if (isFinishing() || current != request) return;
            if (list == null) {
                tvHealthConnect.setText(R.string.vitals_entry_hc_off);
                return;
            }
            WearableDay day = null;
            for (WearableDay w : list) {
                if (date.toString().equals(w.getDate())) day = w;
            }
            if (day == null || !day.hasAnyValue()) {
                tvHealthConnect.setText(R.string.vitals_entry_hc_none);
                return;
            }
            String missing = getString(R.string.settings_value_missing);
            tvHealthConnect.setText(getString(R.string.vitals_entry_hc_values,
                    day.getRestingHr() == null ? missing
                            : getString(R.string.settings_value_rhr_format, Math.round(day.getRestingHr())),
                    day.getHrvRmssd() == null ? missing
                            : getString(R.string.settings_value_hrv_format, day.getHrvRmssd()),
                    day.getSleepMinutes() == null ? missing
                            : getString(R.string.settings_value_sleep_format,
                            day.getSleepMinutes() / 60, day.getSleepMinutes() % 60)));
        }));
    }

    private DocumentReference doc(FirebaseUser user) {
        return db.collection("readiness").document(user.getUid() + "_" + date);
    }

    private void save() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;
        tilRhr.setError(null);
        tilHrv.setError(null);
        tilSleep.setError(null);

        Integer rhr = null, hrv = null;
        Double sleep = null;
        String text = etRhr.getText().toString().trim();
        if (!text.isEmpty()) {
            rhr = InputChecks.parseInt(text, MIN_RHR, MAX_RHR);
            if (rhr == null) {
                tilRhr.setError(getString(R.string.checkin_rhr_range, MIN_RHR, MAX_RHR));
                return;
            }
        }
        text = etHrv.getText().toString().trim();
        if (!text.isEmpty()) {
            hrv = InputChecks.parseInt(text, MIN_HRV, MAX_HRV);
            if (hrv == null) {
                tilHrv.setError(getString(R.string.checkin_hrv_range, MIN_HRV, MAX_HRV));
                return;
            }
        }
        text = etSleep.getText().toString().trim();
        if (!text.isEmpty()) {
            sleep = InputChecks.parseNumber(text);
            if (sleep == null || sleep < 0 || sleep > MAX_SLEEP_HOURS) {
                tilSleep.setError(getString(R.string.checkin_sleep_range, MAX_SLEEP_HOURS));
                return;
            }
        }
        if (rhr == null && hrv == null && sleep == null) {
            Toast.makeText(this, R.string.vitals_entry_empty, Toast.LENGTH_SHORT).show();
            return;
        }

        Map<String, Object> fields = new HashMap<>();
        fields.put("restingHeartRate", rhr != null ? rhr : FieldValue.delete());
        fields.put("hrvRmssd", hrv != null ? hrv.doubleValue() : FieldValue.delete());
        fields.put("sleepDurationHours", sleep != null ? sleep : FieldValue.delete());
        fields.put("vitalsEditedAt", System.currentTimeMillis());

        Task<Void> write;
        if (existing != null && existing.exists()) {
            String source = existing.getString("vitalsSource");
            boolean hadWearable = DailyReadiness.VITALS_WEARABLE.equals(source)
                    || DailyReadiness.VITALS_MIXED.equals(source);
            fields.put("vitalsSource", hadWearable ? DailyReadiness.VITALS_MIXED : DailyReadiness.VITALS_MANUAL);
            write = doc(user).update(fields);
        } else {
            // No check-in that day: a document with the vitals only
            fields.put("readinessID", user.getUid() + "_" + date);
            fields.put("userID", user.getUid());
            fields.put("date", date.toString());
            fields.put("vitalsOnly", true);
            fields.put("vitalsSource", DailyReadiness.VITALS_MANUAL);
            fields.values().removeIf(v -> v instanceof FieldValue);
            write = doc(user).set(fields);
        }
        runWrite(write, R.string.vitals_entry_saved);
    }

    private void clear() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || existing == null) return;
        Task<Void> write;
        if (Boolean.TRUE.equals(existing.getBoolean("vitalsOnly"))) {
            write = doc(user).delete();
        } else {
            Map<String, Object> fields = new HashMap<>();
            fields.put("restingHeartRate", FieldValue.delete());
            fields.put("hrvRmssd", FieldValue.delete());
            fields.put("sleepDurationHours", FieldValue.delete());
            fields.put("vitalsSource", FieldValue.delete());
            write = doc(user).update(fields);
        }
        runWrite(write, R.string.vitals_entry_cleared);
    }

    /**
     * Firestore only completes a write once the server confirmed it. Offline it is kept on the
     * phone and uploaded later, so after a few seconds the screen closes anyway.
     */
    private void runWrite(Task<Void> write, int successText) {
        saveFinished = false;
        setBusy(true);
        write.addOnSuccessListener(unused -> finishSave(successText))
                .addOnFailureListener(e -> {
                    if (saveFinished) return;
                    saveFinished = true;
                    setBusy(false);
                    Toast.makeText(this, R.string.vitals_entry_failed, Toast.LENGTH_LONG).show();
                });
        new Handler(Looper.getMainLooper()).postDelayed(
                () -> finishSave(R.string.vitals_entry_saved_offline), OFFLINE_FALLBACK_MS);
    }

    private void finishSave(int text) {
        if (saveFinished || isFinishing()) return;
        saveFinished = true;
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
        // The baseline of today's status includes these nights
        DailyStatusSync.refreshToday(getApplicationContext());
        finish();
    }

    private void setBusy(boolean busy) {
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        btnSave.setEnabled(!busy);
        btnClear.setEnabled(!busy);
        btnDate.setEnabled(!busy);
    }

}
