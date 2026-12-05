package dev.genesshoan.fitnesstrackerapi.stats.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import dev.genesshoan.fitnesstrackerapi.common.domain.SessionStatus;
import dev.genesshoan.fitnesstrackerapi.exercise.domain.BodyRegion;
import dev.genesshoan.fitnesstrackerapi.exercise.domain.Category;
import dev.genesshoan.fitnesstrackerapi.exercise.domain.ImpactLevel;
import dev.genesshoan.fitnesstrackerapi.stats.repository.projection.DashboardActivityProjection;
import dev.genesshoan.fitnesstrackerapi.stats.repository.projection.ExerciseProgressProjection;
import dev.genesshoan.fitnesstrackerapi.stats.repository.projection.MonthlyVolumeProjection;
import dev.genesshoan.fitnesstrackerapi.stats.repository.projection.MuscleIntensityProjection;
import dev.genesshoan.fitnesstrackerapi.stats.repository.projection.OneRepMaxProjection;
import dev.genesshoan.fitnesstrackerapi.stats.repository.projection.TrainingMetricsProjection;
import dev.genesshoan.fitnesstrackerapi.stats.repository.projection.VolumeSetProjection;
import lombok.RequiredArgsConstructor;

/**
 * JDBC queries for aggregate workout statistics.
 *
 * <p>Queries are user-scoped and use set/session completion flags and time
 * boundaries explicitly.
 */
