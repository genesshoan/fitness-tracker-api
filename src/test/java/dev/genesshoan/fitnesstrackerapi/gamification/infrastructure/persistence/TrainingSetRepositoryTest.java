package dev.genesshoan.fitnesstrackerapi.gamification.infrastructure.persistence;

import java.time.Instant;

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
    @DisplayName("Should order completed sets by the timestamp used for their history")
    void findCompletedSetsOfExercise_ShouldOrderInProgressSessionsByStartTime() {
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
        var completedSession = testEntityFactory.createAndPersistWorkoutSession(
                WorkoutSessionBuilder.aWorkoutSession(testEntityFactory.faker())
                        .forUser(user)
                        .withStatus(SessionStatus.COMPLETED)
                        .withStartedAt(laterCompletedAt.minusSeconds(3600))
                        .withCompletedAt(laterCompletedAt));

        var inProgressExercise = testEntityFactory.createAndPersistSessionExercise(inProgressSession, exercise);
        var completedExercise = testEntityFactory.createAndPersistSessionExercise(completedSession, exercise);
        var inProgressSet =
                testEntityFactory.createAndPersistSessionSet(SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                        .forSessionExercise(inProgressExercise)
                        .withCompleted(true));
        var completedSet =
                testEntityFactory.createAndPersistSessionSet(SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                        .forSessionExercise(completedExercise)
                        .withCompleted(true));

        // When
        var sets = trainingSetRepository.findCompletedSetsOfExercise(user.getId(), exercise.getId());

        // Then
        assertThat(sets).extracting(set -> set.setId()).containsExactly(inProgressSet.getId(), completedSet.getId());
        assertThat(sets).extracting(set -> set.performedAt()).containsExactly(earlierStartedAt, laterCompletedAt);
    }
}
