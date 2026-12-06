package dev.genesshoan.fitnesstrackerapi.gamification.application.service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import dev.genesshoan.fitnesstrackerapi.gamification.application.port.in.result.UnlockedAchievementResult;
import dev.genesshoan.fitnesstrackerapi.gamification.domain.AchievementCategory;
import dev.genesshoan.fitnesstrackerapi.gamification.domain.AchievementDefinition;
import dev.genesshoan.fitnesstrackerapi.gamification.domain.AchievementMetric;
import dev.genesshoan.fitnesstrackerapi.gamification.domain.AchievementScope;
import dev.genesshoan.fitnesstrackerapi.gamification.domain.ComparisonOperator;
import dev.genesshoan.fitnesstrackerapi.gamification.domain.PersonalRecord;
import dev.genesshoan.fitnesstrackerapi.gamification.domain.PersonalRecordHistory;
import dev.genesshoan.fitnesstrackerapi.gamification.domain.PersonalRecordMetric;
import dev.genesshoan.fitnesstrackerapi.gamification.domain.RuleType;
import dev.genesshoan.fitnesstrackerapi.gamification.domain.UserAchievement;
import dev.genesshoan.fitnesstrackerapi.gamification.infrastructure.persistence.AchievementDefinitionRepository;
import dev.genesshoan.fitnesstrackerapi.gamification.infrastructure.persistence.PersonalRecordEvaluationLockRepository;
import dev.genesshoan.fitnesstrackerapi.gamification.infrastructure.persistence.PersonalRecordHistoryRepository;
import dev.genesshoan.fitnesstrackerapi.gamification.infrastructure.persistence.PersonalRecordRepository;
import dev.genesshoan.fitnesstrackerapi.gamification.infrastructure.persistence.TrainingSetRepository;
import dev.genesshoan.fitnesstrackerapi.gamification.infrastructure.persistence.UserAchievementRepository;
import dev.genesshoan.fitnesstrackerapi.gamification.infrastructure.persistence.projection.TrainingSetProjection;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PersonalRecordEvaluatorTest {

    private static final Instant PERFORMED_AT = Instant.parse("2026-10-01T10:00:00Z");

    @Mock
    private AchievementDefinitionRepository achievementDefinitionRepository;

    @Mock
    private UserAchievementRepository userAchievementRepository;

    @Mock
    private PersonalRecordEvaluationLockRepository recordEvaluationLockRepository;

    @Mock
    private PersonalRecordRepository personalRecordRepository;

    @Mock
    private PersonalRecordHistoryRepository personalRecordHistoryRepository;

    @Mock
    private TrainingSetRepository trainingSetRepository;

    @Mock
    private AchievementStateLoader achievementStateLoader;

    @InjectMocks
    private PersonalRecordEvaluator personalRecordEvaluator;

    @BeforeEach
    void setUp() {
        lenient()
                .when(personalRecordRepository.upsert(
                        any(UUID.class),
                        any(UUID.class),
                        any(UUID.class),
                        any(PersonalRecordMetric.class),
                        org.mockito.ArgumentMatchers.nullable(Double.class),
                        anyDouble(),
                        any(UUID.class),
                        any(UUID.class),
                        any(Instant.class)))
                .thenReturn(1);
    }

    @Test
    @DisplayName("Should unlock the record achievements and store the records when a set beats them")
    void evaluateSets_ShouldStoreTheRecordsAndUnlockTheAchievements() {
        // Given
        UUID userId = UUID.randomUUID();
        UUID exerciseId = UUID.randomUUID();
        UUID setId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();

        AchievementDefinition global = recordDefinition("PR_FIRST_MAX_WEIGHT", AchievementScope.GLOBAL);
        AchievementDefinition perExercise =
                recordDefinition("PR_MAX_WEIGHT_PER_EXERCISE", AchievementScope.PER_EXERCISE);

        when(achievementDefinitionRepository.findByRuleTypeAndActiveTrue(RuleType.PERSONAL_RECORD))
                .thenReturn(List.of(global, perExercise));
        when(achievementStateLoader.load(eq(userId), any())).thenReturn(Map.of());
        when(personalRecordRepository.findByUserIdAndExerciseIdIn(eq(userId), any()))
                .thenReturn(List.of());

        // When
        List<UnlockedAchievementResult> unlocked = personalRecordEvaluator.evaluateSets(
                userId, List.of(weightSet(setId, exerciseId, sessionId, 100.0, 10)));

        // Then
        verify(personalRecordRepository)
                .upsert(
                        any(UUID.class),
                        eq(userId),
                        eq(exerciseId),
                        eq(PersonalRecordMetric.MAX_WEIGHT),
                        isNull(),
                        eq(100.0),
                        eq(setId),
                        eq(sessionId),
                        eq(PERFORMED_AT));
        verify(recordEvaluationLockRepository).lockUserForRecordEvaluation(userId);

        assertThat(unlocked)
                .extracting(UnlockedAchievementResult::code)
                .containsExactlyInAnyOrder("PR_FIRST_MAX_WEIGHT", "PR_MAX_WEIGHT_PER_EXERCISE");
        assertThat(unlocked)
                .extracting(UnlockedAchievementResult::exerciseId)
                .containsExactlyInAnyOrder(null, exerciseId);
    }

    @Test
    @DisplayName("Should save the set completion time in personal record history")
    void evaluateSets_ShouldUseSetCompletionTimeForHistory() {
        UUID userId = UUID.randomUUID();
        UUID exerciseId = UUID.randomUUID();
        UUID setId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        Instant completedAt = PERFORMED_AT.plusSeconds(1200);
        TrainingSetProjection set = new TrainingSetProjection(
                setId, exerciseId, sessionId, 10, 100.0, null, null, completedAt, PERFORMED_AT);

        when(achievementDefinitionRepository.findByRuleTypeAndActiveTrue(RuleType.PERSONAL_RECORD))
                .thenReturn(List.of());
        when(achievementStateLoader.load(eq(userId), any())).thenReturn(Map.of());
        when(personalRecordRepository.findByUserIdAndExerciseIdIn(eq(userId), any()))
                .thenReturn(List.of());

        personalRecordEvaluator.evaluateSets(userId, List.of(set));

        ArgumentCaptor<PersonalRecordHistory> historyCaptor = ArgumentCaptor.forClass(PersonalRecordHistory.class);
        verify(personalRecordHistoryRepository, org.mockito.Mockito.atLeastOnce())
                .save(historyCaptor.capture());
        assertThat(historyCaptor.getAllValues())
                .extracting(PersonalRecordHistory::getAchievedAt)
                .containsOnly(completedAt);
        verify(personalRecordRepository)
                .upsert(
                        any(UUID.class),
                        eq(userId),
                        eq(exerciseId),
                        eq(PersonalRecordMetric.MAX_WEIGHT),
                        isNull(),
                        eq(100.0),
                        eq(setId),
                        eq(sessionId),
                        eq(completedAt));
    }

    @Test
    @DisplayName("Should fall back to the session time for legacy sets without a completion time")
    void evaluateSets_ShouldUsePerformedTimeWhenCompletionTimeIsMissing() {
        UUID userId = UUID.randomUUID();
        UUID exerciseId = UUID.randomUUID();
        TrainingSetProjection set = new TrainingSetProjection(
                UUID.randomUUID(), exerciseId, UUID.randomUUID(), 10, 100.0, null, null, null, PERFORMED_AT);

        when(achievementDefinitionRepository.findByRuleTypeAndActiveTrue(RuleType.PERSONAL_RECORD))
                .thenReturn(List.of());
        when(achievementStateLoader.load(eq(userId), any())).thenReturn(Map.of());
        when(personalRecordRepository.findByUserIdAndExerciseIdIn(eq(userId), any()))
                .thenReturn(List.of());

        personalRecordEvaluator.evaluateSets(userId, List.of(set));

        ArgumentCaptor<PersonalRecordHistory> historyCaptor = ArgumentCaptor.forClass(PersonalRecordHistory.class);
        verify(personalRecordHistoryRepository, org.mockito.Mockito.atLeastOnce())
                .save(historyCaptor.capture());
        assertThat(historyCaptor.getAllValues())
                .extracting(PersonalRecordHistory::getAchievedAt)
                .containsOnly(PERFORMED_AT);
        verify(personalRecordRepository)
                .upsert(
                        any(UUID.class),
                        eq(userId),
                        eq(exerciseId),
                        eq(PersonalRecordMetric.MAX_WEIGHT),
                        isNull(),
                        eq(100.0),
                        eq(set.setId()),
                        eq(set.sessionId()),
                        eq(PERFORMED_AT));
    }

    @Test
    @DisplayName("Should rebuild history when a set is evaluated after a later completion")
    void evaluateSets_ShouldRebuildHistoryForOutOfOrderCompletion() {
        UUID userId = UUID.randomUUID();
        UUID exerciseId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID earlierSetId = UUID.randomUUID();
        UUID alreadyEvaluatedSetId = UUID.randomUUID();
        UUID laterSetId = UUID.randomUUID();
        Instant earlierCompletion = PERFORMED_AT.plusSeconds(600);
        Instant alreadyEvaluatedCompletion = PERFORMED_AT.plusSeconds(1200);
        Instant laterCompletion = PERFORMED_AT.plusSeconds(1800);
        TrainingSetProjection earlierSet = new TrainingSetProjection(
                earlierSetId, exerciseId, sessionId, 10, 100.0, null, null, earlierCompletion, PERFORMED_AT);
        TrainingSetProjection alreadyEvaluatedSet = new TrainingSetProjection(
                alreadyEvaluatedSetId,
                exerciseId,
                sessionId,
                10,
                105.0,
                null,
                null,
                alreadyEvaluatedCompletion,
                PERFORMED_AT);
        TrainingSetProjection laterSet = new TrainingSetProjection(
                laterSetId, exerciseId, sessionId, 10, 110.0, null, null, laterCompletion, PERFORMED_AT);
        AchievementDefinition definition =
                recordDefinition("PR_MAX_WEIGHT_PER_EXERCISE", AchievementScope.PER_EXERCISE);

        when(trainingSetRepository.hasCompletedSetsAfter(
                        userId, exerciseId, earlierCompletion, 0, List.of(earlierSetId, laterSetId)))
                .thenReturn(true);
        when(trainingSetRepository.findCompletedSetsOfExercise(userId, exerciseId))
                .thenReturn(List.of(earlierSet, alreadyEvaluatedSet, laterSet));
        when(achievementDefinitionRepository.findByRuleTypeAndActiveTrue(RuleType.PERSONAL_RECORD))
                .thenReturn(List.of(definition));
        when(achievementStateLoader.load(eq(userId), any())).thenReturn(Map.of());
        when(personalRecordRepository.findByUserIdAndExerciseIdIn(eq(userId), any()))
                .thenReturn(List.of());

        List<UnlockedAchievementResult> unlocked =
                personalRecordEvaluator.evaluateSets(userId, List.of(earlierSet, laterSet));

        verify(personalRecordRepository).deleteByUserIdAndExerciseId(userId, exerciseId);
        verify(personalRecordHistoryRepository).deleteByUserIdAndExerciseId(userId, exerciseId);
        ArgumentCaptor<PersonalRecordHistory> historyCaptor = ArgumentCaptor.forClass(PersonalRecordHistory.class);
        verify(personalRecordHistoryRepository, org.mockito.Mockito.atLeastOnce())
                .save(historyCaptor.capture());
        assertThat(historyCaptor.getAllValues())
                .filteredOn(history -> history.getMetric() == PersonalRecordMetric.MAX_WEIGHT)
                .extracting(PersonalRecordHistory::getSetId)
                .containsExactly(earlierSetId, alreadyEvaluatedSetId, laterSetId);
        assertThat(historyCaptor.getAllValues())
                .filteredOn(history -> history.getMetric() == PersonalRecordMetric.MAX_WEIGHT)
                .extracting(PersonalRecordHistory::getAchievedAt)
                .containsExactly(earlierCompletion, alreadyEvaluatedCompletion, laterCompletion);
        assertThat(unlocked).extracting(UnlockedAchievementResult::code).containsExactly("PR_MAX_WEIGHT_PER_EXERCISE");
        assertThat(unlocked).extracting(UnlockedAchievementResult::sourceSetId).containsExactly(earlierSetId);
        verify(userAchievementRepository)
                .upsert(
                        any(UUID.class),
                        eq(userId),
                        eq(definition.getId()),
                        eq(exerciseId),
                        isNull(),
                        eq(true),
                        eq(earlierCompletion),
                        eq(sessionId),
                        eq(earlierSetId));
    }

    @Test
    @DisplayName("Should evaluate tied completions in acceptance order even when the input is reversed")
    void evaluateSets_ShouldOrderTiedCompletionsByAcceptance() {
        UUID userId = UUID.randomUUID();
        UUID exerciseId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();
        var first = new TrainingSetProjection(
                firstId, exerciseId, sessionId, 10, 100.0, null, null, PERFORMED_AT, PERFORMED_AT, 10);
        var second = new TrainingSetProjection(
                secondId, exerciseId, sessionId, 10, 110.0, null, null, PERFORMED_AT, PERFORMED_AT, 11);

        personalRecordEvaluator.evaluateSets(userId, List.of(second, first));

        verify(trainingSetRepository)
                .hasCompletedSetsAfter(userId, exerciseId, PERFORMED_AT, 10, List.of(secondId, firstId));
        ArgumentCaptor<PersonalRecordHistory> history = ArgumentCaptor.forClass(PersonalRecordHistory.class);
        verify(personalRecordHistoryRepository, org.mockito.Mockito.atLeastOnce())
                .save(history.capture());
        assertThat(history.getAllValues())
                .filteredOn(row -> row.getMetric() == PersonalRecordMetric.MAX_WEIGHT)
                .extracting(PersonalRecordHistory::getSetId)
                .containsExactly(firstId, secondId);
    }

    @Test
    @DisplayName("Should move an existing achievement to the earlier chronological record")
    void evaluateSets_ShouldCorrectExistingAchievementAfterOutOfOrderCompletion() {
        UUID userId = UUID.randomUUID();
        UUID exerciseId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID earlierSetId = UUID.randomUUID();
        UUID laterSetId = UUID.randomUUID();
        Instant earlierCompletion = PERFORMED_AT.plusSeconds(600);
        Instant laterCompletion = PERFORMED_AT.plusSeconds(1200);
        TrainingSetProjection earlierSet = new TrainingSetProjection(
                earlierSetId, exerciseId, sessionId, 10, 100.0, null, null, earlierCompletion, PERFORMED_AT);
        TrainingSetProjection laterSet = new TrainingSetProjection(
                laterSetId, exerciseId, sessionId, 10, 110.0, null, null, laterCompletion, PERFORMED_AT);
        AchievementDefinition definition =
                recordDefinition("PR_MAX_WEIGHT_PER_EXERCISE", AchievementScope.PER_EXERCISE);
        UserAchievement alreadyUnlocked = UserAchievement.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .definition(definition)
                .exerciseId(exerciseId)
                .unlocked(true)
                .unlockedAt(laterCompletion)
                .build();

        when(trainingSetRepository.hasCompletedSetsAfter(
                        userId, exerciseId, earlierCompletion, 0, List.of(earlierSetId)))
                .thenReturn(true);
        when(trainingSetRepository.findCompletedSetsOfExercise(userId, exerciseId))
                .thenReturn(List.of(earlierSet, laterSet));
        when(achievementDefinitionRepository.findByRuleTypeAndActiveTrue(RuleType.PERSONAL_RECORD))
                .thenReturn(List.of(definition));
        when(achievementStateLoader.load(eq(userId), any()))
                .thenReturn(Map.of(new AchievementKey(definition.getId(), exerciseId), alreadyUnlocked));
        when(personalRecordRepository.findByUserIdAndExerciseIdIn(eq(userId), any()))
                .thenReturn(List.of());

        List<UnlockedAchievementResult> unlocked = personalRecordEvaluator.evaluateSets(userId, List.of(earlierSet));

        assertThat(unlocked).isEmpty();
        verify(userAchievementRepository)
                .upsert(
                        eq(alreadyUnlocked.getId()),
                        eq(userId),
                        eq(definition.getId()),
                        eq(exerciseId),
                        isNull(),
                        eq(true),
                        eq(earlierCompletion),
                        eq(sessionId),
                        eq(earlierSetId));
    }

    @Test
    @DisplayName("Should lock the user before loading or deleting records during a refresh")
    void refreshExerciseRecords_ShouldLockBeforeLoadingSetsAndDeletingRecords() {
        UUID userId = UUID.randomUUID();
        UUID exerciseId = UUID.randomUUID();
        when(trainingSetRepository.findCompletedSetsOfExercise(userId, exerciseId))
                .thenReturn(List.of());

        personalRecordEvaluator.refreshExerciseRecords(userId, exerciseId);

        InOrder calls = inOrder(
                recordEvaluationLockRepository,
                trainingSetRepository,
                personalRecordRepository,
                personalRecordHistoryRepository);
        calls.verify(recordEvaluationLockRepository).lockUserForRecordEvaluation(userId);
        calls.verify(trainingSetRepository).findCompletedSetsOfExercise(userId, exerciseId);
        calls.verify(personalRecordRepository).deleteByUserIdAndExerciseId(userId, exerciseId);
        calls.verify(personalRecordHistoryRepository).deleteByUserIdAndExerciseId(userId, exerciseId);
    }

    @Test
    @DisplayName("Should not unlock anything when the set only ties the record")
    void evaluateSets_ShouldNotUnlockOnATie() {
        // Given
        UUID userId = UUID.randomUUID();
        UUID exerciseId = UUID.randomUUID();
        UUID setId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();

        AchievementDefinition perExercise =
                recordDefinition("PR_MAX_WEIGHT_PER_EXERCISE", AchievementScope.PER_EXERCISE);

        when(achievementDefinitionRepository.findByRuleTypeAndActiveTrue(RuleType.PERSONAL_RECORD))
                .thenReturn(List.of(perExercise));
        when(achievementStateLoader.load(eq(userId), any())).thenReturn(Map.of());

        var existing = PersonalRecord.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .exerciseId(exerciseId)
                .metric(PersonalRecordMetric.MAX_WEIGHT)
                .value(100.0)
                .build();
        when(personalRecordRepository.findByUserIdAndExerciseIdIn(eq(userId), any()))
                .thenReturn(List.of(existing));

        // When
        List<UnlockedAchievementResult> unlocked = personalRecordEvaluator.evaluateSets(
                userId, List.of(weightSet(setId, exerciseId, sessionId, 100.0, 10)));

        // Then
        assertThat(unlocked).isEmpty();
        verify(personalRecordRepository, never())
                .upsert(
                        any(UUID.class),
                        eq(userId),
                        eq(exerciseId),
                        eq(PersonalRecordMetric.MAX_WEIGHT),
                        isNull(),
                        anyDouble(),
                        any(UUID.class),
                        any(UUID.class),
                        any());
        verify(userAchievementRepository, never())
                .upsert(
                        any(UUID.class),
                        any(UUID.class),
                        any(UUID.class),
                        any(UUID.class),
                        any(),
                        anyBoolean(),
                        any(),
                        any(UUID.class),
                        any(UUID.class));
    }

    @Test
    @DisplayName("Should compare a later set of the session against the record an earlier one set")
    void evaluateSets_ShouldCompareTheSetsOfTheSessionInOrder() {
        // Given
        UUID userId = UUID.randomUUID();
        UUID exerciseId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();

        when(achievementDefinitionRepository.findByRuleTypeAndActiveTrue(RuleType.PERSONAL_RECORD))
                .thenReturn(List.of());
        when(achievementStateLoader.load(eq(userId), any())).thenReturn(Map.of());
        when(personalRecordRepository.findByUserIdAndExerciseIdIn(eq(userId), any()))
                .thenReturn(List.of());

        // When
        personalRecordEvaluator.evaluateSets(
                userId,
                List.of(
                        weightSet(UUID.randomUUID(), exerciseId, sessionId, 100.0, 10),
                        weightSet(UUID.randomUUID(), exerciseId, sessionId, 110.0, 10)));

        // Then
        ArgumentCaptor<Double> values = ArgumentCaptor.forClass(Double.class);
        verify(personalRecordRepository, org.mockito.Mockito.times(2))
                .upsert(
                        any(UUID.class),
                        eq(userId),
                        eq(exerciseId),
                        eq(PersonalRecordMetric.MAX_WEIGHT),
                        isNull(),
                        values.capture(),
                        any(),
                        eq(sessionId),
                        eq(PERFORMED_AT));
        assertThat(values.getAllValues()).containsExactly(100.0, 110.0);
        verify(personalRecordHistoryRepository, org.mockito.Mockito.atLeast(2)).save(any(PersonalRecordHistory.class));
    }

    @Test
    @DisplayName("Should not record a PR event when the database rejects a stale candidate")
    void evaluateSets_ShouldIgnoreARecordNotAcceptedByTheDatabase() {
        // Given
        UUID userId = UUID.randomUUID();
        UUID exerciseId = UUID.randomUUID();
        UUID setId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        AchievementDefinition definition =
                recordDefinition("PR_MAX_DISTANCE_PER_EXERCISE", AchievementScope.PER_EXERCISE);
        definition.setMetric(AchievementMetric.MAX_DISTANCE);

        when(achievementDefinitionRepository.findByRuleTypeAndActiveTrue(RuleType.PERSONAL_RECORD))
                .thenReturn(List.of(definition));
        when(achievementStateLoader.load(eq(userId), any())).thenReturn(Map.of());
        when(personalRecordRepository.findByUserIdAndExerciseIdIn(eq(userId), any()))
                .thenReturn(List.of());
        when(personalRecordRepository.upsert(
                        any(UUID.class),
                        eq(userId),
                        eq(exerciseId),
                        eq(PersonalRecordMetric.MAX_DISTANCE),
                        isNull(),
                        eq(120.0),
                        eq(setId),
                        eq(sessionId),
                        eq(PERFORMED_AT)))
                .thenReturn(0);

        // When
        List<UnlockedAchievementResult> unlocked =
                personalRecordEvaluator.evaluateSets(userId, List.of(distanceSet(setId, exerciseId, sessionId, 120.0)));

        // Then
        assertThat(unlocked).isEmpty();
        verify(personalRecordHistoryRepository, never()).save(any(PersonalRecordHistory.class));
        verify(userAchievementRepository, never())
                .upsert(any(), any(), any(), any(), any(), anyBoolean(), any(), any(), any());
    }

    @Test
    @DisplayName("Should keep a record per weight for the repetitions metric")
    void evaluateSets_ShouldStoreTheRepetitionsRecordPerWeight() {
        // Given
        UUID userId = UUID.randomUUID();
        UUID exerciseId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();

        when(achievementDefinitionRepository.findByRuleTypeAndActiveTrue(RuleType.PERSONAL_RECORD))
                .thenReturn(List.of());
        when(achievementStateLoader.load(eq(userId), any())).thenReturn(Map.of());
        when(personalRecordRepository.findByUserIdAndExerciseIdIn(eq(userId), any()))
                .thenReturn(List.of());

        // When
        personalRecordEvaluator.evaluateSets(
                userId, List.of(weightSet(UUID.randomUUID(), exerciseId, sessionId, 100.0, 10)));

        // Then
        verify(personalRecordRepository)
                .upsert(
                        any(UUID.class),
                        eq(userId),
                        eq(exerciseId),
                        eq(PersonalRecordMetric.MAX_REPS_AT_WEIGHT),
                        eq(100.0),
                        eq(10.0),
                        any(),
                        eq(sessionId),
                        eq(PERFORMED_AT));
    }

    @Test
    @DisplayName("Should rebuild the records of an exercise from the training history")
    void refreshExerciseRecords_ShouldRebuildTheRecordsOfTheExercise() {
        // Given
        UUID userId = UUID.randomUUID();
        UUID exerciseId = UUID.randomUUID();

        when(trainingSetRepository.findCompletedSetsOfExercise(userId, exerciseId))
                .thenReturn(List.of(weightSet(UUID.randomUUID(), exerciseId, UUID.randomUUID(), 120.0, 8)));
        when(achievementDefinitionRepository.findByRuleTypeAndActiveTrue(RuleType.PERSONAL_RECORD))
                .thenReturn(List.of());
        when(achievementStateLoader.load(eq(userId), any())).thenReturn(Map.of());
        when(personalRecordRepository.findByUserIdAndExerciseIdIn(eq(userId), any()))
                .thenReturn(List.of());

        // When
        personalRecordEvaluator.refreshExerciseRecords(userId, exerciseId);

        // Then
        verify(personalRecordRepository).deleteByUserIdAndExerciseId(userId, exerciseId);
        verify(personalRecordRepository)
                .upsert(
                        any(UUID.class),
                        eq(userId),
                        eq(exerciseId),
                        eq(PersonalRecordMetric.MAX_WEIGHT),
                        isNull(),
                        eq(120.0),
                        any(),
                        any(),
                        eq(PERFORMED_AT));
    }

    @Test
    @DisplayName("Should not unlock an achievement that is already unlocked")
    void evaluateSets_ShouldNotUnlockAnAchievementTwice() {
        // Given
        UUID userId = UUID.randomUUID();
        UUID exerciseId = UUID.randomUUID();
        UUID definitionId = UUID.randomUUID();

        AchievementDefinition perExercise =
                recordDefinition("PR_MAX_WEIGHT_PER_EXERCISE", AchievementScope.PER_EXERCISE);
        perExercise.setId(definitionId);

        UserAchievement alreadyUnlocked = UserAchievement.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .definition(perExercise)
                .exerciseId(exerciseId)
                .unlocked(true)
                .unlockedAt(PERFORMED_AT.minusSeconds(3600))
                .build();

        when(achievementDefinitionRepository.findByRuleTypeAndActiveTrue(RuleType.PERSONAL_RECORD))
                .thenReturn(List.of(perExercise));
        when(achievementStateLoader.load(eq(userId), any()))
                .thenReturn(Map.of(new AchievementKey(definitionId, exerciseId), alreadyUnlocked));
        when(personalRecordRepository.findByUserIdAndExerciseIdIn(eq(userId), any()))
                .thenReturn(List.of());

        // When
        List<UnlockedAchievementResult> unlocked = personalRecordEvaluator.evaluateSets(
                userId, List.of(weightSet(UUID.randomUUID(), exerciseId, UUID.randomUUID(), 100.0, 10)));

        // Then
        assertThat(unlocked).isEmpty();
        verify(userAchievementRepository, never())
                .upsert(any(), any(), any(), any(), any(), anyBoolean(), any(), any(), any());
    }

    private AchievementDefinition recordDefinition(String code, AchievementScope scope) {
        AchievementDefinition definition = AchievementDefinition.builder()
                .code(code)
                .name(code)
                .category(AchievementCategory.PERSONAL_RECORD)
                .ruleType(RuleType.PERSONAL_RECORD)
                .metric(AchievementMetric.MAX_WEIGHT)
                .operator(ComparisonOperator.GTE)
                .scope(scope)
                .build();
        definition.setId(UUID.randomUUID());
        return definition;
    }

    private TrainingSetProjection weightSet(UUID setId, UUID exerciseId, UUID sessionId, double weightKg, int reps) {
        return new TrainingSetProjection(setId, exerciseId, sessionId, reps, weightKg, null, null, PERFORMED_AT);
    }

    private TrainingSetProjection distanceSet(UUID setId, UUID exerciseId, UUID sessionId, double distanceKm) {
        return new TrainingSetProjection(setId, exerciseId, sessionId, null, null, null, distanceKm, PERFORMED_AT);
    }
}
