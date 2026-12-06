package dev.genesshoan.fitnesstrackerapi.gamification.infrastructure.persistence;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.data.domain.PageRequest;

import dev.genesshoan.fitnesstrackerapi.base.AbstractPostgresTest;
import dev.genesshoan.fitnesstrackerapi.common.domain.SessionStatus;
import dev.genesshoan.fitnesstrackerapi.gamification.domain.AchievementCategory;
import dev.genesshoan.fitnesstrackerapi.gamification.domain.AchievementDefinition;
import dev.genesshoan.fitnesstrackerapi.gamification.domain.AchievementMetric;
import dev.genesshoan.fitnesstrackerapi.gamification.domain.AchievementScope;
import dev.genesshoan.fitnesstrackerapi.gamification.domain.ComparisonOperator;
import dev.genesshoan.fitnesstrackerapi.gamification.domain.RuleType;
import dev.genesshoan.fitnesstrackerapi.testdata.TestEntityFactory;
import dev.genesshoan.fitnesstrackerapi.testdata.builder.SessionSetBuilder;
import dev.genesshoan.fitnesstrackerapi.testdata.builder.WorkoutSessionBuilder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

public class UserAchievementRepositoryTest extends AbstractPostgresTest {

    @Autowired
    UserAchievementRepository userAchievementRepository;

    @Autowired
    AchievementDefinitionRepository achievementDefinitionRepository;

    @Autowired
    TestEntityFactory testEntityFactory;

    @Autowired
    TestEntityManager entityManager;

    @Test
    @DisplayName("Should create the state of an achievement on the first progress")
    void upsert_ShouldCreateTheRowOnTheFirstProgress() {
        // Given
        var user = testEntityFactory.createAndPersistUser();
        var definition = createDefinition("TEST_FIRST_PROGRESS");

        // When
        userAchievementRepository.upsert(
                UUID.randomUUID(), user.getId(), definition.getId(), null, 7.0, false, null, null, null);
        entityManager.flush();
        entityManager.clear();

        // Then
        var result =
                userAchievementRepository.findByUserIdAndDefinitionAndExercise(user.getId(), definition.getId(), null);
        assertThat(result).isPresent();
        assertThat(result.get().getProgressValue()).isEqualTo(7.0);
        assertThat(result.get().isUnlocked()).isFalse();
    }

    @Test
    @DisplayName("Should keep the best progress and never move it backwards")
    void upsert_ShouldKeepTheBestProgress() {
        // Given
        var user = testEntityFactory.createAndPersistUser();
        var definition = createDefinition("TEST_BEST_PROGRESS");
        userAchievementRepository.upsert(
                UUID.randomUUID(), user.getId(), definition.getId(), null, 12.0, false, null, null, null);

        // When
        userAchievementRepository.upsert(
                UUID.randomUUID(), user.getId(), definition.getId(), null, 3.0, false, null, null, null);
        entityManager.flush();
        entityManager.clear();

        // Then
        var result =
                userAchievementRepository.findByUserIdAndDefinitionAndExercise(user.getId(), definition.getId(), null);
        assertThat(result).isPresent();
        assertThat(result.get().getProgressValue()).isEqualTo(12.0);
        assertThat(userAchievementRepository.findByUserIdAndDefinitionIdIn(user.getId(), List.of(definition.getId())))
                .hasSize(1);
    }

    @Test
    @DisplayName("Should keep the instant of the first unlock")
    void upsert_ShouldKeepTheFirstUnlockInstant() {
        // Given
        var user = testEntityFactory.createAndPersistUser();
        var definition = createDefinition("TEST_UNLOCK_INSTANT");
        var firstUnlock = Instant.parse("2026-10-01T10:00:00Z");
        userAchievementRepository.upsert(
                UUID.randomUUID(), user.getId(), definition.getId(), null, 10.0, true, firstUnlock, null, null);

        // When
        userAchievementRepository.upsert(
                UUID.randomUUID(),
                user.getId(),
                definition.getId(),
                null,
                20.0,
                true,
                Instant.parse("2026-10-20T10:00:00Z"),
                null,
                null);
        entityManager.flush();
        entityManager.clear();

        // Then
        var result =
                userAchievementRepository.findByUserIdAndDefinitionAndExercise(user.getId(), definition.getId(), null);
        assertThat(result).isPresent();
        assertThat(result.get().isUnlocked()).isTrue();
        assertThat(result.get().getUnlockedAt()).isEqualTo(firstUnlock);
    }

