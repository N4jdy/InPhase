package at.mci.inphase;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import android.text.Editable;
import android.text.TextWatcher;


import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.firestore.Source;
import com.google.firebase.firestore.WriteBatch;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestoreException;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.Date;

import at.mci.inphase.model.TrainingSession;

/**
 * Creates new training sessions for coaches.
 * Configures date, time, session type, title, notes and recurrence.
 */
public class AddTrainingActivity extends AppCompatActivity {
    public static final String EXTRA_EDIT_SESSION_ID = "editSessionId";

    private String editSessionId;
    private boolean saveFinished;
    private EditText etPlannedRpe;
    private String editTeamId;

    private Spinner spTrainingType, spRecurrence;
    private Button btnSelectDate, btnSelectTime, btnSaveTraining;
    private TextView tvSelectedDateTime, tvPlannedEndTime;
    private EditText etTrainingTitle, etTrainingNotes, etRecurrenceCount, etPlannedDuration;

    private TextInputLayout layoutRecurrenceCount;

    private Calendar calendar;
    private FirebaseAuth mAuth;
    private FirebaseFirestore db;



    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_add_training);

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        calendar = Calendar.getInstance();

        MaterialToolbar toolbar = findViewById(R.id.topAppBar);
        toolbar.setNavigationOnClickListener(v -> finish());

        etTrainingTitle = findViewById(R.id.etTrainingTitle);
        spTrainingType = findViewById(R.id.spTrainingType);
        btnSelectDate = findViewById(R.id.btnSelectDate);
        btnSelectTime = findViewById(R.id.btnSelectTime);
        tvSelectedDateTime = findViewById(R.id.tvSelectedDateTime);
        spRecurrence = findViewById(R.id.spRecurrence);
        etRecurrenceCount = findViewById(R.id.etRecurrenceCount);
        layoutRecurrenceCount = findViewById(R.id.layoutRecurrenceCount);
        etTrainingNotes = findViewById(R.id.etTrainingNotes);
        btnSaveTraining = findViewById(R.id.btnSaveTraining);
        etPlannedDuration = findViewById(R.id.etPlannedDuration);
        etPlannedRpe = findViewById(R.id.etPlannedRpe);
        tvPlannedEndTime = findViewById(R.id.tvPlannedEndTime);

        setupSpinners();
        updateDateTimeButtons();

        etPlannedDuration.addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count) {
                updatePlannedEndTime();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        btnSelectDate.setOnClickListener(v -> showDatePicker());
        btnSelectTime.setOnClickListener(v -> showTimePicker());
        btnSaveTraining.setOnClickListener(v -> saveTrainingSession());

        // Check whether we are creating or editing a session
        editSessionId = getIntent().getStringExtra(EXTRA_EDIT_SESSION_ID);

        if (!TextUtils.isEmpty(editSessionId)) {

            toolbar.setTitle(R.string.session_edit_title);
            btnSaveTraining.setText(R.string.session_edit_save);

            // Editing affects only the selected session
            spRecurrence.setSelection(0);
            spRecurrence.setEnabled(false);
            spRecurrence.setVisibility(View.GONE);
            layoutRecurrenceCount.setVisibility(View.GONE);

            TextView tvRecurrenceLabel =
                    findViewById(R.id.tvRecurrenceLabel);

            tvRecurrenceLabel.setText(
                    R.string.session_edit_single_occurrence
            );

            btnSaveTraining.setEnabled(false);

            loadEditableSession();
        }
    }

    private void loadEditableSession() {

        db.collection("trainings")
                .document(editSessionId)
                .get(Source.SERVER)
                .addOnSuccessListener(doc -> {

                    if (isFinishing() || isDestroyed()) return;

                    TrainingSession session =
                            doc.toObject(TrainingSession.class);

                    if (session == null ||
                            TextUtils.isEmpty(session.getTeamID())) {

                        closeEditForm(R.string.session_edit_load_error);
                        return;
                    }

                    // Recheck whether the session is still upcoming
                    if (!session.isUpcomingAt(System.currentTimeMillis())) {

                        closeEditForm(R.string.session_details_edit_locked);
                        return;
                    }

                    editTeamId = session.getTeamID();

                    // Check whether ratings have already been submitted
                    db.collection("workloads")
                            .whereEqualTo("teamID", editTeamId)
                            .whereEqualTo("sessionID", editSessionId)
                            .limit(1)
                            .get(Source.SERVER)
                            .addOnSuccessListener(ratings -> {

                                if (isFinishing() || isDestroyed()) return;

                                if (!ratings.isEmpty() ||
                                        !session.isUpcomingAt(
                                                System.currentTimeMillis())) {

                                    closeEditForm(
                                            R.string.session_details_edit_locked
                                    );
                                    return;
                                }

                                // Pre-fill session title and notes
                                etTrainingTitle.setText(session.getTitle());
                                etTrainingNotes.setText(session.getNotes());

                                // Select the existing training type
                                for (int i = 0;
                                     i < spTrainingType.getCount();
                                     i++) {

                                    if (spTrainingType.getItemAtPosition(i)
                                            .equals(session.getSessionType())) {

                                        spTrainingType.setSelection(i);
                                        break;
                                    }
                                }

                                // Restore scheduled date and time
                                calendar.setTimeInMillis(
                                        session.getDateTime()
                                );

                                // Restore planned duration if available
                                if (session.getPlannedDuration() > 0) {

                                    etPlannedDuration.setText(
                                            String.valueOf(
                                                    session.getPlannedDuration()
                                            )
                                    );

                                } else {
                                    etPlannedDuration.setText("");
                                }

                                etPlannedRpe.setText(session.getPlannedRpe() > 0
                                        ? String.valueOf(session.getPlannedRpe()) : "");

                                updateDateTimeButtons();

                                btnSaveTraining.setEnabled(true);
                            })
                            .addOnFailureListener(e ->
                                    closeEditForm(
                                            R.string.session_edit_load_error
                                    )
                            );
                })
                .addOnFailureListener(e ->
                        closeEditForm(R.string.session_edit_load_error)
                );
    }

    private void closeEditForm(int messageRes) {

        if (isFinishing() || isDestroyed()) return;

        Toast.makeText(
                this,
                messageRes,
                Toast.LENGTH_SHORT
        ).show();

        finish();
    }


    private void setupSpinners() {
        String[] types = {"Team_Training", "Match", "Gym", "Recovery", "Run"};
        ArrayAdapter<String> typeAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, types);
        spTrainingType.setAdapter(typeAdapter);

        String[] recurrences = {"Once", "Weekly", "Monthly"};
        ArrayAdapter<String> recurrenceAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, recurrences);
        spRecurrence.setAdapter(recurrenceAdapter);

        spRecurrence.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position > 0) {
                    layoutRecurrenceCount.setVisibility(View.VISIBLE);
                } else {
                    layoutRecurrenceCount.setVisibility(View.GONE);
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
    }

    private void showDatePicker() {
        new DatePickerDialog(this, (view, year, month, dayOfMonth) -> {
            calendar.set(Calendar.YEAR, year);
            calendar.set(Calendar.MONTH, month);
            calendar.set(Calendar.DAY_OF_MONTH, dayOfMonth);
            updateDateTimeButtons();
        }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void showTimePicker() {
        new TimePickerDialog(this, (view, hourOfDay, minute) -> {
            calendar.set(Calendar.HOUR_OF_DAY, hourOfDay);
            calendar.set(Calendar.MINUTE, minute);
            updateDateTimeButtons();
        }, calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE), true).show();
    }

    private void updateDateTimeButtons() {
        SimpleDateFormat sdfDate = new SimpleDateFormat("dd.MM.yyyy", Locale.getDefault());
        SimpleDateFormat sdfTime = new SimpleDateFormat("HH:mm", Locale.getDefault());

        btnSelectDate.setText(sdfDate.format(calendar.getTime()));
        btnSelectTime.setText(sdfTime.format(calendar.getTime()));

        SimpleDateFormat sdfFull = new SimpleDateFormat("EEEE, MMMM d, yyyy - HH:mm", Locale.ENGLISH);
        tvSelectedDateTime.setText(sdfFull.format(calendar.getTime()));
        updatePlannedEndTime();
    }
    // Returns the planned duration or -1 if the input is invalid.
    private int readPlannedDuration() {
        String input = etPlannedDuration.getText().toString().trim();

        try {
            int duration = Integer.parseInt(input);

            if (duration >= 1 && duration <= 1440) {
                return duration;
            }
        } catch (NumberFormatException e) {
            return -1;
        }

        return -1;
    }

    // Updates the displayed end time based on the planned duration.
    private void updatePlannedEndTime() {
        int duration = readPlannedDuration();

        if (duration == -1) {
            tvPlannedEndTime.setVisibility(View.GONE);
            return;
        }

        long startTime = calendar.getTimeInMillis();
        long endTime = startTime + duration * 60_000L;

        SimpleDateFormat sdf = new SimpleDateFormat(
                "dd.MM.yyyy, HH:mm",
                Locale.getDefault()
        );

        String formattedEndTime = sdf.format(new Date(endTime));

        tvPlannedEndTime.setText(
                getString(R.string.planned_end_time, formattedEndTime)
        );

        tvPlannedEndTime.setVisibility(View.VISIBLE);
    }
    private void saveTrainingSession() {
        String title = etTrainingTitle.getText().toString().trim();
        String notes = etTrainingNotes.getText().toString().trim();
        String type = spTrainingType.getSelectedItem().toString();
        String recurrence = spRecurrence.getSelectedItem().toString();

        if (TextUtils.isEmpty(title)) {
            Toast.makeText(this, "Please enter a title", Toast.LENGTH_SHORT).show();
            return;
        }

        final int plannedDuration = readPlannedDuration();

        if (plannedDuration == -1) {
            etPlannedDuration.setError(
                    getString(R.string.planned_duration_error)
            );
            etPlannedDuration.requestFocus();
            return;
        }
        // Optional target RPE: empty = not set
        final int plannedRpe;
        String rpeStr = etPlannedRpe.getText().toString().trim();
        if (TextUtils.isEmpty(rpeStr)) {
            plannedRpe = 0;
        } else {
            Integer parsedRpe = InputChecks.parseInt(rpeStr, 1, 10);
            if (parsedRpe == null) {
                etPlannedRpe.setError(getString(R.string.planned_rpe_error));
                etPlannedRpe.requestFocus();
                return;
            }
            plannedRpe = parsedRpe;
        }

        // Update an existing session instead of creating a new one
        if (!TextUtils.isEmpty(editSessionId)) {

            saveEditedSession(title, notes, type, plannedDuration, plannedRpe);
            return;
        }

        final int count;
        if (!"Once".equals(recurrence)) {
            String countStr = etRecurrenceCount.getText().toString().trim();
            if (TextUtils.isEmpty(countStr)) {
                Toast.makeText(this, "Please enter the number of repetitions", Toast.LENGTH_SHORT).show();
                return;
            }
            Integer parsedCount = InputChecks.parseInt(countStr, 2, 52);
            if (parsedCount == null) {
                etRecurrenceCount.setError(getString(R.string.training_repetitions_range));
                etRecurrenceCount.requestFocus();
                return;
            }
            count = parsedCount;
        } else {
            count = 1;
        }

        if (mAuth.getCurrentUser() == null) return;
        String coachId = mAuth.getCurrentUser().getUid();

        btnSaveTraining.setEnabled(false);

        db.collection("users").document(coachId).get().addOnSuccessListener(doc -> {
            if (isFinishing() || isDestroyed()) return;
            String teamId = doc.getString("teamID");
            if (teamId == null) {
                Toast.makeText(this, "Team not found", Toast.LENGTH_SHORT).show();
                btnSaveTraining.setEnabled(true);
                return;
            }

            // All sessions of a series in one batch: either all are saved or none
            WriteBatch batch = db.batch();
            for (int stepIdx = 0; stepIdx < count; stepIdx++) {
                String sessionId = db.collection("trainings").document().getId();
                TrainingSession session = new TrainingSession();
                session.setSessionID(sessionId);
                session.setTeamID(teamId);

                Calendar sessionCal = (Calendar) calendar.clone();
                switch (recurrence) {
                    case "Weekly":
                        sessionCal.add(Calendar.WEEK_OF_YEAR, stepIdx);
                        break;
                    case "Monthly":
                        sessionCal.add(Calendar.MONTH, stepIdx);
                        break;
                    default:
                        break;
                }
                session.setDateTime(sessionCal.getTimeInMillis());
                session.setPlannedDuration(plannedDuration);
                session.setPlannedRpe(plannedRpe);

                session.setSessionType(type);
                session.setTitle(title);
                session.setNotes(notes);

                batch.set(db.collection("trainings").document(sessionId), session);
            }

            saveFinished = false;
            batch.commit()
                    .addOnSuccessListener(v -> onSessionsSaved(R.string.sessions_saved))
                    .addOnFailureListener(e -> {
                        if (saveFinished || isFinishing() || isDestroyed()) return;
                        saveFinished = true;
                        btnSaveTraining.setEnabled(true);
                        Toast.makeText(this, getString(R.string.sessions_save_failed, e.getMessage()), Toast.LENGTH_LONG).show();
                    });
            // Offline the server never confirms; Firestore uploads the batch later
            new Handler(Looper.getMainLooper()).postDelayed(
                    () -> onSessionsSaved(R.string.sessions_saved_offline), 6000);
        }).addOnFailureListener(e -> {
            btnSaveTraining.setEnabled(true);
            Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        });
    }

    private void onSessionsSaved(int message) {
        if (saveFinished || isFinishing() || isDestroyed()) return;
        saveFinished = true;
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        finish();
    }

    private void saveEditedSession(
            String title,
            String notes,
            String type,
            int plannedDuration,
            int plannedRpe) {

        if (mAuth.getCurrentUser() == null ||
                TextUtils.isEmpty(editTeamId)) {
            return;
        }

        final long newDateTime = calendar.getTimeInMillis();
        final String teamId = editTeamId;

        // The new scheduled start must be in the future
        if (newDateTime <= System.currentTimeMillis()) {

            Toast.makeText(
                    this,
                    R.string.session_edit_future_required,
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        btnSaveTraining.setEnabled(false);

        DocumentReference sessionRef = db.collection("trainings")
                .document(editSessionId);

        final String lockedMessage =
                getString(R.string.session_details_edit_locked);

        final String futureMessage =
                getString(R.string.session_edit_future_required);

        // Recheck whether any ratings have been submitted
        db.collection("workloads")
                .whereEqualTo("teamID", teamId)
                .whereEqualTo("sessionID", editSessionId)
                .limit(1)
                .get(Source.SERVER)
                .addOnSuccessListener(ratings -> {

                    if (!ratings.isEmpty()) {

                        closeEditForm(
                                R.string.session_details_edit_locked
                        );
                        return;
                    }

                    // Read and update the existing session in a transaction
                    db.runTransaction(transaction -> {

                                TrainingSession currentSession =
                                        transaction.get(sessionRef)
                                                .toObject(TrainingSession.class);

                                long now = System.currentTimeMillis();

                                // Verify that the original session is still editable
                                if (currentSession == null ||
                                        !teamId.equals(currentSession.getTeamID()) ||
                                        !currentSession.isUpcomingAt(now)) {

                                    throw new FirebaseFirestoreException(
                                            lockedMessage,
                                            FirebaseFirestoreException.Code
                                                    .FAILED_PRECONDITION
                                    );
                                }

                                if (newDateTime <= now) {

                                    throw new FirebaseFirestoreException(
                                            futureMessage,
                                            FirebaseFirestoreException.Code
                                                    .FAILED_PRECONDITION
                                    );
                                }

                                // Update only the editable fields
                                transaction.update(
                                        sessionRef,
                                        "title", title,
                                        "notes", notes,
                                        "sessionType", type,
                                        "dateTime", newDateTime,
                                        "plannedDuration", plannedDuration,
                                        "plannedRpe", plannedRpe
                                );

                                return null;
                            })
                            .addOnSuccessListener(result -> {

                                Toast.makeText(
                                        this,
                                        R.string.session_edit_success,
                                        Toast.LENGTH_SHORT
                                ).show();

                                finish();
                            })
                            .addOnFailureListener(e -> {

                                btnSaveTraining.setEnabled(true);

                                Toast.makeText(
                                        this,
                                        "Error: " + e.getMessage(),
                                        Toast.LENGTH_LONG
                                ).show();
                            });
                })
                .addOnFailureListener(e -> {

                    btnSaveTraining.setEnabled(true);

                    Toast.makeText(
                            this,
                            "Error: " + e.getMessage(),
                            Toast.LENGTH_LONG
                    ).show();
                });
    }

}
