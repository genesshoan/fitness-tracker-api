package dev.genesshoan.fitnesstrackerapi.stats.dto;

/** Muscle intensity response for a session or inclusive local-date range. */
import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Relative muscle intensity visualization data for the requested result")
public record MuscleIntensityResponse(
        @Schema(description = "Inclusive start of the selected date range; null for a session", example = "2026-09-01")
        LocalDate from,

        @Schema(description = "Inclusive end of the selected date range; null for a session", example = "2026-09-30")
        LocalDate to,

        @Schema(description = "Base assets used to render the muscle visualization")
        MuscleBaseAssets baseAssets,

        @Schema(description = "Every catalog muscle, including muscles with zero intensity")
        List<MuscleIntensity> muscles) {}
