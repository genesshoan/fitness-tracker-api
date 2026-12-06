package dev.genesshoan.fitnesstrackerapi.gamification.infrastructure.persistence.projection;

import java.time.Instant;
import java.util.UUID;

/**
 * A completed set with the exercise it belongs to and the session it was
 * performed in.
 *
 * @param setId the identifier of the set
 * @param exerciseId the exercise the set belongs to
 * @param sessionId the session the set belongs to
 * @param reps the performed repetitions
 * @param weightKg the lifted weight
 * @param durationSeconds the performed duration
 * @param distanceKm the covered distance
 * @param completedAt the instant this set was completed
 * @param performedAt the instant the training happened
 * @param completionOrder stable acceptance order for sets with the same completion time
 */
public record TrainingSetProjection(
        UUID setId,
        UUID exerciseId,
        UUID sessionId,
        Integer reps,
        Double weightKg,
        Integer durationSeconds,
        Double distanceKm,
        Instant completedAt,
        Instant performedAt,
        long completionOrder) {

    public TrainingSetProjection(
            UUID setId,
            UUID exerciseId,
            UUID sessionId,
            Integer reps,
            Double weightKg,
            Integer durationSeconds,
            Double distanceKm,
            Instant completedAt,
            Instant performedAt) {
        this(setId, exerciseId, sessionId, reps, weightKg, durationSeconds, distanceKm, completedAt, performedAt, 0);
    }

    public TrainingSetProjection(
            UUID setId,
            UUID exerciseId,
            UUID sessionId,
            Integer reps,
            Double weightKg,
            Integer durationSeconds,
            Double distanceKm,
            Instant performedAt) {
        this(setId, exerciseId, sessionId, reps, weightKg, durationSeconds, distanceKm, performedAt, performedAt, 0);
    }
}
