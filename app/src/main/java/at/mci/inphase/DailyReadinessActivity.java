package at.mci.inphase;

import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
    private EditText etRestingHR, etSleepHours, etHrv;
    private TextInputLayout tilRestingHR, tilSleepHours, tilHrv;
    private TextView tvWearableStatus;
    private Button btnConnectWearable;
    private Button btnResyncWearable;
    private Spinner spCyclePhase;
    private MaterialButtonToggleGroup tgAvailability;
    private MaterialButtonToggleGroup tgCycleFlow;
    private TextView tvPeriodDateInfo;
    private MaterialButtonToggleGroup tgPhysicalPain;
    /** Start of a period that was already running yesterday; null if none. */
    @Nullable
    private String ongoingPeriodStart;
    private boolean saveFinished;
    private Button btnSubmitCheckin;
    private ProgressBar pbCheckin;

    private static final int MIN_RESTING_HR = 25;
    private static final int MAX_RESTING_HR = 150;
    private static final int MAX_SLEEP_HOURS = 16;
    private static final int MIN_HRV_MS = 5;
    private static final int MAX_HRV_MS = 250;
    private static final long OFFLINE_TIMEOUT_MS = 6000;

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;

    private HealthConnectManager healthConnect;
    private ActivityResultLauncher<Set<String>> wearablePermissionLauncher;
    private boolean restingHrSynced;
    private boolean sleepSynced;
    private boolean hrvSynced;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_daily_readiness);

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
        etHrv = findViewById(R.id.etHrv);
        tilHrv = findViewById(R.id.tilHrv);
        tvWearableStatus = findViewById(R.id.tvWearableStatus);
        btnConnectWearable = findViewById(R.id.btnConnectWearable);
        btnResyncWearable = findViewById(R.id.btnResyncWearable);
        // Reads Health Connect again, e.g. when the watch app has synced after opening the check-in
        btnResyncWearable.setOnClickListener(v -> syncWearableData());
        spCyclePhase = findViewById(R.id.spCyclePhase);
        tgCycleFlow = findViewById(R.id.tgCycleFlow);
        tvPeriodDateInfo = findViewById(R.id.tvPeriodDateInfo);
        tgPhysicalPain = findViewById(R.id.tgPhysicalPain);
        btnSubmitCheckin = findViewById(R.id.btnSubmitCheckin);
        pbCheckin = findViewById(R.id.pbCheckin);

        setupCycleSpinner();
        setupCycleFlow();
        setupPhysicalPain();

        healthConnect = new HealthConnectManager(this);
        wearablePermissionLauncher = registerForActivityResult(
                HealthConnectManager.permissionContract(),
                granted -> syncWearableData());
        btnConnectWearable.setOnClickListener(
                v -> wearablePermissionLauncher.launch(HealthConnectManager.REQUESTED_PERMISSIONS));

        btnSubmitCheckin.setOnClickListener(v -> submitDailyCheckin());
        loadTodaysCheckin();
        loadYesterdaysPeriod();
    }

    // ---------------------------------------------------------------- Cycle & pain

    private void setupCycleFlow() {
        for (int i = 0; i < tgCycleFlow.getChildCount(); i++) {
            View child = tgCycleFlow.getChildAt(i);
            if (child instanceof MaterialButton) ToggleStyle.apply((MaterialButton) child);
        }
        tgCycleFlow.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            updatePeriodInfo();
            if (isChecked && checkedId == R.id.btnFlowPeriod) selectCyclePhase("Menstruation");
        });
    }

    private void setupPhysicalPain() {
        int dp = Math.round(getResources().getDisplayMetrics().density);
        for (int value = 0; value <= 6; value++) {
            MaterialButton button = new MaterialButton(this);
            button.setId(View.generateViewId());
            ToggleStyle.apply(button);
            button.setText(String.valueOf(value));
            button.setTag(value);
            button.setMinWidth(0);
            button.setMinimumWidth(0);
            button.setPadding(0, 0, 0, 0);
            button.setContentDescription(getString(R.string.checkin_pain_value_description, value));
            tgPhysicalPain.addView(button, new LinearLayout.LayoutParams(0, 48 * dp, 1f));
        }
    }

    /** Yesterday's check-in tells whether today's bleeding continues a period or starts a new one. */
    private void loadYesterdaysPeriod() {
        if (mAuth.getCurrentUser() == null) return;
        String docId = mAuth.getCurrentUser().getUid() + "_" + LocalDate.now().minusDays(1);
        db.collection("readiness").document(docId).get().addOnSuccessListener(doc -> {
            if (isFinishing() || isDestroyed() || !doc.exists()) return;
            if ("Period".equalsIgnoreCase(doc.getString("cycleFlow"))) {
                String start = doc.getString("periodStartDate");
                ongoingPeriodStart = start != null ? start : String.valueOf(LocalDate.now().minusDays(1));
                updatePeriodInfo();
            }
        });
    }

    /** The day the current period started: carried over from yesterday or today. */
    private String periodStartDate() {
        return ongoingPeriodStart != null ? ongoingPeriodStart : LocalDate.now().toString();
    }

    private void updatePeriodInfo() {
        int checked = tgCycleFlow.getCheckedButtonId();
        if (checked == R.id.btnFlowPeriod) {
            tvPeriodDateInfo.setText(getString(R.string.checkin_period_since, periodStartDate()));
            tvPeriodDateInfo.setVisibility(View.VISIBLE);
        } else if (checked == R.id.btnFlowSpotting) {
            tvPeriodDateInfo.setText(R.string.checkin_spotting_recorded);
            tvPeriodDateInfo.setVisibility(View.VISIBLE);
        } else {
            tvPeriodDateInfo.setVisibility(View.GONE);
        }
    }

    private void selectCyclePhase(String phase) {
        for (int i = 0; i < spCyclePhase.getCount(); i++) {
            if (phase.equals(spCyclePhase.getItemAtPosition(i))) {
                spCyclePhase.setSelection(i);
                return;
            }
        }
    }

    /** One row per SRSS item: label plus a 0-6 toggle group. */
    /** Recovery items first, then stress items, each block with its instruction (as on the KEB form). */
    private void buildSrssItems(LinearLayout container) {
        String[] examples = getResources().getStringArray(R.array.srss_examples);
        ScaleRows.addHeading(container, getString(R.string.availability_section), true);
        tgAvailability = ScaleRows.addChoices(container, new CharSequence[]{
                getString(R.string.availability_available),
                getString(R.string.availability_sick),
                getString(R.string.availability_injured)},
                new Object[]{"available", "sick", "injured"}, 0);
        ScaleRows.addNote(container, getString(R.string.availability_note));
        Boolean section = null;
        for (KebItem item : KebItem.values()) {
            if (section == null || section != item.isRecovery) {
                section = item.isRecovery;
                ScaleRows.addHeading(container, getString(item.isRecovery
                        ? R.string.srss_recovery_section : R.string.srss_stress_section), false);
                ScaleRows.addNote(container, getString(item.isRecovery
                        ? R.string.srss_recovery_instruction : R.string.srss_stress_instruction));
            }
            String example = item.ordinal() < examples.length ? examples[item.ordinal()] : null;
            srssGroups.put(item, ScaleRows.add(container, item.label, example, true, false));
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
            if (phase != null) selectCyclePhase(phase);
            String availability = doc.getString("availability");
            if (availability != null) ScaleRows.checkTag(tgAvailability, availability);

            String flow = doc.getString("cycleFlow");
            if ("Period".equalsIgnoreCase(flow)) tgCycleFlow.check(R.id.btnFlowPeriod);
            else if ("Spotting".equalsIgnoreCase(flow)) tgCycleFlow.check(R.id.btnFlowSpotting);
            else if ("None".equalsIgnoreCase(flow)) tgCycleFlow.check(R.id.btnFlowNone);
            String start = doc.getString("periodStartDate");
            if (start != null && !start.equals(LocalDate.now().toString())) ongoingPeriodStart = start;
            updatePeriodInfo();

            Long pain = doc.getLong("physicalPain");
            if (pain != null) ScaleRows.select(tgPhysicalPain, pain.intValue());

            // Values typed in by hand earlier: keep them, unless the wearable fills the field
            Long rhr = doc.getLong("restingHeartRate");
            if (rhr != null && rhr > 0 && etRestingHR.isEnabled() && TextUtils.isEmpty(etRestingHR.getText())) {
                etRestingHR.setText(String.valueOf(rhr));
            }
            Double hrv = doc.getDouble("hrvRmssd");
            if (hrv != null && hrv > 0 && etHrv.isEnabled() && TextUtils.isEmpty(etHrv.getText())) {
                etHrv.setText(String.valueOf(Math.round(hrv)));
            }
            Double sleep = doc.getDouble("sleepDurationHours");
            if (sleep != null && sleep > 0 && etSleepHours.isEnabled() && TextUtils.isEmpty(etSleepHours.getText())) {
                etSleepHours.setText(String.format(Locale.US, "%.1f", sleep));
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
            btnResyncWearable.setVisibility(View.VISIBLE);
            btnResyncWearable.setEnabled(false);
            tvWearableStatus.setText(R.string.checkin_vitals_loading);
            healthConnect.readDays(1).whenComplete((days, readError) -> runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                btnResyncWearable.setEnabled(true);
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

        Double hrv = today.getHrvRmssd();
        hrvSynced = setSyncedValue(tilHrv, etHrv, hrvSynced,
                hrv == null ? null : String.valueOf(Math.round(hrv)));

        if (!restingHrSynced && !sleepSynced && !hrvSynced) {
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

        tilRestingHR.setError(null);
        tilSleepHours.setError(null);
        tilHrv.setError(null);
        Integer restingHr = null;
        String hrStr = etRestingHR.getText().toString().trim();
        if (!TextUtils.isEmpty(hrStr)) {
            restingHr = parseInt(hrStr);
            if (restingHr == null || restingHr < MIN_RESTING_HR || restingHr > MAX_RESTING_HR) {
                tilRestingHR.setError(getString(R.string.checkin_rhr_range, MIN_RESTING_HR, MAX_RESTING_HR));
                etRestingHR.requestFocus();
                return;
            }
        }
        Double sleepHours = null;
        String sleepHoursStr = etSleepHours.getText().toString().trim().replace(',', '.');
        if (!TextUtils.isEmpty(sleepHoursStr)) {
            sleepHours = parseDouble(sleepHoursStr);
            if (sleepHours == null || sleepHours < 0 || sleepHours > MAX_SLEEP_HOURS) {
                tilSleepHours.setError(getString(R.string.checkin_sleep_range, MAX_SLEEP_HOURS));
                etSleepHours.requestFocus();
                return;
            }
        }

        Integer hrvMs = null;
        String hrvStr = etHrv.getText().toString().trim();
        if (!TextUtils.isEmpty(hrvStr)) {
            hrvMs = parseInt(hrvStr);
            if (hrvMs == null || hrvMs < MIN_HRV_MS || hrvMs > MAX_HRV_MS) {
                tilHrv.setError(getString(R.string.checkin_hrv_range, MIN_HRV_MS, MAX_HRV_MS));
                etHrv.requestFocus();
                return;
            }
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
        if (restingHr != null) {
            entry.setRestingHeartRate(restingHr);
            hasManualVitals |= !restingHrSynced;
        }
        if (sleepHours != null) {
            entry.setSleepDurationHours(sleepHours);
            hasManualVitals |= !sleepSynced;
        }

        if (hrvMs != null) {
            entry.setHrvRmssd(hrvMs.doubleValue());
            hasManualVitals |= !hrvSynced;
        }

        boolean hasSyncedVitals = restingHrSynced || sleepSynced || hrvSynced;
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
        int flowId = tgCycleFlow.getCheckedButtonId();
        if (flowId == R.id.btnFlowPeriod) {
            entry.setCycleFlow("Period");
            entry.setPeriodStartDate(periodStartDate());
        } else if (flowId == R.id.btnFlowSpotting) {
            entry.setCycleFlow("Spotting");
        } else if (flowId == R.id.btnFlowNone) {
            entry.setCycleFlow("None");
        }
        entry.setPhysicalPain(ScaleRows.selected(tgPhysicalPain));
        Object availability = ScaleRows.checkedTag(tgAvailability);
        entry.setAvailability(availability == null ? "available" : availability.toString());
        entry.setCycleDataPrivate(true); // check-ins are never readable by the coach

        saveFinished = false;
        db.collection("readiness").document(readinessDocId).set(entry)
                .addOnSuccessListener(aVoid -> onCheckinSaved(R.string.checkin_saved))
                .addOnFailureListener(e -> {
                    if (saveFinished || isFinishing()) return;
                    saveFinished = true;
                    pbCheckin.setVisibility(View.GONE);
                    btnSubmitCheckin.setEnabled(true);
                    Toast.makeText(this, getString(R.string.checkin_save_failed, e.getMessage()), Toast.LENGTH_LONG).show();
                });
        // Offline the server never confirms, but Firestore keeps the entry and uploads it later
        new Handler(Looper.getMainLooper()).postDelayed(
                () -> onCheckinSaved(R.string.checkin_saved_offline), OFFLINE_TIMEOUT_MS);
    }

    private void onCheckinSaved(int message) {
        if (saveFinished || isFinishing() || isDestroyed()) return;
        saveFinished = true;
        pbCheckin.setVisibility(View.GONE);
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        // New answers: update today's status for the coach
        DailyStatusSync.refreshToday(getApplicationContext());
        finish();
    }

    @Nullable
    private static Integer parseInt(String text) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Nullable
    private static Double parseDouble(String text) {
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
