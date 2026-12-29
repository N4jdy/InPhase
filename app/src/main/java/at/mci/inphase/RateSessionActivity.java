package at.mci.inphase;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Source;

import java.util.Locale;

import at.mci.inphase.health.DailyStatusSync;
import at.mci.inphase.model.Workload;
import at.mci.inphase.model.TrainingSession;

/**
 * Activity for athletes to rate completed sessions.
 * Records the RPE value (Rating of Perceived Exertion, scale 1-10) and the session duration.
 */
public class RateSessionActivity extends AppCompatActivity {

    private TextView tvRpeLabel;
    private MaterialButtonToggleGroup tgRpe;
    private EditText etDuration;
    private Button btnSaveWorkload;

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;

    private String sessionId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_rate_session);

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        MaterialToolbar toolbar = findViewById(R.id.topAppBar);
        if (toolbar != null) {
            toolbar.setNavigationOnClickListener(v -> finish());
        }

        if (mAuth.getCurrentUser() == null) {
            Toast.makeText(this, "No logged-in user found.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        sessionId = getIntent().getStringExtra("sessionId");
        String trainingTitle = getIntent().getStringExtra("trainingTitle");

        TextView tvTrainingInfo = findViewById(R.id.tvTrainingInfo);
        tvRpeLabel = findViewById(R.id.tvRpeLabel);
        tgRpe = findViewById(R.id.tgRpe);
        etDuration = findViewById(R.id.etDuration);
        btnSaveWorkload = findViewById(R.id.btnSaveWorkload);

        if (trainingTitle != null) {
            tvTrainingInfo.setText(getString(R.string.training_title_format, trainingTitle));
        } else {
            tvTrainingInfo.setText("Session not found");
        }

        tgRpe.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (isChecked && checkedId != View.NO_ID) {
                Button b = findViewById(checkedId);
                if (b != null) {
                    tvRpeLabel.setText(String.format(Locale.getDefault(), "Selected: %s", b.getText().toString()));
                }
            }
        });

        btnSaveWorkload.setOnClickListener(v -> saveWorkload());

        checkFutureSessionAndAlreadyRated();
    }

    private void checkFutureSessionAndAlreadyRated() {
        if (sessionId != null) {
            db.collection("trainings").document(sessionId).get().addOnSuccessListener(doc -> {
                if (isFinishing() || isDestroyed()) return;
                if (doc.exists()) {
                    Long dateTime = doc.getLong("dateTime");
                    if (dateTime != null) {
                        java.time.LocalDate sessionDate = java.time.Instant.ofEpochMilli(dateTime)
                                .atZone(java.time.ZoneId.systemDefault()).toLocalDate();
                        if (sessionDate.isAfter(java.time.LocalDate.now())) {
                            at.mci.inphase.ui.WarningDialog.showFutureDateWarning(this, () -> finish());
                            return;
                        } else if (sessionDate.isBefore(java.time.LocalDate.now().minusDays(7))) {
                            at.mci.inphase.ui.WarningDialog.showPastLimitWarning(this, () -> finish(), () -> {
                                startActivity(new Intent(this, SettingsActivity.class));
                                finish();
                            });
                            return;
                        }
                    }
                }
                checkIfAlreadyRated();
            }).addOnFailureListener(e -> checkIfAlreadyRated());
        } else {
            checkIfAlreadyRated();
        }
    }

    private int getButtonIdForRpe(int rpe) {
        switch (rpe) {
            case 1: return R.id.rpe1;
            case 2: return R.id.rpe2;
            case 3: return R.id.rpe3;
            case 4: return R.id.rpe4;
            case 5: return R.id.rpe5;
            case 6: return R.id.rpe6;
            case 7: return R.id.rpe7;
            case 8: return R.id.rpe8;
            case 9: return R.id.rpe9;
            case 10: return R.id.rpe10;
            default: return 0;
        }
    }

    private void checkIfAlreadyRated() {
        if (mAuth.getCurrentUser() == null || sessionId == null) return;

        String userId = mAuth.getCurrentUser().getUid();
        String workloadId = sessionId + "_" + userId;

        db.collection("workloads").document(workloadId).get().addOnCompleteListener(task -> {
            if (isDestroyed() || isFinishing()) return;
            if (task.isSuccessful() && task.getResult() != null && task.getResult().exists()) {
                // Already rated, lock the input fields
                btnSaveWorkload.setEnabled(false);
                btnSaveWorkload.setText("Already rated");

                int childCount = tgRpe.getChildCount();
                for (int childIdx = 0; childIdx < childCount; childIdx++) {
                    View child = tgRpe.getChildAt(childIdx);
                    if (child != null) {
                        child.setEnabled(false);
                    }
                }
                etDuration.setEnabled(false);

                Long rpe = task.getResult().getLong("rpeScore");
                Long duration = task.getResult().getLong("duration");
                if (rpe != null) {
                    tvRpeLabel.setText(String.format(Locale.getDefault(), "RPE value: %d", rpe));
                    int buttonId = getButtonIdForRpe(rpe.intValue());
                    if (buttonId != 0) {
                        tgRpe.check(buttonId);
                    }
                }
                if (duration != null) {
                    etDuration.setText(String.valueOf(duration));
                }
            }
        });
    }

    private void saveWorkload() {
        if (sessionId == null) {
            Toast.makeText(this, "No session selected", Toast.LENGTH_SHORT).show();
            return;
        }

        String durationStr = etDuration.getText().toString().trim();
        if (TextUtils.isEmpty(durationStr)) {
            Toast.makeText(this, "Please enter the duration", Toast.LENGTH_SHORT).show();
            return;
        }

        int checkedId = tgRpe.getCheckedButtonId();
        if (checkedId == View.NO_ID) {
            Toast.makeText(this, "Please select an RPE value", Toast.LENGTH_SHORT).show();
            return;
        }

        Button b = findViewById(checkedId);
        if (b == null) {
            Toast.makeText(this, "Please select an RPE value", Toast.LENGTH_SHORT).show();
            return;
        }

        int rpeScore;
        try {
            rpeScore = Integer.parseInt(b.getText().toString());
        } catch (NumberFormatException e) {
            return;
        }

        Integer parsedDuration = InputChecks.parseInt(durationStr, 1, 600);
        if (parsedDuration == null) {
            etDuration.setError(getString(R.string.rating_duration_range));
            etDuration.requestFocus();
            return;
        }
        int duration = parsedDuration;
        if (mAuth.getCurrentUser() == null) return;
        String userId = mAuth.getCurrentUser().getUid();

        String workloadId = sessionId + "_" + userId; // A user can rate a session only once

        Workload workload = new Workload(workloadId, sessionId, userId, rpeScore, duration);

        btnSaveWorkload.setEnabled(false);

        // Team and date come from the session: the coach may read the rating,
        // and the daily load is assigned to the session's day
        db.collection("trainings").document(sessionId).get(Source.SERVER)            .continueWithTask(task -> {
                DocumentSnapshot session = task.getResult();
                if (session == null || !session.exists()) {
                    throw new IllegalStateException("Session not found");
                }
                workload.setTeamID(session.getString("teamID"));

                // Validate session eligibility before saving the workload
                TrainingSession trainingSession = session.toObject(TrainingSession.class);
                    if (trainingSession != null && trainingSession.isCancelled()) {

                        throw new IllegalStateException(
                                getString(R.string.session_cancelled_not_rateable)
                        );
                    }

                if (trainingSession == null ||
                        !trainingSession.canRateAt(System.currentTimeMillis())) {
                    throw new IllegalStateException(
                            getString(R.string.session_rating_not_available)
                    );
                }

                workload.setSessionDate(trainingSession.getDateTime());
                return db.collection("workloads").document(workloadId).set(workload);
            })
            .addOnSuccessListener(aVoid -> {
                Toast.makeText(this, "Rating saved!", Toast.LENGTH_SHORT).show();
                // Load changed: update today's status for the coach
                DailyStatusSync.refreshToday(getApplicationContext());
                finish();
            })
            .addOnFailureListener(e -> {
                Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                btnSaveWorkload.setEnabled(true);
            });
    }
}