    @Test
    @DisplayName("Should correct the unlock source when an earlier event is evaluated later")
    void upsert_ShouldReplaceTheUnlockSourceWithAnEarlierEvent() {
        var user = testEntityFactory.createAndPersistUser();
        var definition = createDefinition("TEST_EARLIER_UNLOCK");
        Instant earlierUnlock = Instant.parse("2026-10-01T10:00:00Z");
        Instant laterUnlock = Instant.parse("2026-10-20T10:00:00Z");
        var exercise = testEntityFactory.createAndPersistExercise();
        var earlierSession = testEntityFactory.createAndPersistWorkoutSession(
                WorkoutSessionBuilder.aWorkoutSession(testEntityFactory.faker())
                        .forUser(user)
                        .withStatus(SessionStatus.IN_PROGRESS)
                        .withStartedAt(earlierUnlock));
        var laterSession = testEntityFactory.createAndPersistWorkoutSession(
                WorkoutSessionBuilder.aWorkoutSession(testEntityFactory.faker())
                        .forUser(user)
                        .withStatus(SessionStatus.IN_PROGRESS)
                        .withStartedAt(laterUnlock));
        var earlierSessionExercise = testEntityFactory.createAndPersistSessionExercise(earlierSession, exercise);
        var laterSessionExercise = testEntityFactory.createAndPersistSessionExercise(laterSession, exercise);
        var earlierSet =
                testEntityFactory.createAndPersistSessionSet(SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                        .forSessionExercise(earlierSessionExercise)
                        .withCompleted(true)
                        .withCompletedAt(earlierUnlock));
        var laterSet =
                testEntityFactory.createAndPersistSessionSet(SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                        .forSessionExercise(laterSessionExercise)
                        .withCompleted(true)
                        .withCompletedAt(laterUnlock));

        userAchievementRepository.upsert(
                UUID.randomUUID(),
                user.getId(),
                definition.getId(),
                null,
                null,
                true,
                laterUnlock,
                laterSession.getId(),
                laterSet.getId());

        userAchievementRepository.upsert(
                UUID.randomUUID(),
                user.getId(),
                definition.getId(),
                null,
                null,
                true,
                earlierUnlock,
                earlierSession.getId(),
                earlierSet.getId());
        entityManager.flush();
        entityManager.clear();

        var result =
                userAchievementRepository.findByUserIdAndDefinitionAndExercise(user.getId(), definition.getId(), null);
        assertThat(result).isPresent();
        assertThat(result.get().getUnlockedAt()).isEqualTo(earlierUnlock);
        assertThat(result.get().getSourceSessionId()).isEqualTo(earlierSession.getId());
        assertThat(result.get().getSourceSetId()).isEqualTo(earlierSet.getId());
    }

    @Test
    @DisplayName("Should keep one row per exercise for an achievement scoped to an exercise")
    void upsert_ShouldKeepOneRowPerExercise() {
        // Given
        var user = testEntityFactory.createAndPersistUser();
        var definition = createDefinition("TEST_SCOPED");
        var firstExercise = testEntityFactory.createAndPersistExercise();
        var secondExercise = testEntityFactory.createAndPersistExercise();

        // When
        userAchievementRepository.upsert(
                UUID.randomUUID(),
                user.getId(),
                definition.getId(),
                firstExercise.getId(),
                5.0,
                true,
                Instant.now(),
                null,
                null);
        userAchievementRepository.upsert(
                UUID.randomUUID(),
                user.getId(),
                definition.getId(),
                secondExercise.getId(),
                5.0,
                true,
                Instant.now(),
                null,
                null);
        entityManager.flush();
        entityManager.clear();

        // Then
        assertThat(userAchievementRepository.findByUserIdAndDefinitionIdIn(user.getId(), List.of(definition.getId())))
                .hasSize(2);
        assertThat(userAchievementRepository.findByUserIdAndDefinitionAndExercise(
                        user.getId(), definition.getId(), firstExercise.getId()))
                .isPresent();
        assertThat(userAchievementRepository.findByUserIdAndDefinitionAndExercise(
                        user.getId(), definition.getId(), secondExercise.getId()))
                .isPresent();
    }

    @Test
    @DisplayName("Should return the unlocked achievements of a user, most recent first")
    void findByUserIdAndUnlockedTrueOrderByUnlockedAtDesc_ShouldReturnTheFeed() {
        // Given
        var user = testEntityFactory.createAndPersistUser();
        var olderDefinition = createDefinition("TEST_FEED_OLDER");
        var newerDefinition = createDefinition("TEST_FEED_NEWER");
        var older = Instant.parse("2026-10-01T10:00:00Z");
        var newer = Instant.parse("2026-10-10T10:00:00Z");
        userAchievementRepository.upsert(
                UUID.randomUUID(), user.getId(), olderDefinition.getId(), null, 10.0, true, older, null, null);
        userAchievementRepository.upsert(
                UUID.randomUUID(), user.getId(), newerDefinition.getId(), null, 20.0, true, newer, null, null);
        entityManager.flush();
        entityManager.clear();

        // When
        var result = userAchievementRepository.findByUserIdAndUnlockedTrueOrderByUnlockedAtDesc(
                user.getId(), PageRequest.of(0, 10));

        // Then
        assertThat(result).hasSize(2);
        assertThat(result.get(0).getUnlockedAt()).isEqualTo(newer);
        assertThat(result.get(1).getUnlockedAt()).isEqualTo(older);
        assertThat(result.get(0).getDefinition().getCode()).isEqualTo("TEST_FEED_NEWER");
    }

    private AchievementDefinition createDefinition(String code) {
        return achievementDefinitionRepository.save(AchievementDefinition.builder()
                .code(code)
                .name("Test achievement")
                .description("Achievement used by the repository tests")
                .category(AchievementCategory.MILESTONE)
                .ruleType(RuleType.THRESHOLD)
                .metric(AchievementMetric.TOTAL_WORKOUTS)
                .operator(ComparisonOperator.GTE)
                .threshold(10.0)
                .scope(AchievementScope.GLOBAL)
                .sortOrder(99)
                .build());
    }
}
