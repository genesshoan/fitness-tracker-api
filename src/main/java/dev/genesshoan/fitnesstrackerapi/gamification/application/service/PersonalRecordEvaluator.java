package dev.genesshoan.fitnesstrackerapi.gamification.application.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.genesshoan.fitnesstrackerapi.common.calculator.OneRepMaxCalculator;
import dev.genesshoan.fitnesstrackerapi.gamification.application.port.in.result.UnlockedAchievementResult;
import dev.genesshoan.fitnesstrackerapi.gamification.domain.AchievementDefinition;
import dev.genesshoan.fitnesstrackerapi.gamification.domain.AchievementScope;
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
import lombok.RequiredArgsConstructor;

/**
 * Evaluates the personal records of a user and the achievements that depend on
 * them.
 *
 * <p>This is the part of the rules that cannot be expressed as data. Comparing
 * against the previous best needs the value of the record, the granularity it
 * is kept at, and the training that set it.</p>
 *
 * <p>The sets are evaluated in completion-time order, so a later set of
 * the same session is compared against the record an earlier one just set. A tie
 * does not improve a record, because a record has to be beaten to count.</p>
 */
@Component
@RequiredArgsConstructor
public class PersonalRecordEvaluator {

    private final AchievementDefinitionRepository achievementDefinitionRepository;
    private final UserAchievementRepository userAchievementRepository;
    private final PersonalRecordEvaluationLockRepository recordEvaluationLockRepository;
    private final PersonalRecordRepository personalRecordRepository;
    private final PersonalRecordHistoryRepository personalRecordHistoryRepository;
    private final TrainingSetRepository trainingSetRepository;
    private final AchievementStateLoader achievementStateLoader;

    /**
     * Evaluates the personal records of the given sets, in the order they were
     * completed.
     *
     * @param userId the user the records belong to
     * @param sets the sets to evaluate, in completion-time order
     * @return the achievements unlocked by the sets
     */
    @Transactional
    public List<UnlockedAchievementResult> evaluateSets(UUID userId, List<TrainingSetProjection> sets) {

        if (sets.isEmpty()) {
            return List.of();
        }

        recordEvaluationLockRepository.lockUserForRecordEvaluation(userId);
        return evaluateSetsAfterLock(userId, sets);
    }

