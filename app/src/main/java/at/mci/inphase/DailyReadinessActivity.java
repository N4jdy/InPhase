package at.mci.inphase;

import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;

import java.time.LocalDate;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import at.mci.inphase.ui.ScaleRows;
import at.mci.inphase.ui.ToggleStyle;
import at.mci.inphase.health.DailyStatusSync;
import at.mci.inphase.health.HealthConnectManager;
import at.mci.inphase.health.WearableDay;
import at.mci.inphase.health.WearableSources;
import at.mci.inphase.health.status.KebItem;
import at.mci.inphase.model.DailyReadiness;

/**
 * Activity for the athletes' daily morning check-in.
 * Records the Short Recovery and Stress Scale (SRSS, 8 items, 0-6; REGman project). The
 * questionnaire alone is never a traffic light: the values are compared with the athlete's own
 * course in {@link at.mci.inphase.health.status.StatusCalculator}.
 * Resting heart rate and sleep duration are synced from the athlete's wearable via Health Connect;
 * manual entry is only needed when no wearable data is available.
 * The whole check-in (incl. cycle phase) is private: only the athlete can read it.
 */
public class DailyReadinessActivity extends AppCompatActivity {

    private final Map<KebItem, MaterialButtonToggleGroup> srssGroups = new EnumMap<>(KebItem.class);
    private EditText etRestingHR, etSleepHours;
    private TextInputLayout tilRestingHR, tilSleepHours;
    private TextView tvWearableStatus;
    private Button btnConnectWearable;
    private Spinner spCyclePhase;
    private MaterialButtonToggleGroup tgCycleFlow;
    private TextView tvPeriodDateInfo;
    private MaterialButtonToggleGroup tgPhysicalPain;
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

        Intent intent = getIntent();
        if (intent != null) {
            String dateStr = intent.getStringExtra("date");
            if (dateStr != null) {
                try {
                    LocalDate targetDate = LocalDate.parse(dateStr);
                    if (targetDate.isAfter(LocalDate.now())) {
                        at.mci.inphase.ui.WarningDialog.showFutureDateWarning(this, () -> finish());
                        return;
                    } else if (targetDate.isBefore(LocalDate.now().minusDays(7))) {
                        at.mci.inphase.ui.WarningDialog.showPastLimitWarning(this, () -> finish(), () -> {
                            startActivity(new Intent(this, SettingsActivity.class));
                            finish();
                        });
                        return;
                    }
                } catch (Exception ignored) {
                }
            }
        }

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        MaterialToolbar toolbar = findViewById(R.id.topAppBar);
        toolbar.setNavigationOnClickListener(v -> finish());

