package at.mci.inphase;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import at.mci.inphase.health.status.ArssEvaluator;
import at.mci.inphase.health.status.KebItem;
import at.mci.inphase.model.WeeklyCheckin;
import at.mci.inphase.ui.ScaleRows;

/**
 * Weekly ARSS (AEB) questionnaire: 32 items, four per dimension, recovery scales first.
 * Saved to weeklyCheckins/{uid}_{weekStart}; one document per week, editable during that week.
 * Private: it does not change the daily status and is never shared with the coach.
 */
public class WeeklyCheckinActivity extends AppCompatActivity {

    /** Item key -> toggle group, in display order */
    private final Map<String, MaterialButtonToggleGroup> groups = new LinkedHashMap<>();

    private FirebaseFirestore db;
    private MaterialButton btnSave;
    private ProgressBar pbWeekly;
    private LocalDate weekStart;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_weekly_checkin);

        db = FirebaseFirestore.getInstance();
        weekStart = WeeklyCheckin.weekStart(LocalDate.now());

        MaterialToolbar toolbar = findViewById(R.id.topAppBar);
        toolbar.setNavigationOnClickListener(v -> finish());

        findViewById(R.id.tvArssSource).setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(R.string.srss_source_title)
                .setMessage(R.string.questionnaire_source_info)
                .setPositiveButton(android.R.string.ok, null)
                .show());
        if (!getResources().getBoolean(R.bool.arss_items_verified)) {
            findViewById(R.id.tvPlaceholderBanner).setVisibility(View.VISIBLE);
        }

        String[] texts = getResources().getStringArray(R.array.arss_items);
        buildSection(findViewById(R.id.layoutRecoveryItems), texts, true);
        buildSection(findViewById(R.id.layoutStressItems), texts, false);

        btnSave = findViewById(R.id.btnSaveWeekly);
        pbWeekly = findViewById(R.id.pbWeekly);
        btnSave.setOnClickListener(v -> save());

        loadThisWeek();
    }

    private void buildSection(LinearLayout container, String[] texts, boolean recovery) {
        boolean first = true;
        for (KebItem scale : KebItem.values()) {
            if (scale.isRecovery != recovery) continue;
            ScaleRows.addHeading(container, scale.label, first);
            first = false;
            for (int i = 1; i <= ArssEvaluator.ITEMS_PER_SCALE; i++) {
                int position = ArssEvaluator.itemPosition(scale, i);
                String text = position < texts.length ? texts[position] : scale.label + " " + i;
                groups.put(ArssEvaluator.itemKey(scale, i), ScaleRows.add(container, text, false));
            }
        }
        ScaleRows.addNote(container, getString(R.string.srss_anchors));
    }

    /** Prefills the answers if this week's questionnaire was already filled in. */
    private void loadThisWeek() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;
        db.collection(WeeklyCheckin.COLLECTION)
                .document(WeeklyCheckin.documentId(user.getUid(), weekStart))
                .get()
                .addOnSuccessListener(doc -> {
                    if (!doc.exists() || isFinishing()) return;
                    Object items = doc.get("items");
                    if (!(items instanceof Map)) return;
                    for (Map.Entry<?, ?> e : ((Map<?, ?>) items).entrySet()) {
                        MaterialButtonToggleGroup group = groups.get(String.valueOf(e.getKey()));
                        if (group != null && e.getValue() instanceof Number) {
                            ScaleRows.select(group, ((Number) e.getValue()).intValue());
                        }
                    }
                });
    }

    private void save() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            Toast.makeText(this, "No user logged in.", Toast.LENGTH_SHORT).show();
            return;
        }

        Map<String, Integer> items = new HashMap<>();
        for (Map.Entry<String, MaterialButtonToggleGroup> e : groups.entrySet()) {
            Integer value = ScaleRows.selected(e.getValue());
            if (value == null) {
                Toast.makeText(this, R.string.arss_incomplete, Toast.LENGTH_LONG).show();
                return;
            }
            items.put(e.getKey(), value);
        }

        Map<String, Double> scales = new HashMap<>();
        for (Map.Entry<KebItem, Double> e : ArssEvaluator.scaleScores(items).entrySet()) {
            scales.put(e.getKey().name(), e.getValue());
        }

        WeeklyCheckin entry = new WeeklyCheckin();
        entry.setUserID(user.getUid());
        entry.setWeekStart(weekStart.toString());
        entry.setSubmittedAt(System.currentTimeMillis());
        entry.setItems(items);
        entry.setScales(scales);

        pbWeekly.setVisibility(View.VISIBLE);
        btnSave.setEnabled(false);
        db.collection(WeeklyCheckin.COLLECTION)
                .document(WeeklyCheckin.documentId(user.getUid(), weekStart))
                .set(entry)
                .addOnSuccessListener(unused -> {
                    pbWeekly.setVisibility(View.GONE);
                    Toast.makeText(this, R.string.arss_saved, Toast.LENGTH_LONG).show();
                    finish();
                })
                .addOnFailureListener(e -> {
                    pbWeekly.setVisibility(View.GONE);
                    btnSave.setEnabled(true);
                    Toast.makeText(this, getString(R.string.arss_save_failed, e.getMessage()),
                            Toast.LENGTH_LONG).show();
                });
    }
}
