package at.mci.inphase;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Set;

import at.mci.inphase.health.HealthConnectManager;
import at.mci.inphase.health.WearableDay;
import at.mci.inphase.health.WearableSources;
import at.mci.inphase.model.DailyReadiness;

/**
 * Activity for the athletes' daily morning check-in.
 * Records 5 subjective well-being categories (sleep, fatigue, soreness, stress, mood),
 * computes the daily readiness score (0-100%) and maps it to a traffic-light color (green, yellow, red).
 * Resting heart rate and sleep duration are synced from the athlete's wearable via Health Connect;
 * manual entry is only needed when no wearable data is available.
 */
public class DailyReadinessActivity extends AppCompatActivity {

    private MaterialButtonToggleGroup tgSleepQuality, tgFatigue, tgSoreness, tgStress, tgMood;
    private EditText etRestingHR, etSleepHours;
    private TextInputLayout tilRestingHR, tilSleepHours;
    private TextView tvWearableStatus;
    private Button btnConnectWearable;
    private Spinner spCyclePhase;
    private SwitchMaterial switchCyclePrivate;
    private Button btnSubmitCheckin;
    private ProgressBar pbCheckin;

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;

    private HealthConnectManager healthConnect;
    private ActivityResultLauncher<Set<String>> wearablePermissionLauncher;
    private boolean restingHrSynced;
    private boolean sleepSynced;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_daily_readiness);

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        MaterialToolbar toolbar = findViewById(R.id.topAppBar);
        toolbar.setNavigationOnClickListener(v -> finish());

        // UI references
        tgSleepQuality = findViewById(R.id.tgSleepQuality);
        tgFatigue = findViewById(R.id.tgFatigue);
        tgSoreness = findViewById(R.id.tgSoreness);
        tgStress = findViewById(R.id.tgStress);
        tgMood = findViewById(R.id.tgMood);

        etRestingHR = findViewById(R.id.etRestingHR);
        etSleepHours = findViewById(R.id.etSleepHours);
        tilRestingHR = findViewById(R.id.tilRestingHR);
        tilSleepHours = findViewById(R.id.tilSleepHours);
        tvWearableStatus = findViewById(R.id.tvWearableStatus);
        btnConnectWearable = findViewById(R.id.btnConnectWearable);
        spCyclePhase = findViewById(R.id.spCyclePhase);
        switchCyclePrivate = findViewById(R.id.switchCyclePrivate);
        btnSubmitCheckin = findViewById(R.id.btnSubmitCheckin);
        pbCheckin = findViewById(R.id.pbCheckin);

        setupCycleSpinner();

        healthConnect = new HealthConnectManager(this);
        wearablePermissionLauncher = registerForActivityResult(
                HealthConnectManager.permissionContract(),
                granted -> syncWearableData());
        btnConnectWearable.setOnClickListener(
                v -> wearablePermissionLauncher.launch(HealthConnectManager.READ_PERMISSIONS));

        btnSubmitCheckin.setOnClickListener(v -> submitDailyCheckin());
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Also runs when the athlete comes back from the watch app or Health Connect
        syncWearableData();
    }

    /** Fills resting heart rate and sleep duration of last night from Health Connect. */
    private void syncWearableData() {
        int status = healthConnect.getStatus();
        if (status != HealthConnectManager.STATUS_AVAILABLE) {
            btnConnectWearable.setVisibility(View.GONE);
            tvWearableStatus.setText(status == HealthConnectManager.STATUS_UPDATE_REQUIRED
                    ? R.string.checkin_vitals_update_required
                    : R.string.checkin_vitals_unavailable);
            return;
        }

        healthConnect.getGrantedPermissions().whenComplete((granted, error) -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (error != null) {
                tvWearableStatus.setText(R.string.checkin_vitals_error);
                return;
            }
            if (!granted.containsAll(HealthConnectManager.READ_PERMISSIONS)) {
                btnConnectWearable.setVisibility(View.VISIBLE);
                tvWearableStatus.setText(R.string.checkin_vitals_no_permission);
                return;
            }
            btnConnectWearable.setVisibility(View.GONE);
            tvWearableStatus.setText(R.string.checkin_vitals_loading);
            healthConnect.readDays(1).whenComplete((days, readError) -> runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (readError != null || days == null || days.isEmpty()) {
                    tvWearableStatus.setText(R.string.checkin_vitals_error);
                    return;
                }
                applyWearableDay(days.get(days.size() - 1));
            }));
        }));
    }

    private void applyWearableDay(WearableDay today) {
        Double restingHr = today.getRestingHr();
        Integer sleepMinutes = today.getSleepMinutes();

        restingHrSynced = setSyncedValue(tilRestingHR, etRestingHR, restingHrSynced,
                restingHr == null ? null : String.valueOf(Math.round(restingHr)));
        sleepSynced = setSyncedValue(tilSleepHours, etSleepHours, sleepSynced,
                sleepMinutes == null ? null : String.format(Locale.US, "%.1f", sleepMinutes / 60.0));

        if (!restingHrSynced && !sleepSynced) {
            tvWearableStatus.setText(R.string.checkin_vitals_no_data);
            return;
        }
        String source = WearableSources.label(this, today);
        tvWearableStatus.setText(getString(restingHrSynced && sleepSynced
                ? R.string.checkin_vitals_synced_all
                : R.string.checkin_vitals_synced, source));
    }

    /**
     * Shows a synced value as read-only. Without a value the field stays (or becomes again)
     * editable for manual entry. Returns whether the field now holds a synced value.
     */
    private boolean setSyncedValue(TextInputLayout layout, EditText field, boolean wasSynced,
                                   @Nullable String value) {
        if (value != null) {
            field.setText(value);
            field.setEnabled(false);
            layout.setHelperText(getString(R.string.checkin_vitals_field_synced));
            return true;
        }
        if (wasSynced) field.setText("");
        field.setEnabled(true);
        layout.setHelperText(null);
        return false;
    }

    private void setupCycleSpinner() {
        String[] cyclePhases = {"Please select", "Menstruation", "Follicular", "Ovulation", "Luteal"};
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, cyclePhases);
        spCyclePhase.setAdapter(adapter);
    }

    private int getScoreFromToggleGroup(MaterialButtonToggleGroup tg) {
        int checkedId = tg.getCheckedButtonId();
        if (checkedId == View.NO_ID) {
            return 0;
        }

        Button b = findViewById(checkedId);
        try {
            return Integer.parseInt(b.getText().toString());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void submitDailyCheckin() {
        if (mAuth.getCurrentUser() == null) {
            Toast.makeText(this, "No user logged in.", Toast.LENGTH_SHORT).show();
            return;
        }

        int sleepVal = getScoreFromToggleGroup(tgSleepQuality);
        int fatigueVal = getScoreFromToggleGroup(tgFatigue);
        int sorenessVal = getScoreFromToggleGroup(tgSoreness);
        int stressVal = getScoreFromToggleGroup(tgStress);
        int moodVal = getScoreFromToggleGroup(tgMood);

        if (sleepVal == 0 || fatigueVal == 0 || sorenessVal == 0 || stressVal == 0 || moodVal == 0) {
            Toast.makeText(this, "Please rate all 5 well-being categories.", Toast.LENGTH_LONG).show();
            return;
        }

        pbCheckin.setVisibility(View.VISIBLE);
        btnSubmitCheckin.setEnabled(false);

        // Normalize score from 5..25 to 0..100
        int totalSum = sleepVal + fatigueVal + sorenessVal + stressVal + moodVal;
        int readinessScore = (int) (((totalSum - 5) / 20.0) * 100);

        String trafficLight;
        if (readinessScore < 40) {
            trafficLight = "Red";
        } else if (readinessScore < 70) {
            trafficLight = "Yellow";
        } else {
            trafficLight = "Green";
        }

        String userId = mAuth.getCurrentUser().getUid();
        String todayDate = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(new Date());
        String readinessDocId = userId + "_" + todayDate;

        DailyReadiness entry = new DailyReadiness();
        entry.setReadinessID(readinessDocId);
        entry.setUserID(userId);
        entry.setDate(todayDate);
        entry.setSubmittedAt(System.currentTimeMillis());
        entry.setSleepQuality(sleepVal);
        entry.setFatigue(fatigueVal);
        entry.setMuscleSoreness(sorenessVal);
        entry.setStressLevel(stressVal);
        entry.setMood(moodVal);
        entry.setReadinessScore(readinessScore);
        entry.setTrafficLight(trafficLight);

        boolean hasManualVitals = false;
        String hrStr = etRestingHR.getText().toString().trim();
        if (!TextUtils.isEmpty(hrStr)) {
            try {
                entry.setRestingHeartRate(Integer.parseInt(hrStr));
                hasManualVitals |= !restingHrSynced;
            } catch (NumberFormatException ignored) {
                // Invalid manual input: leave the value empty
            }
        }

        String sleepHoursStr = etSleepHours.getText().toString().trim().replace(',', '.');
        if (!TextUtils.isEmpty(sleepHoursStr)) {
            try {
                entry.setSleepDurationHours(Double.parseDouble(sleepHoursStr));
                hasManualVitals |= !sleepSynced;
            } catch (NumberFormatException ignored) {
                // Invalid manual input: leave the value empty
            }
        }

        boolean hasSyncedVitals = restingHrSynced || sleepSynced;
        if (hasSyncedVitals && hasManualVitals) {
            entry.setVitalsSource(DailyReadiness.VITALS_MIXED);
        } else if (hasSyncedVitals) {
            entry.setVitalsSource(DailyReadiness.VITALS_WEARABLE);
        } else if (hasManualVitals) {
            entry.setVitalsSource(DailyReadiness.VITALS_MANUAL);
        }

        String phase = spCyclePhase.getSelectedItem().toString();
        if (!"Please select".equals(phase)) {
            entry.setMenstrualCyclePhase(phase);
        }
        entry.setCycleDataPrivate(switchCyclePrivate.isChecked());

        db.collection("readiness").document(readinessDocId).set(entry)
                .addOnSuccessListener(aVoid -> {
                    pbCheckin.setVisibility(View.GONE);
                    Toast.makeText(this, "Check-in saved!", Toast.LENGTH_LONG).show();
                    finish();
                })
                .addOnFailureListener(e -> {
                    pbCheckin.setVisibility(View.GONE);
                    btnSubmitCheckin.setEnabled(true);
                    Toast.makeText(this, "Could not save: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
    }
}
