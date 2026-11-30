package at.mci.inphase;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import at.mci.inphase.health.DailyStatus;
import at.mci.inphase.model.AthleteStatusItem;
import at.mci.inphase.model.TeamCodes;
import at.mci.inphase.model.User;

public class CoachTeamFragment extends Fragment {

    private TextView tvTeamInviteCode;

    private TeamMemberAdapter memberAdapter;
    private final List<AthleteStatusItem> memberList = new ArrayList<>();

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_coach_team, container, false);

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        tvTeamInviteCode = view.findViewById(R.id.tvTeamInviteCode);
        ImageButton btnCopyCode = view.findViewById(R.id.btnCopyCode);
        RecyclerView rvTeamMembers = view.findViewById(R.id.rvTeamMembers);

        rvTeamMembers.setLayoutManager(new LinearLayoutManager(getContext()));
        memberAdapter = new TeamMemberAdapter(memberList, member -> {
            if (member != null) {
                Intent intent = new Intent(getActivity(), AthleteDetailActivity.class);
                intent.putExtra("athleteId", member.getUserID());
                intent.putExtra("athleteName", member.getName());
                startActivity(intent);
            }
        });
        rvTeamMembers.setAdapter(memberAdapter);

        btnCopyCode.setOnClickListener(v -> {
            String code = tvTeamInviteCode.getText().toString();
            if (!"LOADING...".equals(code) && !"Not found".equals(code)) {
                ClipboardManager clipboard = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
                ClipData clip = ClipData.newPlainText("Team Code", code);
                clipboard.setPrimaryClip(clip);
                Toast.makeText(getContext(), "Code copied! ✓", Toast.LENGTH_SHORT).show();
            }
        });

        loadTeamData();

        return view;
    }

    /**
     * Teams created before teamCodes existed have no lookup entry, so athletes could not
     * join with their code. The coach creates it the first time she opens this tab.
     */
    private void ensureTeamCodeEntry(String code, String teamId) {
        db.collection(TeamCodes.COLLECTION).document(code).get().addOnSuccessListener(doc -> {
            if (!doc.exists()) {
                db.collection(TeamCodes.COLLECTION).document(code).set(TeamCodes.entry(code, teamId));
            }
        });
    }

    private void loadTeamData() {
        if (mAuth.getCurrentUser() == null) return;
        String coachId = mAuth.getCurrentUser().getUid();

        db.collection("users").document(coachId).get().addOnSuccessListener(coachDoc -> {
            if (!coachDoc.exists()) return;
            String teamId = coachDoc.getString("teamID");

            if (teamId != null) {
                // Load team code
                db.collection("teams").document(teamId).get().addOnSuccessListener(teamDoc -> {
                    if (teamDoc.exists()) {
                        String code = teamDoc.getString("inviteCode");
                        tvTeamInviteCode.setText(Objects.requireNonNullElse(code, "Not found"));
                        if (code != null) ensureTeamCodeEntry(code, teamId);
                    }
                });

                // Load members, then mark who has checked in today (from dailyStatus, no check-in data)
                db.collection("users")
                  .whereEqualTo("teamID", teamId)
                  .get()
                  .addOnSuccessListener(queryDocumentSnapshots -> {
                      memberList.clear();
                      for (DocumentSnapshot doc : queryDocumentSnapshots) {
                          User user = doc.toObject(User.class);
                          if (user != null) {
                              memberList.add(new AthleteStatusItem(user));
                          }
                      }
                      sortMembers();
                      memberAdapter.notifyDataSetChanged();
                      loadTodaysCheckins(teamId);
                  })
                  .addOnFailureListener(e -> {
                      if (getContext() != null) {
                          Toast.makeText(getContext(), "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                      }
                  });
            }
        });
    }

    private void loadTodaysCheckins(String teamId) {
        db.collection("dailyStatus")
                .whereEqualTo("teamID", teamId)
                .whereEqualTo("date", LocalDate.now().toString())
                .get()
                .addOnSuccessListener(snapshot -> {
                    if (!isAdded()) return;
                    Map<String, DailyStatus> byUser = new HashMap<>();
                    for (DocumentSnapshot doc : snapshot) {
                        DailyStatus status = doc.toObject(DailyStatus.class);
                        if (status != null && status.getUserID() != null) byUser.put(status.getUserID(), status);
                    }
                    for (AthleteStatusItem item : memberList) {
                        item.setStatus(byUser.get(item.getAthlete().getUserID()));
                    }
                    sortMembers();
                    memberAdapter.setCheckinsLoaded(true);
                    memberAdapter.notifyDataSetChanged();
                });
    }

    /** Coaches first, then athletes without today's check-in, then the rest; alphabetical within. */
    private void sortMembers() {
        memberList.sort(Comparator
                .comparingInt((AthleteStatusItem item) -> rank(item))
                .thenComparing(item -> item.getAthlete().getName() == null ? "" : item.getAthlete().getName(),
                        String.CASE_INSENSITIVE_ORDER));
    }

    private static int rank(AthleteStatusItem item) {
        if (User.ROLE_COACH.equals(item.getAthlete().getRole())) return 0;
        return item.hasCheckedInToday() ? 2 : 1;
    }
}
