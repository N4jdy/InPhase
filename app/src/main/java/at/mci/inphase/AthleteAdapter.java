package at.mci.inphase;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import at.mci.inphase.health.DailyStatus;
import at.mci.inphase.health.status.Domain;
import at.mci.inphase.health.status.StatusLevel;
import at.mci.inphase.model.AthleteStatusItem;
import at.mci.inphase.model.User;

/**
 * Athlete list on the coach dashboard. Shows only what the athlete shares through dailyStatus:
 * the overall status, the colour of each shared domain and, for fully shared domains, the reasons.
 */
public class AthleteAdapter extends RecyclerView.Adapter<AthleteAdapter.ViewHolder> {

    public interface OnAthleteClickListener {
        void onAthleteClick(User athlete);
    }

    private final List<AthleteStatusItem> athletes;
    private final OnAthleteClickListener listener;

    public AthleteAdapter(List<AthleteStatusItem> athletes, OnAthleteClickListener listener) {
        this.athletes = athletes;
        this.listener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_athlete_status, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        AthleteStatusItem item = athletes.get(position);
        User athlete = item.getAthlete();
        Context context = holder.itemView.getContext();

        String name = athlete != null ? athlete.getName() : "Athlete";
        holder.tvAthleteName.setText(name);
        holder.tvAthleteInitials.setText(getInitials(name));

        DailyStatus status = item.getStatus();
        StatusLevel level = item.getLevel();
        holder.imgStatusDot.setBackgroundTintList(ColorStateList.valueOf(AthleteTodayFragment.statusColor(context, level)));
        holder.tvStatusPill.setText(pillText(level));
        holder.tvStatusPill.setBackgroundTintList(ColorStateList.valueOf(context.getColor(statusBackground(level))));

        if (status == null) {
            holder.tvAthleteStatusSub.setText(R.string.status_checkin_pending);
        } else if (item.isUnavailable()) {
            holder.tvAthleteStatusSub.setText(R.string.coach_athlete_unavailable);
        } else if (level == StatusLevel.GREY) {
            holder.tvAthleteStatusSub.setText(item.hasCheckedInToday()
                    ? R.string.coach_status_baseline : R.string.status_checkin_pending);
        } else {
            holder.tvAthleteStatusSub.setText(statusText(level));
        }

        // First shared reason, or a hint that today's check-in is still missing
        String badge = null;
        if (status != null && status.getReasons() != null && !status.getReasons().isEmpty()) {
            badge = status.getReasons().get(0);
            if (status.getReasons().size() > 1) badge += " (+" + (status.getReasons().size() - 1) + ")";
        } else if (status != null && !item.hasCheckedInToday()) {
            badge = context.getString(R.string.status_checkin_pending);
        }
        holder.tvWarningBadge.setVisibility(badge == null ? View.GONE : View.VISIBLE);
        if (badge != null) holder.tvWarningBadge.setText(badge);

        holder.tvDomainSummary.setText(domainSummary(context, status));

        holder.itemView.setOnClickListener(v -> {
            if (listener != null && athlete != null) {
                listener.onAthleteClick(athlete);
            }
        });
    }

    /** "● Subjective ● Load" with each dot in the domain's colour; only shared domains appear. */
    static CharSequence domainSummary(Context context, DailyStatus status) {
        if (status == null) return "";
        Map<String, String> domains = status.getDomains();
        if (domains == null || domains.isEmpty()) return context.getString(R.string.coach_domains_private);
        SpannableStringBuilder text = new SpannableStringBuilder();
        for (Domain domain : Domain.values()) {
            String key = domains.get(domain.key);
            if (key == null) continue;
            if (text.length() > 0) text.append("  ");
            int start = text.length();
            text.append("●");
            text.setSpan(new ForegroundColorSpan(AthleteTodayFragment.statusColor(context, levelOf(key))),
                    start, start + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.append(' ').append(domain.label);
        }
        return text;
    }

    static StatusLevel levelOf(String key) {
        for (StatusLevel level : StatusLevel.values()) {
            if (level.key.equals(key)) return level;
        }
        return StatusLevel.GREY;
    }

    static int pillText(StatusLevel level) {
        switch (level) {
            case GREEN: return R.string.coach_pill_green;
            case YELLOW: return R.string.coach_pill_yellow;
            case RED: return R.string.coach_pill_red;
            default: return R.string.coach_pill_grey;
        }
    }

    static int statusText(StatusLevel level) {
        switch (level) {
            case GREEN: return R.string.status_recovered;
            case YELLOW: return R.string.status_moderate;
            case RED: return R.string.status_low;
            default: return R.string.coach_status_baseline;
        }
    }

    static int statusBackground(StatusLevel level) {
        switch (level) {
            case GREEN: return R.color.status_green_bg;
            case YELLOW: return R.color.status_yellow_bg;
            case RED: return R.color.status_red_bg;
            default: return R.color.status_grey_bg;
        }
    }

    /**
     * Builds the initials (e.g. "Leon Goretzka" -> "LG") for the round avatar badge.
     */
    static String getInitials(String name) {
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
        return athletes.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        final View imgStatusDot;
        final TextView tvAthleteInitials;
        final TextView tvAthleteName;
        final TextView tvAthleteStatusSub;
        final TextView tvWarningBadge;
        final TextView tvStatusPill;
        final TextView tvDomainSummary;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            imgStatusDot = itemView.findViewById(R.id.imgStatusDot);
            tvAthleteInitials = itemView.findViewById(R.id.tvAthleteInitials);
            tvAthleteName = itemView.findViewById(R.id.tvAthleteName);
            tvAthleteStatusSub = itemView.findViewById(R.id.tvAthleteStatusSub);
            tvWarningBadge = itemView.findViewById(R.id.tvWarningBadge);
            tvStatusPill = itemView.findViewById(R.id.tvStatusPill);
            tvDomainSummary = itemView.findViewById(R.id.tvDomainSummary);
        }
    }
}
