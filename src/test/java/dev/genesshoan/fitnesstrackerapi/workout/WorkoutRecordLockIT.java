package dev.genesshoan.fitnesstrackerapi.workout;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import dev.genesshoan.fitnesstrackerapi.base.AbstractIntegrationTest;
import dev.genesshoan.fitnesstrackerapi.gamification.application.port.in.EvaluateAchievementsUseCase;
import dev.genesshoan.fitnesstrackerapi.testdata.builder.SessionSetBuilder;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class WorkoutRecordLockIT extends AbstractIntegrationTest {

    @Autowired
    private WorkoutSessionService workoutSessionService;

    @Autowired
    private EvaluateAchievementsUseCase achievements;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void workoutMutationWaitsForRecordLockBeforeLockingItsSet() throws Exception {
        UUID[] ids = transactions.execute(status -> {
            var user = testEntityFactory.createAndPersistUser();
            var exercise = testEntityFactory.createAndPersistExercise();
            var session = testEntityFactory.createAndPersistWorkoutSession(user);
            var sessionExercise = testEntityFactory.createAndPersistSessionExercise(session, exercise);
            var set = testEntityFactory.createAndPersistSessionSet(
                    SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                            .forSessionExercise(sessionExercise)
                            .withSetNumber(1)
                            .withReps(10)
                            .withWeightKg(100.0)
                            .withCompleted(true));
            return new UUID[] {user.getId(), session.getId(), sessionExercise.getId(), set.getId(), exercise.getId()};
        });

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?>[] mutation = new Future<?>[1];
            transactions.executeWithoutResult(status -> {
                achievements.lockForWorkoutMutation(ids[0]);
                mutation[0] = executor.submit(
                        () -> workoutSessionService.markSessionSetIncomplete(ids[1], ids[2], ids[3], ids[0]));

                // Wait until the other transaction is actually blocked on the user's record lock.
                await().atMost(Duration.ofSeconds(10))
                        .untilAsserted(() -> assertThat(jdbc.queryForObject(
                                        "SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock' "
                                                + "AND query LIKE '%SELECT id FROM users WHERE id =%FOR NO KEY UPDATE%'",
                                        Integer.class))
                                .isGreaterThan(0));

                // A rebuild holding the user lock must still be able to lock the set.
                assertThat(jdbc.queryForObject(
                                "SELECT id FROM session_sets WHERE id = ? FOR UPDATE NOWAIT", UUID.class, ids[3]))
                        .isEqualTo(ids[3]);
            });
            mutation[0].get(10, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
            transactions.executeWithoutResult(status -> {
                jdbc.update("DELETE FROM session_exercises WHERE id = ?", ids[2]);
                jdbc.update("DELETE FROM users WHERE id = ?", ids[0]);
                jdbc.update("DELETE FROM exercises WHERE id = ?", ids[4]);
            });
        }
    }
}
