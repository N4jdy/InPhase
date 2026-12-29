
package at.mci.inphase;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.content.Intent;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Source;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import at.mci.inphase.model.TrainingSession;
import at.mci.inphase.model.User;
import at.mci.inphase.model.Workload;
import at.mci.inphase.model.WorkloadItem;

import android.widget.LinearLayout;
import android.widget.Toast;
import android.text.InputFilter;
import android.text.InputType;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestoreException;

import com.google.android.material.textfield.TextInputLayout;
import com.google.android.material.textfield.TextInputEditText;
import android.view.WindowManager;
import android.view.Gravity;

public class TrainingDetailActivity extends AppCompatActivity {

    private WorkloadAdapter workloadAdapter;
    private final List<WorkloadItem> workloadItemList = new ArrayList<>();
    private FirebaseFirestore db;

    private String sessionId;
    private int loadVersion;

    private TextView tvDetailTitle;
    private TextView tvDetailType;
    private TextView tvDetailDate;
    private TextView tvDetailTime;
    private TextView tvDetailDuration;
    private TextView tvDetailNotes;
    private TextView tvDetailStatus;
    private TextView tvNoRatings;
    private TextView tvRpeComparison;

    private MaterialButton btnEditSession;

    private MaterialButton btnCancelSession;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_training_detail);

        db = FirebaseFirestore.getInstance();

        sessionId = getIntent().getStringExtra("sessionId");

        // Connect session information views
        tvDetailTitle = findViewById(R.id.tvDetailTitle);
        tvDetailType = findViewById(R.id.tvDetailType);
        tvDetailDate = findViewById(R.id.tvDetailDate);
        tvDetailTime = findViewById(R.id.tvDetailTime);
        tvDetailDuration = findViewById(R.id.tvDetailDuration);
        tvDetailNotes = findViewById(R.id.tvDetailNotes);
        tvDetailStatus = findViewById(R.id.tvDetailStatus);

        tvNoRatings = findViewById(R.id.tvNoRatings);
        tvRpeComparison = findViewById(R.id.tvRpeComparison);
        btnEditSession = findViewById(R.id.btnEditSession);
        btnCancelSession = findViewById(R.id.btnCancelSession);

        btnCancelSession.setEnabled(false);
        btnCancelSession.setVisibility(View.GONE);

        RecyclerView rvWorkloads = findViewById(R.id.rvWorkloads);

        MaterialToolbar toolbar = findViewById(R.id.topAppBar);
        toolbar.setNavigationOnClickListener(v -> finish());

        // Set up the existing workload RecyclerView
        rvWorkloads.setLayoutManager(new LinearLayoutManager(this));
        workloadAdapter = new WorkloadAdapter(workloadItemList);
        rvWorkloads.setAdapter(workloadAdapter);

        // Editing remains disabled until the edit form is implemented
        btnEditSession.setEnabled(false);
        btnEditSession.setVisibility(View.GONE);
    }

    @Override
    protected void onResume() {
        super.onResume();

        // Reload details when returning to this screen
        loadSessionDetails();
    }

    private boolean isCurrentLoad(int version) {
        return !isFinishing()
                && !isDestroyed()
                && version == loadVersion;
    }

    private void loadSessionDetails() {

        int version = ++loadVersion;

        btnEditSession.setEnabled(false);
        btnEditSession.setVisibility(View.GONE);

        btnCancelSession.setEnabled(false);
        btnCancelSession.setVisibility(View.GONE);

        tvDetailTitle.setText(R.string.session_details_loading);
        tvDetailType.setText("");
        tvDetailDate.setText("");
        tvDetailTime.setText("");
        tvDetailDuration.setText("");
        tvDetailNotes.setText("");
        tvDetailStatus.setText("");

        tvNoRatings.setVisibility(View.GONE);
        tvRpeComparison.setVisibility(View.GONE);

        workloadItemList.clear();
        workloadAdapter.notifyDataSetChanged();

        if (sessionId == null || sessionId.isEmpty()) {
            tvDetailTitle.setText(R.string.session_details_load_error);
            return;
        }

        // Retrieve current session information from Firestore
        db.collection("trainings")
                .document(sessionId)
                .get(Source.SERVER)
                .addOnSuccessListener(doc -> {

                    if (!isCurrentLoad(version)) return;

                    TrainingSession session =
                            doc.toObject(TrainingSession.class);

                    if (session == null
                            || session.getDateTime() <= 0
                            || session.getTeamID() == null) {

                        tvDetailTitle.setText(
                                R.string.session_details_load_error
                        );
                        return;
                    }

                    displaySessionDetails(session);

                    // Load ratings and determine editing eligibility
                    loadWorkloads(session, version);
                })
                .addOnFailureListener(e -> {

                    if (!isCurrentLoad(version)) return;

                    tvDetailTitle.setText(
                            R.string.session_details_load_error
                    );
                });
    }

    private void displaySessionDetails(TrainingSession session) {

        tvDetailTitle.setText(session.getTitle());

        // Session type and corresponding colors
        String type = session.getSessionType();

        if (type == null) {
            type = "";
        }

        tvDetailType.setText(type.replace("_", " "));

        tvDetailType.setTextColor(
                MonthCalendarAdapter.getTrainingColor(type)
        );

        tvDetailType.setBackgroundTintList(
                ColorStateList.valueOf(
                        MonthCalendarAdapter.getTrainingBgColor(type)
                )
        );

        // Format date and scheduled time
        SimpleDateFormat dateFormat = new SimpleDateFormat(
                "EEEE, dd MMMM yyyy",
                Locale.ENGLISH
        );

        SimpleDateFormat timeFormat = new SimpleDateFormat(
                "HH:mm",
                Locale.getDefault()
        );

        Date startDate = new Date(session.getDateTime());

        tvDetailDate.setText(dateFormat.format(startDate));

        String startTime = timeFormat.format(startDate);

        if (session.getPlannedDuration() > 0) {

            Date endDate = new Date(session.calculateEndTime());
            String endTime = timeFormat.format(endDate);

            // Include the end date if the session crosses midnight
            if (!dateFormat.format(startDate).equals(
                    dateFormat.format(endDate))) {

                SimpleDateFormat fullEndFormat =
                        new SimpleDateFormat(
                                "dd.MM.yyyy HH:mm",
                                Locale.getDefault()
                        );

                endTime = fullEndFormat.format(endDate);
            }

            tvDetailTime.setText(getString(
                    R.string.session_time_range,
                    startTime,
                    endTime
            ));

            tvDetailDuration.setText(getString(
                    R.string.session_details_duration,
                    session.getPlannedDuration()
            ));

        } else {

            // Backward compatibility with older sessions
            tvDetailTime.setText(startTime);

            tvDetailDuration.setText(
                    R.string.session_details_duration_unknown
            );
        }

        // Display training notes
        if (session.getNotes() != null
                && !session.getNotes().trim().isEmpty()) {

            tvDetailNotes.setText(session.getNotes());

        } else {

            tvDetailNotes.setText(
                    R.string.session_details_no_notes
            );
        }


        long now = System.currentTimeMillis();

// Reset default status styling
        tvDetailStatus.setTextColor(
                getColor(R.color.forest_green)
        );

        tvDetailStatus.setBackgroundTintList(
                ColorStateList.valueOf(
                        getColor(R.color.pastel_green_light)
                )
        );

        if (session.isCancelled()) {

            String reason = session.getCancellationReason();

            if (reason != null && !reason.trim().isEmpty()) {

                tvDetailStatus.setText(getString(
                        R.string.session_cancelled_status,
                        reason
                ));

            } else {

                tvDetailStatus.setText(
                        R.string.session_cancelled_by_coach
                );
            }

            tvDetailStatus.setTextColor(
                    getColor(R.color.error_color)
            );

            tvDetailStatus.setBackgroundTintList(
                    ColorStateList.valueOf(
                            getColor(R.color.status_red_bg)
                    )
            );

        } else if (session.isUpcomingAt(now)) {

            tvDetailStatus.setText(
                    R.string.session_details_upcoming
            );

        } else if (session.isInProgressAt(now)) {

            tvDetailStatus.setText(
                    R.string.session_details_in_progress
            );

        } else {

            tvDetailStatus.setText(
                    R.string.session_details_finished
            );
        }

    }

    private void loadWorkloads(TrainingSession session, int version) {

        String teamId = session.getTeamID();

        tvNoRatings.setText(
                R.string.session_details_ratings_loading
        );
        tvNoRatings.setVisibility(View.VISIBLE);

        // First check whether this session has any ratings
        db.collection("workloads")
                .whereEqualTo("teamID", teamId)
                .whereEqualTo("sessionID", sessionId)
                .get(Source.SERVER)
                .addOnSuccessListener(workloadSnaps -> {

                    if (!isCurrentLoad(version)) return;

                    if (workloadSnaps.isEmpty()) {

                        tvNoRatings.setText(
                                R.string.session_details_no_ratings
                        );

                        // Only upcoming sessions without ratings
                        // are eligible for editing
                        boolean canEdit = session.isUpcomingAt(
                                System.currentTimeMillis()
                        );

                        btnEditSession.setVisibility(
                                canEdit ? View.VISIBLE : View.GONE
                        );

                        btnEditSession.setEnabled(canEdit);

                        // Cancellation follows the same eligibility rules as editing
                        btnCancelSession.setVisibility(
                                canEdit ? View.VISIBLE : View.GONE
                        );

                        btnCancelSession.setEnabled(canEdit);

                        btnCancelSession.setOnClickListener(v -> {

                            // Check eligibility again when the button is clicked
                            if (!session.isUpcomingAt(System.currentTimeMillis())) {
                                loadSessionDetails();
                                return;
                            }

                            showCancelSessionDialog(session);
                        });

                        btnEditSession.setOnClickListener(v -> {

                            // Check eligibility again when the button is clicked
                            if (!session.isUpcomingAt(System.currentTimeMillis())) {
                                loadSessionDetails();
                                return;
                            }

                            Intent intent = new Intent(
                                    TrainingDetailActivity.this,
                                    AddTrainingActivity.class
                            );

                            intent.putExtra(
                                    AddTrainingActivity.EXTRA_EDIT_SESSION_ID,
                                    sessionId
                            );

                            startActivity(intent);
                        });

                        return;
                    }

                    // Sessions with ratings cannot be edited
                    btnEditSession.setVisibility(View.GONE);

                    // Retrieve athlete names for the workload list
                    db.collection("users")
                            .whereEqualTo("teamID", teamId)
                            .whereEqualTo("role", "Athlete")
                            .get()
                            .addOnSuccessListener(userSnaps -> {

                                if (!isCurrentLoad(version)) return;

                                Map<String, String> userNames =
                                        new HashMap<>();

                                for (DocumentSnapshot doc : userSnaps) {

                                    User user = doc.toObject(User.class);

                                    if (user != null) {
                                        userNames.put(
                                                user.getUserID(),
                                                user.getName()
                                        );
                                    }
                                }

                                workloadItemList.clear();

                                for (DocumentSnapshot doc : workloadSnaps) {

                                    Workload workload =
                                            doc.toObject(Workload.class);

                                    if (workload != null) {

                                        String name = userNames.getOrDefault(
                                                workload.getUserID(),
                                                "Unknown"
                                        );

                                        workloadItemList.add(
                                                new WorkloadItem(name, workload)
                                        );
                                    }
                                }

                                workloadAdapter.notifyDataSetChanged();

                                tvNoRatings.setVisibility(View.GONE);
                                showRpeComparison(session);
                            })
                            .addOnFailureListener(e -> {

                                if (!isCurrentLoad(version)) return;

                                showRatingsError();
                            });
                })
                .addOnFailureListener(e -> {

                    if (!isCurrentLoad(version)) return;

                    showRatingsError();
                });
    }

    /** Planned intensity vs. what the athletes felt (only with ratings and a target RPE). */
    private void showRpeComparison(TrainingSession session) {
        if (workloadItemList.isEmpty()) {
            tvRpeComparison.setVisibility(View.GONE);
            return;
        }
        double sum = 0;
        for (WorkloadItem item : workloadItemList) sum += item.getWorkload().getRpeScore();
        double average = sum / workloadItemList.size();
        int count = workloadItemList.size();

        String text;
        if (session.getPlannedRpe() <= 0) {
            text = getResources().getQuantityString(R.plurals.rpe_average_only, count, average, count);
        } else {
            double diff = average - session.getPlannedRpe();
            int verdict = Math.abs(diff) < 1.0 ? R.string.rpe_as_planned
                    : diff > 0 ? R.string.rpe_harder_than_planned : R.string.rpe_easier_than_planned;
            text = getResources().getQuantityString(R.plurals.rpe_planned_vs_perceived, count,
                    session.getPlannedRpe(), average, count, getString(verdict));
        }
        tvRpeComparison.setText(text);
        tvRpeComparison.setVisibility(View.VISIBLE);
    }

    private void showRatingsError() {

        tvNoRatings.setText(
                R.string.session_details_ratings_error
        );

        tvNoRatings.setVisibility(View.VISIBLE);

        btnEditSession.setEnabled(false);
        btnEditSession.setVisibility(View.GONE);
    }

    private void cancelSession(
            TrainingSession session,
            String reason) {

        final String teamId = session.getTeamID();

        if (sessionId == null || teamId == null) {
            return;
        }

        // Recheck local eligibility
        if (!session.isUpcomingAt(System.currentTimeMillis())) {

            Toast.makeText(
                    this,
                    R.string.session_cancel_locked,
                    Toast.LENGTH_SHORT
            ).show();

            loadSessionDetails();
            return;
        }

        // Prevent repeated clicks or editing during cancellation
        btnCancelSession.setEnabled(false);
        btnEditSession.setEnabled(false);

        DocumentReference sessionRef = db.collection("trainings")
                .document(sessionId);

        final String lockedMessage =
                getString(R.string.session_cancel_locked);

        // Recheck whether athlete ratings exist
        db.collection("workloads")
                .whereEqualTo("teamID", teamId)
                .whereEqualTo("sessionID", sessionId)
                .limit(1)
                .get(Source.SERVER)

                .addOnSuccessListener(ratings -> {

                    if (isFinishing() || isDestroyed()) return;

                    if (!ratings.isEmpty()) {

                        Toast.makeText(
                                this,
                                R.string.session_cancel_locked,
                                Toast.LENGTH_SHORT
                        ).show();

                        loadSessionDetails();
                        return;
                    }

                    // Validate and cancel the existing session
                    db.runTransaction(transaction -> {

                                TrainingSession currentSession =
                                        transaction.get(sessionRef)
                                                .toObject(TrainingSession.class);

                                long now = System.currentTimeMillis();

                                // The session must still exist, belong to the
                                // same team and be upcoming and non-cancelled
                                if (currentSession == null
                                        || !teamId.equals(
                                        currentSession.getTeamID())
                                        || !currentSession.isUpcomingAt(now)) {

                                    throw new FirebaseFirestoreException(
                                            lockedMessage,
                                            FirebaseFirestoreException.Code
                                                    .FAILED_PRECONDITION
                                    );
                                }

                                // Soft cancellation:
                                // preserve all original session information
                                transaction.update(
                                        sessionRef,
                                        "cancelled", true,
                                        "cancellationReason", reason,
                                        "cancelledAt", now
                                );

                                return null;
                            })

                            .addOnSuccessListener(result -> {

                                if (isFinishing() || isDestroyed()) return;

                                Toast.makeText(
                                        this,
                                        R.string.session_cancel_success,
                                        Toast.LENGTH_SHORT
                                ).show();

                                // Refresh details and hide both action buttons
                                loadSessionDetails();
                            })

                            .addOnFailureListener(this::handleCancellationError);
                })

                .addOnFailureListener(this::handleCancellationError);
    }
    private void handleCancellationError(Exception e) {

        if (isFinishing() || isDestroyed()) return;

        Toast.makeText(
                this,
                getString(
                        R.string.session_cancel_error,
                        e.getMessage()
                ),
                Toast.LENGTH_LONG
        ).show();

        // Reload the actual state before allowing another action
        loadSessionDetails();
    }



    private void showCancelSessionDialog(TrainingSession session) {

        // Material input field container
        TextInputLayout inputLayout = new TextInputLayout(this);

        inputLayout.setBoxBackgroundMode(
                TextInputLayout.BOX_BACKGROUND_OUTLINE
        );

        inputLayout.setHint(
                getString(R.string.session_cancel_reason_hint)
        );

        inputLayout.setCounterEnabled(true);
        inputLayout.setCounterMaxLength(250);

        // Material text input
        TextInputEditText etReason =
                new TextInputEditText(inputLayout.getContext());

        etReason.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                        | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        );

        etReason.setMinLines(2);
        etReason.setMaxLines(4);
        etReason.setGravity(Gravity.TOP | Gravity.START);

        etReason.setEnabled(true);
        etReason.setFocusable(true);
        etReason.setFocusableInTouchMode(true);
        etReason.setCursorVisible(true);

        etReason.setFilters(new InputFilter[]{
                new InputFilter.LengthFilter(250)
        });

        inputLayout.addView(
                etReason,
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                )
        );

        // Dialog container
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);

        int padding = Math.round(
                24 * getResources().getDisplayMetrics().density
        );

        container.setPadding(padding, padding, padding, 0);

        container.addView(
                inputLayout,
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                )
        );

        // Create confirmation dialog
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.session_cancel_dialog_title)
                .setMessage(R.string.session_cancel_dialog_message)
                .setView(container)

                .setNegativeButton(
                        R.string.session_cancel_keep,
                        (d, which) -> d.dismiss()
                )

                .setPositiveButton(
                        R.string.session_cancel_confirm,
                        (d, which) -> {

                            String reason = etReason.getText() != null
                                    ? etReason.getText().toString().trim()
                                    : "";

                            cancelSession(session, reason);
                        }
                )

                .create();

        dialog.show();

        // Ensure the dialog accepts keyboard input
        if (dialog.getWindow() != null) {

            dialog.getWindow().clearFlags(
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
            );

            dialog.getWindow().setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                            | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            );
        }

        etReason.requestFocus();

        // Highlight the destructive action
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setTextColor(getColor(R.color.error_color));
    }


}
