package dev.genesshoan.fitnesstrackerapi.gamification.infrastructure.persistence;

import java.time.Instant;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

import dev.genesshoan.fitnesstrackerapi.base.AbstractPostgresTest;
import dev.genesshoan.fitnesstrackerapi.common.domain.SessionStatus;
import dev.genesshoan.fitnesstrackerapi.testdata.TestEntityFactory;
import dev.genesshoan.fitnesstrackerapi.testdata.builder.SessionSetBuilder;
import dev.genesshoan.fitnesstrackerapi.testdata.builder.WorkoutSessionBuilder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@Import(TrainingSetRepository.class)
class TrainingSetRepositoryTest extends AbstractPostgresTest {

    @Autowired
    private TrainingSetRepository trainingSetRepository;

    @Autowired
    private TestEntityFactory testEntityFactory;

    @Test
    @DisplayName("Should detect a completed set with a later completion time")
    void hasCompletedSetsAfter_ShouldCheckTheSetCompletionTime() {
        var user = testEntityFactory.createAndPersistUser();
        var exercise = testEntityFactory.createAndPersistExercise();
        Instant sessionStartedAt = Instant.parse("2026-10-01T10:00:00Z");
        var session = testEntityFactory.createAndPersistWorkoutSession(
                WorkoutSessionBuilder.aWorkoutSession(testEntityFactory.faker())
                        .forUser(user)
                        .withStatus(SessionStatus.IN_PROGRESS)
                        .withStartedAt(sessionStartedAt));
        var sessionExercise = testEntityFactory.createAndPersistSessionExercise(session, exercise);
        Instant earlierCompletion = sessionStartedAt.plusSeconds(600);
        Instant laterCompletion = sessionStartedAt.plusSeconds(1200);
        var earlierSet =
                testEntityFactory.createAndPersistSessionSet(SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                        .forSessionExercise(sessionExercise)
                        .withCompleted(true)
                        .withCompletedAt(earlierCompletion));
        var laterSet =
                testEntityFactory.createAndPersistSessionSet(SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                        .forSessionExercise(sessionExercise)
                        .withCompleted(true)
                        .withCompletedAt(laterCompletion));

        assertThat(trainingSetRepository.hasCompletedSetsAfter(
                        user.getId(), exercise.getId(), earlierCompletion, List.of(earlierSet.getId())))
                .isTrue();
        assertThat(trainingSetRepository.hasCompletedSetsAfter(
                        user.getId(),
                        exercise.getId(),
                        earlierCompletion,
                        List.of(earlierSet.getId(), laterSet.getId())))
                .isFalse();
        assertThat(trainingSetRepository.hasCompletedSetsAfter(
                        user.getId(), exercise.getId(), laterCompletion, List.of(laterSet.getId())))
                .isFalse();
    }

    @Test
    @DisplayName("Should order completed sets by their completion timestamps")
    void findCompletedSetsOfExercise_ShouldOrderBySetCompletionTime() {
        // Given
        var user = testEntityFactory.createAndPersistUser();
        var exercise = testEntityFactory.createAndPersistExercise();
        Instant earlierStartedAt = Instant.parse("2026-10-01T10:00:00Z");
        Instant laterCompletedAt = Instant.parse("2026-10-02T10:00:00Z");

        var inProgressSession = testEntityFactory.createAndPersistWorkoutSession(
                WorkoutSessionBuilder.aWorkoutSession(testEntityFactory.faker())
                        .forUser(user)
                        .withStatus(SessionStatus.IN_PROGRESS)
                        .withStartedAt(earlierStartedAt));
        Instant secondSetCompletedAt = earlierStartedAt.plusSeconds(60);
        Instant firstSetCompletedAt = earlierStartedAt.plusSeconds(120);
        var completedSession = testEntityFactory.createAndPersistWorkoutSession(
                WorkoutSessionBuilder.aWorkoutSession(testEntityFactory.faker())
                        .forUser(user)
                        .withStatus(SessionStatus.COMPLETED)
                        .withStartedAt(laterCompletedAt.minusSeconds(3600))
                        .withCompletedAt(laterCompletedAt));

        var inProgressExercise = testEntityFactory.createAndPersistSessionExercise(inProgressSession, exercise);
        var completedExercise = testEntityFactory.createAndPersistSessionExercise(completedSession, exercise);
        var secondCompletedSet =
                testEntityFactory.createAndPersistSessionSet(SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                        .forSessionExercise(inProgressExercise)
                        .withSetNumber(2)
                        .withCompleted(true)
                        .withCompletedAt(secondSetCompletedAt));
        var firstCompletedSet =
                testEntityFactory.createAndPersistSessionSet(SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                        .forSessionExercise(inProgressExercise)
                        .withSetNumber(1)
                        .withCompleted(true)
                        .withCompletedAt(firstSetCompletedAt));
        var laterSessionSet =
                testEntityFactory.createAndPersistSessionSet(SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                        .forSessionExercise(completedExercise)
                        .withCompleted(true)
                        .withCompletedAt(laterCompletedAt));

        // When
        var sets = trainingSetRepository.findCompletedSetsOfExercise(user.getId(), exercise.getId());

        // Then
        assertThat(sets)
                .extracting(set -> set.setId())
                .containsExactly(secondCompletedSet.getId(), firstCompletedSet.getId(), laterSessionSet.getId());
        assertThat(sets)
                .extracting(set -> set.completedAt())
                .containsExactly(secondSetCompletedAt, firstSetCompletedAt, laterCompletedAt);
        assertThat(sets)
                .extracting(set -> set.performedAt())
                .containsExactly(earlierStartedAt, earlierStartedAt, laterCompletedAt);
    }
}