@Repository
@RequiredArgsConstructor
public class StatsRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public long countCompletedSessionsInMonth(UUID userId, Instant from, Instant to) {
        String sql = """
                SELECT COUNT(*)
                FROM workout_sessions
                WHERE user_id = :userId
                    AND status = :completedStatus
                    AND completed_at >= :fromInstant
                    AND completed_at < :toInstant
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("completedStatus", SessionStatus.COMPLETED.name())
                .addValue("fromInstant", Timestamp.from(from))
                .addValue("toInstant", Timestamp.from(to));
        Long count = jdbcTemplate.queryForObject(sql, params, Long.class);
        return count == null ? 0 : count;
    }

    public List<DashboardActivityProjection> getCompletedSessionsByLocalDay(
            UUID userId, Instant from, Instant to, String timezone) {
        String sql = """
                SELECT (completed_at AT TIME ZONE :timezone)::date AS activity_date, COUNT(*) AS workouts
                FROM workout_sessions
                WHERE user_id = :userId
                    AND status = :completedStatus
                    AND completed_at >= :fromInstant
                    AND completed_at < :toInstant
                GROUP BY activity_date
                ORDER BY activity_date
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("completedStatus", SessionStatus.COMPLETED.name())
                .addValue("fromInstant", Timestamp.from(from))
                .addValue("toInstant", Timestamp.from(to))
                .addValue("timezone", timezone);
        return jdbcTemplate.query(
                sql,
                params,
                (rs, rowNum) -> new DashboardActivityProjection(
                        rs.getObject("activity_date", java.sql.Date.class).toLocalDate(), rs.getLong("workouts")));
    }

    /**
     * Loads distinct completed session timestamps before a boundary.
     *
     * <p>Only completed sessions are considered. The application keeps
     * {@code completed_at} set only on completed sessions, so the status filter
     * is what makes the intent explicit and protects the query from a session
     * that carries a completion timestamp without having been completed.</p>
     *
     * @return timestamps in ascending order; duplicate calendar days remain
     *         until the service converts them to the user's timezone
     */
    public List<Instant> getTrainedDatesBeforeAsc(UUID userId, Instant beforeCompletedAt) {

        String sql = """
                SELECT DISTINCT ws.completed_at
                FROM workout_sessions ws
                WHERE ws.user_id = :userId
                    AND ws.status = :completedStatus
                    AND ws.completed_at < :beforeCompletedAt
                ORDER BY ws.completed_at ASC
            """;

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("beforeCompletedAt", Timestamp.from(beforeCompletedAt))
                .addValue("completedStatus", SessionStatus.COMPLETED.name());

        return jdbcTemplate.query(
                sql, params, (rs, rowNum) -> rs.getTimestamp("completed_at").toInstant());
    }

    /**
     * Aggregates the training totals of a user over every completed session.
     *
     * <p>Only completed sessions and completed sets are counted. The volume is
     * the sum of weight times repetitions, so a set without weight or without
     * repetitions contributes nothing to it, while it still counts as a set, a
     * repetition of its own, or a distinct exercise.</p>
     *
     * @param userId owner of the sessions
     * @return the aggregated totals
     */
    public TrainingMetricsProjection getTrainingMetrics(UUID userId) {

        String sql = """
                WITH completed_sessions AS (
                    SELECT ws.id
                    FROM workout_sessions ws
                    WHERE ws.user_id = :userId
                        AND ws.status = :completedStatus
                ),
                completed_sets AS (
                    SELECT ss.reps, ss.weight_kg, ss.duration_seconds, ss.distance_km, se.exercise_id
                    FROM session_sets ss
                    JOIN session_exercises se ON ss.session_exercise_id = se.id
                    JOIN completed_sessions cs ON cs.id = se.session_id
                    WHERE ss.completed = true
                )
                SELECT
                    (SELECT COUNT(*) FROM completed_sessions) AS total_workouts,
                    (SELECT COUNT(*) FROM completed_sets) AS total_sets,
                    (SELECT COALESCE(SUM(reps), 0) FROM completed_sets) AS total_reps,
                    (SELECT COALESCE(SUM(weight_kg * reps), 0) FROM completed_sets) AS total_volume_kg,
                    (SELECT COALESCE(SUM(EXTRACT(EPOCH FROM (completed_at - started_at))), 0)
                        FROM workout_sessions
                        WHERE user_id = :userId
                            AND status = :completedStatus
                            AND completed_at IS NOT NULL
                            AND started_at IS NOT NULL) AS total_training_seconds,
                    (SELECT COALESCE(SUM(distance_km), 0) FROM completed_sets) AS total_distance_km,
                    (SELECT COUNT(DISTINCT exercise_id) FROM completed_sets) AS distinct_exercises
                """;

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("completedStatus", SessionStatus.COMPLETED.name());

        return jdbcTemplate.queryForObject(
                sql,
                params,
                (rs, rowNum) -> new TrainingMetricsProjection(
                        rs.getLong("total_workouts"),
                        rs.getLong("total_sets"),
                        rs.getLong("total_reps"),
                        rs.getDouble("total_volume_kg"),
                        rs.getLong("total_training_seconds"),
                        rs.getDouble("total_distance_km"),
                        rs.getLong("distinct_exercises")));
    }

    /**
     * Checks whether a user owns a workout session.
     *
     * @param sessionId the session to look for
     * @param userId the owner of the session
     * @return {@code true} if the session exists and belongs to the user
     */
    public boolean existsSession(UUID sessionId, UUID userId) {

        String sql = """
                SELECT EXISTS (
                    SELECT 1
                    FROM workout_sessions ws
                    WHERE ws.id = :sessionId
                        AND ws.user_id = :userId
                )
            """;

        MapSqlParameterSource params =
                new MapSqlParameterSource().addValue("sessionId", sessionId).addValue("userId", userId);

        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(sql, params, Boolean.class));
    }

    /**
     * Loads completed strength sets in one session for volume calculation.
     * Sets without reps or weight are excluded by SQL.
     */
    public List<VolumeSetProjection> getSetsForVolume(UUID sessionId, UUID userId) {

        String sql = """
                SELECT
                    ss.reps,
                    ss.weight_kg
                FROM session_sets ss
                JOIN session_exercises se ON ss.session_exercise_id = se.id
                JOIN workout_sessions ws ON se.session_id = ws.id
                WHERE ss.completed = true
                    AND ss.reps IS NOT NULL
                    AND ss.weight_kg IS NOT NULL
                    AND ws.id = :sessionId
                    AND ws.user_id = :userId
                    AND ws.status = :completedStatus
            """;

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("sessionId", sessionId)
                .addValue("userId", userId)
                .addValue("completedStatus", SessionStatus.COMPLETED.name());

        return jdbcTemplate.query(
                sql, params, (rs, rowNum) -> new VolumeSetProjection(rs.getDouble("weight_kg"), rs.getInt("reps")));
    }

    /**
     * Aggregates completed strength-set volume by calendar month in a timezone.
     *
     * @param userId owner of the sessions
     * @param fromInclusive inclusive instant boundary
     * @param toExclusive exclusive instant boundary
     * @param timezone IANA timezone used to determine each calendar month
     * @return monthly volume ordered chronologically
     */
    public List<MonthlyVolumeProjection> getMonthlyVolume(
            UUID userId, Instant fromInclusive, Instant toExclusive, String timezone) {

        String sql = """
                WITH monthly AS (
                    SELECT
                        DATE_TRUNC('month', ws.completed_at AT TIME ZONE :timezone) AS month,
                        ss.weight_kg * ss.reps AS volume_kg
                    FROM session_sets ss
                    JOIN session_exercises se ON ss.session_exercise_id = se.id
                    JOIN workout_sessions ws ON se.session_id = ws.id
                    WHERE ws.user_id = :userId
                        AND ws.status = :completedStatus
                        AND ws.completed_at >= :fromInclusive
                        AND ws.completed_at < :toExclusive
                        AND ss.completed = true
                        AND ss.reps IS NOT NULL
                        AND ss.weight_kg IS NOT NULL
                )
                SELECT TO_CHAR(month, 'YYYY-MM') AS month, SUM(volume_kg) AS volume_kg
                FROM monthly
                GROUP BY month
                ORDER BY month ASC
            """;

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("fromInclusive", Timestamp.from(fromInclusive))
                .addValue("toExclusive", Timestamp.from(toExclusive))
                .addValue("timezone", timezone)
                .addValue("completedStatus", SessionStatus.COMPLETED.name());

        return jdbcTemplate.query(
                sql,
                params,
                (rs, rowNum) -> new MonthlyVolumeProjection(
                        rs.getString("month"), rs.getBigDecimal("volume_kg").doubleValue()));
    }

    /**
     * Aggregates completed strength-set volume for an instant range.
     *
     * @param userId owner of the sessions
     * @param fromInclusive inclusive instant boundary
     * @param toExclusive exclusive instant boundary
     * @return total volume in kilogram-repetitions
     */
    public double getVolume(UUID userId, Instant fromInclusive, Instant toExclusive) {
        String sql = """
                SELECT COALESCE(SUM(ss.weight_kg * ss.reps), 0.0) AS volume_kg
                FROM session_sets ss
                JOIN session_exercises se ON ss.session_exercise_id = se.id
                JOIN workout_sessions ws ON se.session_id = ws.id
                WHERE ws.user_id = :userId
                    AND ws.status = :completedStatus
                    AND ws.completed_at >= :fromInclusive
                    AND ws.completed_at < :toExclusive
                    AND ss.completed = true
                    AND ss.reps IS NOT NULL
                    AND ss.weight_kg IS NOT NULL
            """;

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("fromInclusive", Timestamp.from(fromInclusive))
                .addValue("toExclusive", Timestamp.from(toExclusive))
                .addValue("completedStatus", SessionStatus.COMPLETED.name());

        return jdbcTemplate.queryForObject(sql, params, Double.class);
    }

    /**
     * Loads the single highest estimated 1RM for a user and exercise.
     * Returns no projection when no qualifying completed set exists.
     */
    public Optional<OneRepMaxProjection> getSetForOneRepMax(UUID userId, UUID exerciseId) {

        String sql = """
                SELECT
                    ss.weight_kg * (1 + ss.reps / 30.0) AS estimated_one_rep_max
                FROM session_sets ss
                JOIN session_exercises se ON ss.session_exercise_id = se.id
                JOIN workout_sessions ws ON se.session_id = ws.id
                WHERE se.exercise_id = :exerciseId
                    AND ss.completed = true
                    AND ss.reps IS NOT NULL
                    AND ss.weight_kg IS NOT NULL
                    AND ws.user_id = :userId
                ORDER BY estimated_one_rep_max DESC
                LIMIT 1
            """;

        MapSqlParameterSource params =
                new MapSqlParameterSource().addValue("exerciseId", exerciseId).addValue("userId", userId);

        return jdbcTemplate
                .query(sql, params, (rs, rowNum) -> new OneRepMaxProjection(rs.getDouble("estimated_one_rep_max")))
                .stream()
                .findFirst();
    }

    /**
     * Loads one best estimated-1RM set per completed session in the half-open
     * {@code [from, to)} interval.
     */
    public List<ExerciseProgressProjection> getExerciseProgressPoints(
            UUID userId, UUID exerciseId, Instant from, Instant to) {

        String sql = """
                WITH ranked_sets AS (
                    SELECT
                        ws.completed_at,
                        ss.weight_kg,
                        ss.reps,
                        ss.weight_kg * (1 + ss.reps / 30.0) AS estimated_one_rep_max,
                        ROW_NUMBER() OVER (PARTITION BY ws.id ORDER BY ss.weight_kg * (1 + ss.reps / 30.0) DESC) AS rn
                    FROM session_sets ss
                    JOIN session_exercises se ON ss.session_exercise_id = se.id
                    JOIN workout_sessions ws ON se.session_id = ws.id
                    WHERE se.exercise_id = :exerciseId
                        AND ws.user_id = :userId
                        AND ws.completed_at >= :from
                        AND ws.completed_at < :to
                        AND ss.completed = true
                        AND ss.reps IS NOT NULL
                        AND ss.weight_kg IS NOT NULL
                )
                SELECT
                    completed_at,
                    weight_kg,
                    reps,
                    estimated_one_rep_max
                FROM ranked_sets
                WHERE rn = 1
                ORDER BY completed_at ASC
            """;

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("exerciseId", exerciseId)
                .addValue("userId", userId)
                .addValue("from", Timestamp.from(from))
                .addValue("to", Timestamp.from(to));

        return jdbcTemplate.query(
                sql,
                params,
                (rs, rowNum) -> new ExerciseProgressProjection(
                        rs.getTimestamp("completed_at").toInstant(),
                        rs.getDouble("weight_kg"),
                        rs.getInt("reps"),
                        rs.getDouble("estimated_one_rep_max")));
    }

    /**
     * Aggregates modality-specific set stimulus for every catalog muscle and
     * impact level within the half-open {@code [from, toExclusive)} interval.
     *
     * <p>This is the first of two required normalization stages: every modality is scaled
     * against its own per-category maximum so strength volume, cardio
     * duration/distance, and mobility duration stay comparable across modalities.
     * {@code StatsService} then applies the second stage, which answers "relative to
     * my strongest muscle in the window". The resulting intensity is an
     * application-level visualization heuristic, not a physiological claim.
     */
    public List<MuscleIntensityProjection> getMuscleIntensity(UUID userId, Instant from, Instant toExclusive) {

        String sql = """
                WITH qualifying_sets AS (
                    SELECT
                        em.muscle_id,
                        em.impact_level,
                        e.category,
                        ss.reps,
                        ss.weight_kg,
                        ss.duration_seconds,
                        ss.distance_km
                    FROM session_sets ss
                    JOIN session_exercises se ON ss.session_exercise_id = se.id
                    JOIN workout_sessions ws ON se.session_id = ws.id
                    JOIN exercises e ON se.exercise_id = e.id
                    JOIN exercise_muscles em ON e.id = em.exercise_id
                    JOIN muscles m ON em.muscle_id = m.id
                    WHERE ws.user_id = :userId
                        AND ws.status = :completedStatus
                        AND ws.completed_at >= :from
                        AND ws.completed_at < :to
                        AND ss.completed = true
                ),
                maxima AS (
                    SELECT
                        MAX(
                            CASE
                                WHEN category = :strengthCategory AND reps > 0 AND weight_kg > 0
                                THEN reps * weight_kg
                            END
                        ) AS max_strength_volume,
                        MAX(
                            CASE
                                WHEN category = :cardioCategory AND duration_seconds > 0
                                THEN duration_seconds
                            END
                        ) AS max_cardio_duration_seconds,
                        MAX(
                            CASE
                                WHEN category = :cardioCategory AND distance_km > 0
                                THEN distance_km
                            END
                        ) AS max_cardio_distance_km,
                        MAX(
                            CASE
                                WHEN category = :mobilityCategory AND duration_seconds > 0
                                THEN duration_seconds
                            END
                        ) AS max_mobility_duration_seconds
                    FROM qualifying_sets
                ),
                calculated_sets AS (
                    SELECT
                        qs.muscle_id,
                        qs.impact_level,
                        CASE qs.category
                            WHEN :strengthCategory THEN
                                1.0 * (1.0 + LN(1.0 + GREATEST(COALESCE(qs.reps, 0), 0))) *
                                CASE
                                    WHEN qs.reps > 0 AND qs.weight_kg > 0
                                    THEN (1.0 + LN(1.0 + (qs.reps * qs.weight_kg))) /
                                        (1.0 + LN(1.0 + m.max_strength_volume))
                                    ELSE 1.0
                                END
                            WHEN :cardioCategory THEN
                                CASE
                                    WHEN qs.duration_seconds > 0 OR qs.distance_km > 0
                                    THEN GREATEST(
                                        CASE
                                            WHEN qs.duration_seconds > 0
                                            THEN (1.0 + LN(1.0 + qs.duration_seconds)) /
                                                (1.0 + LN(1.0 + m.max_cardio_duration_seconds))
                                            ELSE 0.0
                                        END,
                                        CASE
                                            WHEN qs.distance_km > 0
                                            THEN (1.0 + LN(1.0 + qs.distance_km)) /
                                                (1.0 + LN(1.0 + m.max_cardio_distance_km))
                                            ELSE 0.0
                                        END
                                    )
                                    ELSE 1.0
                                END
                            WHEN :mobilityCategory THEN
                                CASE
                                    WHEN qs.duration_seconds > 0
                                    THEN (1.0 + LN(1.0 + qs.duration_seconds)) /
                                        (1.0 + LN(1.0 + m.max_mobility_duration_seconds))
                                    ELSE 0.0
                                END
                            ELSE 0.0
                        END AS stimulus
                    FROM qualifying_sets qs
                    CROSS JOIN maxima m
                ),
                aggregated_stimulus AS (
                    SELECT
                        muscle_id,
                        impact_level,
                        SUM(stimulus) AS raw_stimulus
                    FROM calculated_sets
                    GROUP BY muscle_id, impact_level
                ),
                muscle_assets_aggregated AS (
                    SELECT
                        m.id AS muscle_id,
                        MAX(ma.object_key) FILTER (
                            WHERE ma.variant = 'MALE'
                            AND ma.view = 'FRONT'
                        ) AS front_object_key,
                        MAX(ma.object_key) FILTER (
                            WHERE ma.variant = 'MALE'
                            AND ma.view = 'BACK'
                        ) AS back_object_key
                    FROM muscles m
                    LEFT JOIN muscle_asset_mappings mam ON mam.muscle_id = m.id
                    LEFT JOIN muscle_assets ma ON ma.id = mam.muscle_asset_id
                    GROUP BY m.id
                )
                SELECT
                    m.id AS muscle_id,
                    m.name,
                    m.slug,
                    m.body_region,
                    maa.front_object_key,
                    maa.back_object_key,
                    a.impact_level,
                    COALESCE(a.raw_stimulus, 0.0) AS raw_stimulus
                FROM muscles m
                LEFT JOIN aggregated_stimulus a
                    ON m.id = a.muscle_id
                LEFT JOIN muscle_assets_aggregated maa
                    ON maa.muscle_id = m.id
                ORDER BY m.name ASC, m.id ASC
            """;

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("from", Timestamp.from(from))
                .addValue("to", Timestamp.from(toExclusive))
                .addValue("strengthCategory", Category.STRENGTH.name())
                .addValue("cardioCategory", Category.CARDIO.name())
                .addValue("mobilityCategory", Category.MOBILITY.name())
                .addValue("completedStatus", SessionStatus.COMPLETED.name());

        return jdbcTemplate.query(sql, params, (rs, rowNum) -> {
            String impactLevel = rs.getString("impact_level");
            return new MuscleIntensityProjection(
                    (UUID) rs.getObject("muscle_id"),
                    rs.getString("name"),
                    rs.getString("slug"),
                    BodyRegion.valueOf(rs.getString("body_region")),
                    rs.getString("front_object_key"),
                    rs.getString("back_object_key"),
                    impactLevel == null ? null : ImpactLevel.valueOf(impactLevel),
                    rs.getDouble("raw_stimulus"));
        });
    }

    public List<MuscleIntensityProjection> getSessionMuscleIntensity(UUID sessionId, UUID userId) {
        String sql = """
                WITH muscle_assets_aggregated AS (
                    SELECT
                        m.id AS muscle_id,
                        MAX(ma.object_key) FILTER (WHERE ma.variant = 'MALE' AND ma.view = 'FRONT') AS front_object_key,
                        MAX(ma.object_key) FILTER (WHERE ma.variant = 'MALE' AND ma.view = 'BACK') AS back_object_key
                    FROM muscles m
                    LEFT JOIN muscle_asset_mappings mam ON mam.muscle_id = m.id
                    LEFT JOIN muscle_assets ma ON ma.id = mam.muscle_asset_id
                    GROUP BY m.id
                )
                SELECT
                    m.id AS muscle_id,
                    m.name,
                    m.slug,
                    m.body_region,
                    maa.front_object_key,
                    maa.back_object_key,
                    CASE MAX(
                        CASE em.impact_level
                            WHEN 'PRIMARY' THEN 10.0
                            WHEN 'SECONDARY' THEN 6.0
                            WHEN 'STABILIZER' THEN 3.0
                            ELSE 0.0
                        END
                    )
                        WHEN 10.0 THEN 'PRIMARY'
                        WHEN 6.0 THEN 'SECONDARY'
                        WHEN 3.0 THEN 'STABILIZER'
                        ELSE 'STABILIZER'
                    END AS impact_level,
                    MAX(
                        CASE em.impact_level
                            WHEN 'PRIMARY' THEN 10.0
                            WHEN 'SECONDARY' THEN 6.0
                            WHEN 'STABILIZER' THEN 3.0
                            ELSE 0.0
                        END
                    ) AS raw_stimulus
                FROM session_exercises se
                JOIN workout_sessions ws ON ws.id = se.session_id
                JOIN exercise_muscles em ON em.exercise_id = se.exercise_id
                JOIN muscles m ON m.id = em.muscle_id
                LEFT JOIN muscle_assets_aggregated maa ON maa.muscle_id = m.id
                WHERE se.session_id = :sessionId
                    AND ws.user_id = :userId
                GROUP BY m.id, m.name, m.slug, m.body_region, maa.front_object_key, maa.back_object_key
                ORDER BY m.name ASC, m.id ASC
                """;

        MapSqlParameterSource params =
                new MapSqlParameterSource().addValue("sessionId", sessionId).addValue("userId", userId);

        return jdbcTemplate.query(
                sql,
                params,
                (rs, rowNum) -> new MuscleIntensityProjection(
                        (UUID) rs.getObject("muscle_id"),
                        rs.getString("name"),
                        rs.getString("slug"),
                        BodyRegion.valueOf(rs.getString("body_region")),
                        rs.getString("front_object_key"),
                        rs.getString("back_object_key"),
                        ImpactLevel.valueOf(rs.getString("impact_level")),
                        rs.getDouble("raw_stimulus")));
    }

    private Integer toInteger(Object value) {
        return value == null ? null : ((Number) value).intValue();
    }
}
