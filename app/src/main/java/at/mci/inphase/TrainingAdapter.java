package at.mci.inphase;

import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.graphics.Paint;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import at.mci.inphase.model.TrainingSession;

public class TrainingAdapter extends RecyclerView.Adapter<TrainingAdapter.ViewHolder> {

    private final List<TrainingSession> trainings;

    public TrainingAdapter(List<TrainingSession> trainings) {
        this.trainings = trainings;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_training, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        TrainingSession session = trainings.get(position);

        holder.tvTitle.setText(session.getTitle());

        String type = session.getSessionType();
        String typeText = java.util.Objects.requireNonNullElse(type, "");
        String details = (session.getNotes() != null && !session.getNotes().isEmpty()) 
                ? typeText + " • " + session.getNotes() 
                : typeText;
        holder.tvType.setText(details);

        SimpleDateFormat timeSdf = new SimpleDateFormat("HH:mm", Locale.getDefault());
        String startTime = timeSdf.format(
                new Date(session.getDateTime())
        );

        if (session.getPlannedDuration() > 0) {
            String endTime = timeSdf.format(
                    new Date(session.calculateEndTime())
            );

            holder.tvTimeBadge.setText(
                    holder.itemView.getContext().getString(
                            R.string.session_time_range,
                            startTime,
                            endTime
                    )
            );
        } else {
            holder.tvTimeBadge.setText(startTime);
        }

        // Set type icon & colors
        int iconColor = MonthCalendarAdapter.getTrainingColor(type);
        int iconBgColor = MonthCalendarAdapter.getTrainingBgColor(type);
        int iconRes = getIconForType(type);

        holder.frameBadge.setBackgroundTintList(ColorStateList.valueOf(iconBgColor));
        holder.imgIcon.setImageResource(iconRes);
        holder.imgIcon.setImageTintList(ColorStateList.valueOf(iconColor));


// Display cancelled sessions differently
        boolean cancelled = session.isCancelled();

        int grey = holder.itemView.getContext()
                .getColor(R.color.text_light_gray);

        int red = holder.itemView.getContext()
                .getColor(R.color.error_color);

        if (cancelled) {

            holder.tvTitle.setPaintFlags(
                    holder.tvTitle.getPaintFlags()
                            | Paint.STRIKE_THRU_TEXT_FLAG
            );

            holder.tvTitle.setTextColor(grey);

            holder.tvType.setText(
                    R.string.session_cancelled_by_coach
            );

            holder.tvType.setTextColor(red);

            holder.imgIcon.setImageTintList(
                    ColorStateList.valueOf(grey)
            );

            holder.frameBadge.setBackgroundTintList(
                    ColorStateList.valueOf(
                            holder.itemView.getContext()
                                    .getColor(R.color.status_grey_bg)
                    )
            );

        } else {

            // Reset styling when RecyclerView reuses the view
            holder.tvTitle.setPaintFlags(
                    holder.tvTitle.getPaintFlags()
                            & ~Paint.STRIKE_THRU_TEXT_FLAG
            );

            holder.tvTitle.setTextColor(
                    holder.itemView.getContext()
                            .getColor(R.color.text_dark)
            );

            holder.tvType.setTextColor(grey);
        }

    }

    private int getIconForType(String type) {
        if (type == null) return R.drawable.ic_runner;
        switch (type) {
            case "Match":
                return R.drawable.ic_match;
            case "Gym":
                return R.drawable.ic_gym;
            case "Recovery":
                return R.drawable.ic_heart_pulse;
            case "Run":
            case "Team_Training":
            default:
                return R.drawable.ic_runner;
        }
    }

    @Override
    public int getItemCount() {
        return trainings.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        final View frameBadge;
        final ImageView imgIcon;
        final TextView tvTitle;
        final TextView tvType;
        final TextView tvTimeBadge;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            frameBadge = itemView.findViewById(R.id.frameTypeIconBadge);
            imgIcon = itemView.findViewById(R.id.imgTypeIcon);
            tvTitle = itemView.findViewById(R.id.tvTrainingTitle);
            tvType = itemView.findViewById(R.id.tvTrainingType);
            tvTimeBadge = itemView.findViewById(R.id.tvTrainingTimeBadge);
        }
    }
}