        // UI references
        buildSrssItems(findViewById(R.id.layoutSrssItems));
        findViewById(R.id.tvSrssSource).setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(R.string.srss_source_title)
                .setMessage(R.string.questionnaire_source_info)
                .setPositiveButton(android.R.string.ok, null)
                .show());

        etRestingHR = findViewById(R.id.etRestingHR);
        etSleepHours = findViewById(R.id.etSleepHours);
        tilRestingHR = findViewById(R.id.tilRestingHR);
        tilSleepHours = findViewById(R.id.tilSleepHours);
        tvWearableStatus = findViewById(R.id.tvWearableStatus);
        btnConnectWearable = findViewById(R.id.btnConnectWearable);
        spCyclePhase = findViewById(R.id.spCyclePhase);
        tgCycleFlow = findViewById(R.id.tgCycleFlow);
        tvPeriodDateInfo = findViewById(R.id.tvPeriodDateInfo);
        tgPhysicalPain = findViewById(R.id.tgPhysicalPain);
        btnSubmitCheckin = findViewById(R.id.btnSubmitCheckin);
        pbCheckin = findViewById(R.id.pbCheckin);

        setupCycleSpinner();
        setupCycleFlowToggleGroup();
        setupPhysicalPainToggleGroup(tgPhysicalPain);

        healthConnect = new HealthConnectManager(this);
        wearablePermissionLauncher = registerForActivityResult(
                HealthConnectManager.permissionContract(),
                granted -> syncWearableData());
        btnConnectWearable.setOnClickListener(
                v -> wearablePermissionLauncher.launch(HealthConnectManager.READ_PERMISSIONS));

        btnSubmitCheckin.setOnClickListener(v -> submitDailyCheckin());
        loadTodaysCheckin();
    }

    /** One row per SRSS item: label plus a 0-6 toggle group. */
    /** Recovery items first, then stress items, each block with its instruction (as on the KEB form). */
    private void buildSrssItems(LinearLayout container) {
        String[] examples = getResources().getStringArray(R.array.srss_examples);
        Boolean section = null;
        for (KebItem item : KebItem.values()) {
            if (section == null || section != item.isRecovery) {
                section = item.isRecovery;
                ScaleRows.addHeading(container, getString(item.isRecovery
                        ? R.string.srss_recovery_section : R.string.srss_stress_section), item.ordinal() == 0);
                ScaleRows.addNote(container, getString(item.isRecovery
                        ? R.string.srss_recovery_instruction : R.string.srss_stress_instruction));
            }
            String example = item.ordinal() < examples.length ? examples[item.ordinal()] : null;
            srssGroups.put(item, ScaleRows.add(container, item.label, example, true, false));
        }
    }

    private void setupCycleFlowToggleGroup() {
        if (tgCycleFlow == null) return;
        for (int i = 0; i < tgCycleFlow.getChildCount(); i++) {
            View child = tgCycleFlow.getChildAt(i);
            if (child instanceof MaterialButton) {
                ToggleStyle.apply((MaterialButton) child);
            }
        }
        tgCycleFlow.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            if (checkedId == R.id.btnFlowPeriod) {
                String todayStr = LocalDate.now().toString();
                if (tvPeriodDateInfo != null) {
                    tvPeriodDateInfo.setText("Period recorded: " + todayStr);
                    tvPeriodDateInfo.setVisibility(View.VISIBLE);
                }
                for (int idx = 0; idx < spCyclePhase.getCount(); idx++) {
                    if ("Menstruation".equalsIgnoreCase(spCyclePhase.getItemAtPosition(idx).toString())) {
                        spCyclePhase.setSelection(idx);
                        break;
                    }
                }
            } else if (checkedId == R.id.btnFlowSpotting) {
                if (tvPeriodDateInfo != null) {
                    tvPeriodDateInfo.setText("Spotting recorded");
                    tvPeriodDateInfo.setVisibility(View.VISIBLE);
                }
            } else {
                if (tvPeriodDateInfo != null) {
                    tvPeriodDateInfo.setVisibility(View.GONE);
                }
            }
        });
    }

    private void setupPhysicalPainToggleGroup(MaterialButtonToggleGroup group) {
        if (group == null) return;
        group.setSingleSelection(true);
        group.setSelectionRequired(false);
        for (int value = 0; value <= 6; value++) {
            MaterialButton button = new MaterialButton(this);
            button.setId(View.generateViewId());
            ToggleStyle.apply(button);
            button.setText(String.valueOf(value));
            button.setTag(value);
            button.setMinWidth(0);
            button.setMinimumWidth(0);
            button.setPadding(0, 0, 0, 0);
            group.addView(button, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
    }

    /** If the athlete already checked in today, show her answers so she can correct them. */
    private void loadTodaysCheckin() {
        if (mAuth.getCurrentUser() == null) return;
        String docId = mAuth.getCurrentUser().getUid() + "_" + LocalDate.now();
        db.collection("readiness").document(docId).get().addOnSuccessListener(doc -> {
            if (!doc.exists() || isFinishing()) return;
            Object srss = doc.get("srss");
            if (srss instanceof Map) {
                for (Map.Entry<?, ?> e : ((Map<?, ?>) srss).entrySet()) {
                    MaterialButtonToggleGroup group = groupFor(String.valueOf(e.getKey()));
                    if (group == null || !(e.getValue() instanceof Number)) continue;
                    ScaleRows.select(group, ((Number) e.getValue()).intValue());
                }
            }
            String phase = doc.getString("menstrualCyclePhase");
            if (phase != null) {
                for (int i = 0; i < spCyclePhase.getCount(); i++) {
                    if (phase.equals(spCyclePhase.getItemAtPosition(i))) spCyclePhase.setSelection(i);
                }
            }
            String flow = doc.getString("cycleFlow");
            if ("Period".equalsIgnoreCase(flow) && tgCycleFlow != null) {
                tgCycleFlow.check(R.id.btnFlowPeriod);
            } else if ("Spotting".equalsIgnoreCase(flow) && tgCycleFlow != null) {
                tgCycleFlow.check(R.id.btnFlowSpotting);
            } else if ("None".equalsIgnoreCase(flow) && tgCycleFlow != null) {
                tgCycleFlow.check(R.id.btnFlowNone);
            }

            Long pain = doc.getLong("physicalPain");
            if (pain != null && tgPhysicalPain != null) {
                ScaleRows.select(tgPhysicalPain, pain.intValue());
            }
        });
    }

    @Nullable
    private MaterialButtonToggleGroup groupFor(String itemName) {
        try {
            return srssGroups.get(KebItem.valueOf(itemName));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Also runs when the athlete comes back from the watch app or Health Connect
        syncWearableData();
    }

    /** Fills resting heart rate and sleep duration of last night from Health Connect. */
    private void syncWearableData() {
        int status;
        try {
            status = healthConnect.getStatus();
        } catch (Throwable e) {
            status = HealthConnectManager.STATUS_NOT_INSTALLED;
        }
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

    private void submitDailyCheckin() {
        if (mAuth.getCurrentUser() == null) {
            Toast.makeText(this, "No user logged in.", Toast.LENGTH_SHORT).show();
            return;
        }

        Map<String, Integer> srss = new HashMap<>();
        for (Map.Entry<KebItem, MaterialButtonToggleGroup> e : srssGroups.entrySet()) {
            Integer value = ScaleRows.selected(e.getValue());
            if (value == null) {
                Toast.makeText(this, R.string.srss_incomplete, Toast.LENGTH_LONG).show();
                return;
            }
            srss.put(e.getKey().name(), value);
        }

        pbCheckin.setVisibility(View.VISIBLE);
        btnSubmitCheckin.setEnabled(false);

        String userId = mAuth.getCurrentUser().getUid();
        String todayDate = LocalDate.now().toString();
        String readinessDocId = userId + "_" + todayDate;

        DailyReadiness entry = new DailyReadiness();
        entry.setReadinessID(readinessDocId);
        entry.setUserID(userId);
        entry.setDate(todayDate);
        entry.setSubmittedAt(System.currentTimeMillis());
        entry.setSrss(srss);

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

        String selectedFlow = "None";
        if (tgCycleFlow != null) {
            int checkedId = tgCycleFlow.getCheckedButtonId();
            if (checkedId == R.id.btnFlowPeriod) {
                selectedFlow = "Period";
                entry.setPeriodStartDate(todayDate);
            } else if (checkedId == R.id.btnFlowSpotting) {
                selectedFlow = "Spotting";
            }
        }
        entry.setCycleFlow(selectedFlow);

        if (tgPhysicalPain != null) {
            Integer painValue = ScaleRows.selected(tgPhysicalPain);
            if (painValue != null) {
                entry.setPhysicalPain(painValue);
            }
        }

        entry.setCycleDataPrivate(true); // check-ins are never readable by the coach

        db.collection("readiness").document(readinessDocId).set(entry)
                .addOnSuccessListener(aVoid -> {
                    pbCheckin.setVisibility(View.GONE);
                    Toast.makeText(this, "Check-in saved!", Toast.LENGTH_LONG).show();
                    // New answers: update today's status for the coach
                    DailyStatusSync.refreshToday(getApplicationContext());
                    finish();
                })
                .addOnFailureListener(e -> {
                    pbCheckin.setVisibility(View.GONE);
                    btnSubmitCheckin.setEnabled(true);
                    Toast.makeText(this, "Could not save: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
    }
}
