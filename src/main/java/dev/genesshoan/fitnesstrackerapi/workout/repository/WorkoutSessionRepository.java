package dev.genesshoan.fitnesstrackerapi.workout.repository;

import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import dev.genesshoan.fitnesstrackerapi.workout.domain.WorkoutSession;
import dev.genesshoan.fitnesstrackerapi.workout.dto.WorkoutSessionListItem;

@Repository
public interface WorkoutSessionRepository extends JpaRepository<WorkoutSession, UUID> {

    /**
     * Lists the sessions of a user as list items, without loading the entity graph.
     *
     * <p>The list item is built by a constructor expression, so the query reads
     * the columns of the session and of its routine in a single round trip and
     * never touches a lazy association. The routine is joined on the left,
     * because a session created from scratch has no routine.
     *
     * <p>The count query is declared explicitly. The derived one would have to
     * strip the constructor expression and the formula behind the exercise
     * count, which is more fragile than counting the sessions directly.
     */
    @Query(value = """
        SELECT NEW dev.genesshoan.fitnesstrackerapi.workout.dto.WorkoutSessionListItem(
            s.id,
            s.status,
            s.createdAt,
            s.completedAt,
            s.exerciseCount,
            r.id,
            r.name
        )
        FROM WorkoutSession s
        LEFT JOIN s.routine r
        WHERE s.userId = :userId
        """, countQuery = """
        SELECT COUNT(s)
        FROM WorkoutSession s
        WHERE s.userId = :userId
        """)
    Page<WorkoutSessionListItem> findAllByUserId(UUID userId, Pageable pageable);

    boolean existsByIdAndUserId(UUID id, UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<WorkoutSession> findForUpdateByIdAndUserId(UUID sessionId, UUID userId);

    /**
     * Locks the session and loads its exercises.
     *
     * <p>The join has to be an outer one, a session without exercises is a
     * valid session and the first exercise is added to it right after it is
     * created. An inner join would hide those sessions and make them look
     * like they did not exist.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT DISTINCT ws
        FROM WorkoutSession ws
        LEFT JOIN FETCH ws.exercises
        WHERE ws.id = :id
            AND ws.userId = :userId
        """)
    Optional<WorkoutSession> findForUpdateWithExercises(@Param("id") UUID id, @Param("userId") UUID userId);

    /**
     * Locks the session and loads its exercises together with the catalog exercise of
     * each one.
     *
     * <p>The sets of an exercise are not fetched, a collection bag cannot be fetched
     * together with the exercises bag, so they are loaded lazily when they are read.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT DISTINCT ws
        FROM WorkoutSession ws
        LEFT JOIN FETCH ws.exercises e
        LEFT JOIN FETCH e.exercise
        WHERE ws.id = :id
            AND ws.userId = :userId
        """)
    Optional<WorkoutSession> findForUpdateWithExercisesAndCatalogExercise(
            @Param("id") UUID id, @Param("userId") UUID userId);

    /**
     * Loads a session with its exercises and the catalog exercise of each one.
     *
     * <p>The catalog exercise is fetched because the response maps it for every
     * session exercise. Leaving it lazy turns the mapping into one query per
     * exercise, and it resolves a proxy that outlives the transaction when the
     * mapping happens outside of it.
     */
    @Query("""
        SELECT DISTINCT ws
        FROM WorkoutSession ws
        LEFT JOIN FETCH ws.exercises e
        LEFT JOIN FETCH e.exercise
        WHERE ws.id = :id
            AND ws.userId = :userId
        """)
    Optional<WorkoutSession> findWithExercisesByIdAndUserId(@Param("id") UUID id, @Param("userId") UUID userId);
}
