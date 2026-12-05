package dev.genesshoan.fitnesstrackerapi.workout.dto;

import java.time.Instant;

import dev.genesshoan.fitnesstrackerapi.gamification.domain.PersonalRecordMetric;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Personal record established by a session set")
public record PersonalRecordResponse(
        @Schema(description = "Personal record metric") PersonalRecordMetric metric,

        @Schema(description = "Record value") double value,

        @Schema(description = "Weight associated with the record", nullable = true)
        Double weightKg,

        @Schema(description = "Time when the record was established")
        Instant achievedAt) {}
