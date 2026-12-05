package dev.genesshoan.fitnesstrackerapi.stats.dto;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Workout activity for one local calendar day")
public record DashboardActivity(
        @Schema(description = "Calendar day in the user's timezone")
        LocalDate date,

        @Schema(description = "Completed workouts on the day")
        long workouts) {}
