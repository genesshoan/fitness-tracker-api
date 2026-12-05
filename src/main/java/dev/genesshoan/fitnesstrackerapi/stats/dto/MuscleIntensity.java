package dev.genesshoan.fitnesstrackerapi.stats.dto;

import java.util.UUID;

import dev.genesshoan.fitnesstrackerapi.exercise.domain.BodyRegion;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * API representation of one catalog muscle's relative effective-set score.
 */
@Schema(description = "Relative effective-set score from 0.0 to 10.0 for one muscle")
public record MuscleIntensity(
        @Schema(description = "Muscle id") UUID id,

        @Schema(description = "Muscle name", example = "Biceps")
        String name,

        @Schema(description = "Muscle slug", example = "biceps")
        String slug,

        @Schema(description = "Muscle body region", example = "ARMS")
        BodyRegion bodyRegion,

        @Schema(description = "Muscle front view asset") String frontAssetUrl,

        @Schema(description = "Muscle back view asset") String backAssetUrl,

        @Schema(description = "Relative effective-set score from 0.0 to 10.0", example = "10.0")
        double intensity) {}
