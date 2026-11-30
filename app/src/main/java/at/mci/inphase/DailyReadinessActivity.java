package at.mci.inphase;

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
        loadTodaysCheckin();
    }

    /** One row per SRSS item: label plus a 0-6 toggle group. */
    private void buildSrssItems(LinearLayout container) {
        int dp = Math.round(getResources().getDisplayMetrics().density);
        for (KebItem item : KebItem.values()) {
            TextView label = new TextView(this);
            label.setText(item.label);
            label.setTextSize(15);
            label.setTypeface(label.getTypeface(), Typeface.BOLD);
            label.setTextColor(getColor(R.color.text_dark));
            label.setPadding(0, item.ordinal() == 0 ? 0 : 14 * dp, 0, 6 * dp);
            container.addView(label);

            MaterialButtonToggleGroup group = new MaterialButtonToggleGroup(this);
            group.setSingleSelection(true);
            group.setSelectionRequired(true);
            for (int value = KebItem.MIN; value <= KebItem.MAX; value++) {
                MaterialButton button = new MaterialButton(this, null,
                        com.google.android.material.R.attr.materialButtonOutlinedStyle);
                button.setId(View.generateViewId());
                ToggleStyle.apply(button);
                button.setText(String.valueOf(value));
                button.setTag(value);
                button.setMinWidth(0);
                button.setMinimumWidth(0);
                button.setPadding(0, 0, 0, 0);
                group.addView(button, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }
            container.addView(group, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            srssGroups.put(item, group);
        }

        TextView anchors = new TextView(this);
        anchors.setText(R.string.srss_anchors);
        anchors.setTextSize(12);
        anchors.setTextColor(getColor(R.color.text_light_gray));
        anchors.setPadding(0, 12 * dp, 0, 0);
        container.addView(anchors);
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
                    int value = ((Number) e.getValue()).intValue();
                    for (int i = 0; i < group.getChildCount(); i++) {
                        View child = group.getChildAt(i);
                        if (Integer.valueOf(value).equals(child.getTag())) group.check(child.getId());
                    }
                }
            }
            String phase = doc.getString("menstrualCyclePhase");
            if (phase != null) {
                for (int i = 0; i < spCyclePhase.getCount(); i++) {
                    if (phase.equals(spCyclePhase.getItemAtPosition(i))) spCyclePhase.setSelection(i);
                }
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

    /** Selected value of an SRSS item, or null if nothing is selected. */
    @Nullable
    private Integer selectedValue(MaterialButtonToggleGroup group) {
        int checkedId = group.getCheckedButtonId();
        if (checkedId == View.NO_ID) return null;
        Object tag = group.findViewById(checkedId).getTag();
        return tag instanceof Integer ? (Integer) tag : null;
    }

    private void submitDailyCheckin() {
        if (mAuth.getCurrentUser() == null) {
            Toast.makeText(this, "No user logged in.", Toast.LENGTH_SHORT).show();
            return;
        }

        Map<String, Integer> srss = new HashMap<>();
        for (Map.Entry<KebItem, MaterialButtonToggleGroup> e : srssGroups.entrySet()) {
            Integer value = selectedValue(e.getValue());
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