    private List<UnlockedAchievementResult> evaluateSetsAfterLock(UUID userId, List<TrainingSetProjection> sets) {

        Set<UUID> exerciseIds =
                sets.stream().map(TrainingSetProjection::exerciseId).collect(Collectors.toSet());
        Map<UUID, List<TrainingSetProjection>> setsToRebuild = new HashMap<>();
        for (UUID exerciseId : exerciseIds) {
            List<TrainingSetProjection> incomingSets = sets.stream()
                    .filter(set -> set.exerciseId().equals(exerciseId))
                    .toList();
            TrainingSetProjection earliestIncomingSet =
                    incomingSets.stream().min(COMPLETION_ORDER).orElseThrow();

            if (trainingSetRepository.hasCompletedSetsAfter(
                    userId,
                    exerciseId,
                    completionTime(earliestIncomingSet),
                    earliestIncomingSet.completionOrder(),
                    incomingSets.stream().map(TrainingSetProjection::setId).toList())) {
                List<TrainingSetProjection> exerciseSets =
                        trainingSetRepository.findCompletedSetsOfExercise(userId, exerciseId);
                personalRecordRepository.deleteByUserIdAndExerciseId(userId, exerciseId);
                personalRecordHistoryRepository.deleteByUserIdAndExerciseId(userId, exerciseId);
                setsToRebuild.put(exerciseId, exerciseSets);
            }
        }

        Map<RecordKey, Double> records = loadRecordValues(userId, exerciseIds);

        List<AchievementDefinition> definitions =
                achievementDefinitionRepository.findByRuleTypeAndActiveTrue(RuleType.PERSONAL_RECORD);

        Map<PersonalRecordMetric, List<AchievementDefinition>> definitionsByMetric = definitions.stream()
                .filter(definition ->
                        definition.getMetric().personalRecordMetric().isPresent())
                .collect(Collectors.groupingBy(
                        definition ->
                                definition.getMetric().personalRecordMetric().orElseThrow(),
                        Collectors.toList()));

        Map<AchievementKey, UserAchievement> states = new HashMap<>(achievementStateLoader.load(userId, definitions));

        List<UnlockedAchievementResult> unlocked = new ArrayList<>();

        List<TrainingSetProjection> setsToEvaluate = new ArrayList<>();
        sets.stream()
                .filter(set -> !setsToRebuild.containsKey(set.exerciseId()))
                .forEach(setsToEvaluate::add);
        setsToRebuild.values().forEach(setsToEvaluate::addAll);
        setsToEvaluate.sort(COMPLETION_ORDER);

        for (TrainingSetProjection set : setsToEvaluate) {
            for (RecordCandidate candidate : candidatesOf(set)) {
                RecordKey key = new RecordKey(set.exerciseId(), candidate.metric(), candidate.weightKg());
                Double current = records.get(key);

                if (current != null && candidate.value() <= current) {
                    continue;
                }

                int updated = personalRecordRepository.upsert(
                        UUID.randomUUID(),
                        userId,
                        set.exerciseId(),
                        candidate.metric(),
                        candidate.weightKg(),
                        candidate.value(),
                        set.setId(),
                        set.sessionId(),
                        completionTime(set));
                if (updated == 0) {
                    continue;
                }

                personalRecordHistoryRepository.save(PersonalRecordHistory.builder()
                        .userId(userId)
                        .exerciseId(set.exerciseId())
                        .metric(candidate.metric())
                        .weightKg(candidate.weightKg())
                        .value(candidate.value())
                        .setId(set.setId())
                        .sessionId(set.sessionId())
                        .achievedAt(completionTime(set))
                        .build());
                records.put(key, candidate.value());

                unlocked.addAll(unlockAchievements(userId, set, candidate, definitionsByMetric, states));
            }
        }

        return unlocked;
    }

    private static final Comparator<TrainingSetProjection> COMPLETION_ORDER = Comparator.comparing(
                    PersonalRecordEvaluator::completionTime)
            .thenComparingLong(TrainingSetProjection::completionOrder);

    private static Instant completionTime(TrainingSetProjection set) {
        return set.completedAt() != null ? set.completedAt() : set.performedAt();
    }

    /**
     * Recalculates the records of an exercise from the training history.
     *
     * <p>The records are rebuilt from scratch, so a record that came from a set
     * that no longer exists disappears. The achievements that were unlocked
     * stay unlocked, because the achievement already happened.</p>
     *
     * @param userId the user the records belong to
     * @param exerciseId the exercise whose records are recalculated
     */
    @Transactional
    public void refreshExerciseRecords(UUID userId, UUID exerciseId) {

        recordEvaluationLockRepository.lockUserForRecordEvaluation(userId);
        List<TrainingSetProjection> sets = trainingSetRepository.findCompletedSetsOfExercise(userId, exerciseId);

        personalRecordRepository.deleteByUserIdAndExerciseId(userId, exerciseId);
        personalRecordHistoryRepository.deleteByUserIdAndExerciseId(userId, exerciseId);

        evaluateSetsAfterLock(userId, sets);
    }

