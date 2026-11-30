package at.mci.inphase;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

import at.mci.inphase.model.AthleteStatusItem;
import at.mci.inphase.model.User;

/**
 * Adapter for team members in team management (CoachTeamFragment).
 * Shows whether each athlete has checked in today and lets the coach open the detail view.
 */
public class TeamMemberAdapter extends RecyclerView.Adapter<TeamMemberAdapter.ViewHolder> {

    public interface OnMemberClickListener {
        void onMemberClick(User member);
    }

    private final List<AthleteStatusItem> members;
    private final OnMemberClickListener listener;
    private boolean checkinsLoaded;

    public TeamMemberAdapter(List<AthleteStatusItem> members, OnMemberClickListener listener) {
        this.members = members;
        this.listener = listener;
    }

    /** Once today's statuses are loaded, athletes show whether they have checked in. */
    public void setCheckinsLoaded(boolean loaded) {
        this.checkinsLoaded = loaded;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_team_member, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        AthleteStatusItem item = members.get(position);
        User user = item.getAthlete();

        if (user == null) return;

        holder.tvMemberName.setText(user.getName());

        Context context = holder.itemView.getContext();
        String role = user.getRole();
        holder.tvMemberRole.setTextColor(context.getColor(R.color.text_light_gray));
        if (User.ROLE_ATHLETE.equals(role)) {
            if (!checkinsLoaded) {
                holder.tvMemberRole.setText(R.string.role_athlete_label);
            } else if (item.hasCheckedInToday()) {
                holder.tvMemberRole.setText(R.string.team_checked_in_today);
                holder.tvMemberRole.setTextColor(context.getColor(R.color.forest_green));
            } else {
                holder.tvMemberRole.setText(R.string.team_no_checkin_today);
                holder.tvMemberRole.setTextColor(context.getColor(R.color.error_color));
            }
        } else if (User.ROLE_COACH.equals(role)) {
            holder.tvMemberRole.setText(R.string.role_coach_label);
        } else {
            holder.tvMemberRole.setText(Objects.requireNonNullElse(role, ""));
        }

        holder.tvInitials.setText(getInitials(user.getName()));

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onMemberClick(user);
            }
        });
    }

    private String getInitials(String name) {
        if (name == null || name.trim().isEmpty()) return "?";
        String[] parts = name.trim().split("\\s+");
        StringBuilder initials = new StringBuilder();
        if (parts.length > 0 && !parts[0].isEmpty()) {
            initials.append(parts[0].substring(0, 1).toUpperCase(Locale.getDefault()));
        }
        if (parts.length > 1 && !parts[1].isEmpty()) {
            initials.append(parts[1].substring(0, 1).toUpperCase(Locale.getDefault()));
        }
        return initials.toString();
    }

    @Override
    public int getItemCount() {
        return members.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvInitials;
        final TextView tvMemberName;
        final TextView tvMemberRole;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvInitials = itemView.findViewById(R.id.tvInitials);
            tvMemberName = itemView.findViewById(R.id.tvMemberName);
            tvMemberRole = itemView.findViewById(R.id.tvMemberRole);
        }
    }
}
