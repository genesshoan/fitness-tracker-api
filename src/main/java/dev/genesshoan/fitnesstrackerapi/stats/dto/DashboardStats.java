package dev.genesshoan.fitnesstrackerapi.stats.dto;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Statistics used by the dashboard")
public record DashboardStats(
        @Schema(description = "Completed workouts in the current calendar month")
        long completedThisMonth,

        @Schema(description = "Completed workouts for the last seven local calendar days")
        List<DashboardActivity> weeklyActivity) {

    public DashboardStats {
        weeklyActivity = List.copyOf(weeklyActivity);
    }
}