    private List<UnlockedAchievementResult> unlockAchievements(
            UUID userId,
            TrainingSetProjection set,
            RecordCandidate candidate,
            Map<PersonalRecordMetric, List<AchievementDefinition>> definitionsByMetric,
            Map<AchievementKey, UserAchievement> states) {

        List<UnlockedAchievementResult> unlocked = new ArrayList<>();

        for (AchievementDefinition definition : definitionsByMetric.getOrDefault(candidate.metric(), List.of())) {

            UUID scopeExerciseId = definition.getScope() == AchievementScope.PER_EXERCISE ? set.exerciseId() : null;
            AchievementKey key = new AchievementKey(definition.getId(), scopeExerciseId);
            UserAchievement existing = states.get(key);
            Instant unlockedAt = completionTime(set);

            if (existing != null && existing.isUnlocked()) {
                if (existing.getUnlockedAt() != null && !unlockedAt.isBefore(existing.getUnlockedAt())) {
                    continue;
                }

                userAchievementRepository.upsert(
                        existing.getId(),
                        userId,
                        definition.getId(),
                        scopeExerciseId,
                        null,
                        true,
                        unlockedAt,
                        set.sessionId(),
                        set.setId());

                states.put(
                        key,
                        UserAchievement.builder()
                                .id(existing.getId())
                                .userId(userId)
                                .definition(definition)
                                .exerciseId(scopeExerciseId)
                                .unlocked(true)
                                .unlockedAt(unlockedAt)
                                .build());
                continue;
            }

            UUID id = existing != null ? existing.getId() : UUID.randomUUID();

            userAchievementRepository.upsert(
                    id,
                    userId,
                    definition.getId(),
                    scopeExerciseId,
                    null,
                    true,
                    unlockedAt,
                    set.sessionId(),
                    set.setId());

            states.put(
                    key,
                    UserAchievement.builder()
                            .id(id)
                            .userId(userId)
                            .definition(definition)
                            .exerciseId(scopeExerciseId)
                            .unlocked(true)
                            .unlockedAt(unlockedAt)
                            .build());

            unlocked.add(new UnlockedAchievementResult(
                    id, definition.getCode(), definition.getName(), scopeExerciseId, unlockedAt, set.setId()));
        }

        return unlocked;
    }

    private Map<RecordKey, Double> loadRecordValues(UUID userId, Set<UUID> exerciseIds) {

        Map<RecordKey, Double> records = new HashMap<>();
        for (var record : personalRecordRepository.findByUserIdAndExerciseIdIn(userId, exerciseIds)) {
            records.put(
                    new RecordKey(record.getExerciseId(), record.getMetric(), record.getWeightKg()), record.getValue());
        }
        return records;
    }

    /**
     * Returns the records the set can beat.
     *
     * <p>The weight records need both the weight and the repetitions, because
     * the estimated one repetition maximum is derived from them. The distance
     * and the duration stand on their own.</p>
     */
    private List<RecordCandidate> candidatesOf(TrainingSetProjection set) {

        List<RecordCandidate> candidates = new ArrayList<>();

        if (set.weightKg() != null && set.reps() != null) {
            candidates.add(new RecordCandidate(PersonalRecordMetric.MAX_WEIGHT, null, set.weightKg()));
            candidates.add(new RecordCandidate(
                    PersonalRecordMetric.MAX_ESTIMATED_1RM,
                    null,
                    OneRepMaxCalculator.calculate(set.reps(), set.weightKg())));
            candidates.add(new RecordCandidate(
                    PersonalRecordMetric.MAX_REPS_AT_WEIGHT,
                    set.weightKg(),
                    set.reps().doubleValue()));
        }

        if (set.distanceKm() != null) {
            candidates.add(new RecordCandidate(PersonalRecordMetric.MAX_DISTANCE, null, set.distanceKm()));
        }

        if (set.durationSeconds() != null) {
            candidates.add(new RecordCandidate(
                    PersonalRecordMetric.MAX_DURATION,
                    null,
                    set.durationSeconds().doubleValue()));
        }

        return candidates;
    }

    /**
     * Identifies a record of a user.
     *
     * @param exerciseId the exercise the record was set on
     * @param metric the metric the record was set for
     * @param weightKg the weight the record belongs to, or {@code null} for the
     *        metrics that are not compared per weight
     */
    private record RecordKey(UUID exerciseId, PersonalRecordMetric metric, Double weightKg) {}

    /**
     * A value reached by a set that can beat a record.
     *
     * @param metric the metric the value belongs to
     * @param weightKg the weight the value belongs to, or {@code null} for the
     *        metrics that are not compared per weight
     * @param value the value that was reached
     */
    private record RecordCandidate(PersonalRecordMetric metric, Double weightKg, double value) {}
}
