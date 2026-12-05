package dev.genesshoan.fitnesstrackerapi.stats.repository.projection;

import java.util.UUID;

import dev.genesshoan.fitnesstrackerapi.exercise.domain.BodyRegion;
import dev.genesshoan.fitnesstrackerapi.exercise.domain.ImpactLevel;

/** JDBC projection for effective-set counts grouped by impact level. */
public record MuscleIntensityProjection(
        UUID muscleId,
        String name,
        String slug,
        BodyRegion bodyRegion,
        String frontObjectKey,
        String backObjectKey,
        ImpactLevel impactLevel,
        double rawStimulus) {}
