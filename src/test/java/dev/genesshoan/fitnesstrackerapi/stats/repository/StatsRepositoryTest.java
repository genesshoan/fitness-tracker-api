package dev.genesshoan.fitnesstrackerapi.stats.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import dev.genesshoan.fitnesstrackerapi.base.AbstractIntegrationTest;
import dev.genesshoan.fitnesstrackerapi.common.domain.SessionStatus;
import dev.genesshoan.fitnesstrackerapi.exercise.domain.BodyRegion;
import dev.genesshoan.fitnesstrackerapi.exercise.domain.Category;
import dev.genesshoan.fitnesstrackerapi.exercise.domain.Exercise;
import dev.genesshoan.fitnesstrackerapi.exercise.domain.ImpactLevel;
import dev.genesshoan.fitnesstrackerapi.exercise.domain.Muscle;
import dev.genesshoan.fitnesstrackerapi.stats.repository.projection.MonthlyVolumeProjection;
import dev.genesshoan.fitnesstrackerapi.stats.repository.projection.MuscleIntensityProjection;
import dev.genesshoan.fitnesstrackerapi.stats.repository.projection.TrainingMetricsProjection;
import dev.genesshoan.fitnesstrackerapi.stats.repository.projection.VolumeSetProjection;
import dev.genesshoan.fitnesstrackerapi.testdata.TestEntityFactory;
import dev.genesshoan.fitnesstrackerapi.testdata.builder.ExerciseBuilder;
import dev.genesshoan.fitnesstrackerapi.testdata.builder.MuscleBuilder;
import dev.genesshoan.fitnesstrackerapi.testdata.builder.SessionExerciseBuilder;
import dev.genesshoan.fitnesstrackerapi.testdata.builder.SessionSetBuilder;
import dev.genesshoan.fitnesstrackerapi.testdata.builder.WorkoutSessionBuilder;
import dev.genesshoan.fitnesstrackerapi.user.domain.User;
import dev.genesshoan.fitnesstrackerapi.workout.domain.SessionExercise;
import dev.genesshoan.fitnesstrackerapi.workout.domain.SessionSet;
import dev.genesshoan.fitnesstrackerapi.workout.domain.WorkoutSession;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StatsRepositoryTest extends AbstractIntegrationTest {

    @Autowired
    private StatsRepository statsRepository;

    @Autowired
    private TestEntityFactory testEntityFactory;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("Should return trained dates in ascending order")
    void getTrainedDatesBeforeAsc_shouldReturnOrderedDistinctDates() {
        User user = testEntityFactory.createAndPersistUser();
        Instant first = Instant.parse("2026-09-10T10:00:00Z");
        persistCompletedSession(user, first, first);
        persistCompletedSession(user, first, first);
        Instant second = Instant.parse("2026-09-12T10:00:00Z");
        persistCompletedSession(user, second, second);

        assertThat(statsRepository.getTrainedDatesBeforeAsc(user.getId(), Instant.parse("2026-09-13T00:00:00Z")))
                .containsExactly(first, second);
    }

    @Test
    @DisplayName("Should exclude trained dates at or after the reference instant")
    void getTrainedDatesBeforeAsc_shouldRespectReferenceInstant() {
        User user = testEntityFactory.createAndPersistUser();
        Instant included = Instant.parse("2026-09-10T10:00:00Z");
        Instant excluded = Instant.parse("2026-09-12T10:00:00Z");
        persistCompletedSession(user, included, included);
        persistCompletedSession(user, excluded, excluded);

        assertThat(statsRepository.getTrainedDatesBeforeAsc(user.getId(), excluded))
                .containsExactly(included);
    }

    @Test
    @DisplayName("Should return no trained dates for another user")
    void getTrainedDatesBeforeAsc_shouldFilterByUser() {
        User owner = testEntityFactory.createAndPersistUser();
        User otherUser = testEntityFactory.createAndPersistUser();
        Instant completedAt = Instant.parse("2026-09-10T10:00:00Z");
        persistCompletedSession(owner, completedAt, completedAt);

        assertThat(statsRepository.getTrainedDatesBeforeAsc(otherUser.getId(), completedAt.plusSeconds(1)))
                .isEmpty();
    }

    @Test
    @DisplayName("Should ignore a session that carries a completion timestamp without being completed")
    void getTrainedDatesBeforeAsc_shouldIgnoreSessionsThatAreNotCompleted() {
        User user = testEntityFactory.createAndPersistUser();
        Instant completedAt = Instant.parse("2026-09-10T10:00:00Z");
        persistSession(user, SessionStatus.IN_PROGRESS, completedAt, completedAt);

        assertThat(statsRepository.getTrainedDatesBeforeAsc(user.getId(), completedAt.plusSeconds(1)))
                .isEmpty();
    }

    @Test
    @DisplayName("Should aggregate the training totals of the completed sessions")
    void getTrainingMetrics_shouldAggregateTheCompletedTraining() {
        User user = testEntityFactory.createAndPersistUser();
        Exercise firstExercise = testEntityFactory.createAndPersistExercise();
        Exercise secondExercise = testEntityFactory.createAndPersistExercise();

        Instant startedAt = Instant.parse("2026-09-10T10:00:00Z");
        WorkoutSession session = persistCompletedSession(user, startedAt, startedAt.plusSeconds(3600));

        SessionExercise firstSessionExercise =
                testEntityFactory.createAndPersistSessionExercise(session, firstExercise);
        persistSet(firstSessionExercise, 1, 10, 100.0, null, null, true);
        persistSet(firstSessionExercise, 2, 8, 50.0, 60, null, true);

        SessionExercise secondSessionExercise =
                testEntityFactory.createAndPersistSessionExercise(session, secondExercise);
        persistSet(secondSessionExercise, 1, 5, 20.0, null, 2.5, true);

        TrainingMetricsProjection metrics = statsRepository.getTrainingMetrics(user.getId());

        assertThat(metrics.totalWorkouts()).isEqualTo(1);
        assertThat(metrics.totalSets()).isEqualTo(3);
        assertThat(metrics.totalReps()).isEqualTo(23);
        assertThat(metrics.totalVolumeKg()).isEqualTo(1500.0);
        assertThat(metrics.totalTrainingSeconds()).isEqualTo(60);
        assertThat(metrics.totalDistanceKm()).isEqualTo(2.5);
        assertThat(metrics.distinctExercises()).isEqualTo(2);
    }

    @Test
    @DisplayName("Should not add or subtract training time for sessions without timed sets")
    void getTrainingMetrics_shouldIgnoreSessionTimestampsForDuration() {
        User user = testEntityFactory.createAndPersistUser();
        Instant startedAt = Instant.parse("2026-09-10T10:00:00Z");
        persistCompletedSession(user, startedAt, startedAt.plusSeconds(3600));
        persistCompletedSession(user, startedAt, startedAt.minusSeconds(600));

        TrainingMetricsProjection metrics = statsRepository.getTrainingMetrics(user.getId());

        assertThat(metrics.totalWorkouts()).isEqualTo(2);
        assertThat(metrics.totalTrainingSeconds()).isZero();
    }

    @Test
    @DisplayName("Should scope training duration to the requested user")
    void getTrainingMetrics_shouldNotIncludeAnotherUsersSessionDuration() {
        User user = testEntityFactory.createAndPersistUser();
        User otherUser = testEntityFactory.createAndPersistUser();
        Instant startedAt = Instant.parse("2026-09-10T10:00:00Z");
        WorkoutSession session = persistCompletedSession(otherUser, startedAt, startedAt.plusSeconds(1800));
        SessionExercise exercise = testEntityFactory.createAndPersistSessionExercise(
                session, testEntityFactory.createAndPersistExercise());
        persistSet(exercise, 1, null, null, 1800, null, true);

        TrainingMetricsProjection metrics = statsRepository.getTrainingMetrics(user.getId());

        assertThat(metrics.totalTrainingSeconds()).isZero();
    }

    @Test
    @DisplayName("Should ignore in-progress sessions and sets that are not completed")
    void getTrainingMetrics_shouldIgnoreIncompleteTraining() {
        User user = testEntityFactory.createAndPersistUser();
        Exercise exercise = testEntityFactory.createAndPersistExercise();

        Instant startedAt = Instant.parse("2026-09-10T10:00:00Z");
        WorkoutSession completedSession = persistCompletedSession(user, startedAt, startedAt.plusSeconds(3600));
        SessionExercise completedExercise =
                testEntityFactory.createAndPersistSessionExercise(completedSession, exercise);
        persistSet(completedExercise, 1, 10, 100.0, 60, null, true);

        WorkoutSession inProgressSession = persistSession(user, SessionStatus.IN_PROGRESS, startedAt, null);
        SessionExercise inProgressExercise =
                testEntityFactory.createAndPersistSessionExercise(inProgressSession, exercise);
        persistSet(inProgressExercise, 1, 10, 100.0, 120, null, true);
        persistSet(completedExercise, 2, 10, 100.0, 180, null, false);

        TrainingMetricsProjection metrics = statsRepository.getTrainingMetrics(user.getId());

        assertThat(metrics.totalWorkouts()).isEqualTo(1);
        assertThat(metrics.totalSets()).isEqualTo(1);
        assertThat(metrics.totalReps()).isEqualTo(10);
        assertThat(metrics.totalVolumeKg()).isEqualTo(1000.0);
        assertThat(metrics.totalTrainingSeconds()).isEqualTo(60);
        assertThat(metrics.distinctExercises()).isEqualTo(1);
    }

    @Test
    @DisplayName("Should return zeroed totals for a user without training")
    void getTrainingMetrics_shouldReturnZeroesForAUserWithoutTraining() {
        User user = testEntityFactory.createAndPersistUser();

        TrainingMetricsProjection metrics = statsRepository.getTrainingMetrics(user.getId());

        assertThat(metrics.totalWorkouts()).isZero();
        assertThat(metrics.totalSets()).isZero();
        assertThat(metrics.totalReps()).isZero();
        assertThat(metrics.totalVolumeKg()).isZero();
        assertThat(metrics.totalTrainingSeconds()).isZero();
        assertThat(metrics.totalDistanceKm()).isZero();
        assertThat(metrics.distinctExercises()).isZero();
    }

    @Test
    @DisplayName("Should return only completed weighted sets for session volume")
    void getSetsForVolume_shouldReturnCompletedWeightedSets() {
        User user = testEntityFactory.createAndPersistUser();
        Exercise exercise = testEntityFactory.createAndPersistExercise();
        WorkoutSession session = persistCompletedSession(user, Instant.now().minusSeconds(100), Instant.now());
        SessionExercise sessionExercise = testEntityFactory.createAndPersistSessionExercise(session, exercise);
        testEntityFactory.createAndPersistSessionSet(SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                .forSessionExercise(sessionExercise)
                .withWeightKg(50.0)
                .withReps(10)
                .withCompleted(true));
        testEntityFactory.createAndPersistSessionSet(SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                .forSessionExercise(sessionExercise)
                .withSetNumber(2)
                .withWeightKg(null)
                .withCompleted(true));

        assertThat(statsRepository.getSetsForVolume(session.getId(), user.getId()))
                .containsExactly(new VolumeSetProjection(50.0, 10));
    }

    @Test
    @DisplayName("Should return no volume sets for another user")
    void getSetsForVolume_shouldFilterByUser() {
        User owner = testEntityFactory.createAndPersistUser();
        User otherUser = testEntityFactory.createAndPersistUser();
        Exercise exercise = testEntityFactory.createAndPersistExercise();
        WorkoutSession session = persistCompletedSession(owner, Instant.now().minusSeconds(100), Instant.now());
        SessionExercise sessionExercise = testEntityFactory.createAndPersistSessionExercise(session, exercise);
        testEntityFactory.createAndPersistSessionSet(SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                .forSessionExercise(sessionExercise)
                .withCompleted(true));

        assertThat(statsRepository.getSetsForVolume(session.getId(), otherUser.getId()))
                .isEmpty();
    }

    @Test
    @DisplayName("Should return no volume sets for a session that is not completed")
    void getSetsForVolume_shouldIgnoreSessionsThatAreNotCompleted() {
        User user = testEntityFactory.createAndPersistUser();
        Exercise exercise = testEntityFactory.createAndPersistExercise();
        Instant startedAt = Instant.parse("2026-09-10T10:00:00Z");
        WorkoutSession session =
                persistSession(user, SessionStatus.IN_PROGRESS, startedAt, startedAt.plusSeconds(3600));
        SessionExercise sessionExercise = testEntityFactory.createAndPersistSessionExercise(session, exercise);
        testEntityFactory.createAndPersistSessionSet(SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                .forSessionExercise(sessionExercise)
                .withWeightKg(50.0)
                .withReps(10)
                .withCompleted(true));

        assertThat(statsRepository.getSetsForVolume(session.getId(), user.getId()))
                .isEmpty();
    }

    @Test
    @DisplayName("Should aggregate completed volume by local calendar month")
    void getMonthlyVolume_shouldAggregateByMonthAndTimezone() {
        User user = testEntityFactory.createAndPersistUser();
        Exercise exercise = testEntityFactory.createAndPersistExercise();
        Instant completedAt = Instant.parse("2026-01-31T23:30:00Z");
        WorkoutSession session = persistCompletedSession(user, completedAt.minusSeconds(100), completedAt);
        SessionExercise sessionExercise = testEntityFactory.createAndPersistSessionExercise(session, exercise);
        testEntityFactory.createAndPersistSessionSet(SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                .forSessionExercise(sessionExercise)
                .withCompleted(true)
                .withReps(10)
                .withWeightKg(50.0));

        assertThat(statsRepository.getMonthlyVolume(
                        user.getId(),
                        Instant.parse("2026-01-01T00:00:00Z"),
                        Instant.parse("2026-03-01T00:00:00Z"),
                        "UTC"))
                .containsExactly(new MonthlyVolumeProjection("2026-01", 500.0));
        assertThat(statsRepository.getMonthlyVolume(
                        user.getId(),
                        Instant.parse("2026-01-01T00:00:00Z"),
                        Instant.parse("2026-03-01T00:00:00Z"),
                        "Europe/Berlin"))
                .containsExactly(new MonthlyVolumeProjection("2026-02", 500.0));
    }

    @Test
    @DisplayName("Should return total completed volume for an instant range")
    void getVolume_shouldAggregateCompletedSetsInRange() {
        User user = testEntityFactory.createAndPersistUser();
        Exercise exercise = testEntityFactory.createAndPersistExercise();
        Instant completedAt = Instant.parse("2026-01-15T10:00:00Z");
        WorkoutSession session = persistCompletedSession(user, completedAt.minusSeconds(100), completedAt);
        SessionExercise sessionExercise = testEntityFactory.createAndPersistSessionExercise(session, exercise);
        persistSet(sessionExercise, 1, 8, 75.0, null, null, true);

        assertThat(statsRepository.getVolume(
                        user.getId(), Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-02-01T00:00:00Z")))
                .isEqualTo(600.0);
    }

    @Test
    @DisplayName("Should return zero volume when no completed set qualifies")
    void getVolume_shouldReturnZeroWhenNoSetsQualify() {
        assertThat(statsRepository.getVolume(
                        UUID.randomUUID(),
                        Instant.parse("2026-01-01T00:00:00Z"),
                        Instant.parse("2026-02-01T00:00:00Z")))
                .isZero();
    }

    @Test
    @DisplayName("Should ignore another user's sets when aggregating volume")
    void getVolume_shouldIgnoreAnotherUsersSets() {
        User owner = testEntityFactory.createAndPersistUser();
        User otherUser = testEntityFactory.createAndPersistUser();
        Exercise exercise = testEntityFactory.createAndPersistExercise();
        Instant completedAt = Instant.parse("2026-01-15T10:00:00Z");
        WorkoutSession session = persistCompletedSession(owner, completedAt.minusSeconds(100), completedAt);
        SessionExercise sessionExercise = testEntityFactory.createAndPersistSessionExercise(session, exercise);
        persistSet(sessionExercise, 1, 8, 75.0, null, null, true);

        assertThat(statsRepository.getVolume(
                        otherUser.getId(),
                        Instant.parse("2026-01-01T00:00:00Z"),
                        Instant.parse("2026-02-01T00:00:00Z")))
                .isZero();
    }

    @Test
    @DisplayName("Should return the highest estimated one rep max")
    void getSetForOneRepMax_shouldReturnHighestValue() {
        User user = testEntityFactory.createAndPersistUser();
        Exercise exercise = testEntityFactory.createAndPersistExercise();
        WorkoutSession session = persistCompletedSession(user, Instant.now().minusSeconds(100), Instant.now());
        SessionExercise sessionExercise = testEntityFactory.createAndPersistSessionExercise(session, exercise);
        testEntityFactory.createAndPersistSessionSet(SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                .forSessionExercise(sessionExercise)
                .withWeightKg(80.0)
                .withReps(5)
                .withCompleted(true));
        testEntityFactory.createAndPersistSessionSet(SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                .forSessionExercise(sessionExercise)
                .withSetNumber(2)
                .withWeightKg(100.0)
                .withReps(5)
                .withCompleted(true));

        assertThat(statsRepository.getSetForOneRepMax(user.getId(), exercise.getId()))
                .hasValueSatisfying(
                        result -> assertThat(result.estimatedOneRepMax()).isEqualTo(116.66666666666667));
    }

    @Test
    @DisplayName("Should return empty one rep max when no qualifying sets exist")
    void getSetForOneRepMax_shouldReturnEmptyWhenNoSetsExist() {
        assertThat(statsRepository.getSetForOneRepMax(UUID.randomUUID(), UUID.randomUUID()))
                .isEmpty();
    }

    @Test
    @DisplayName("Should return empty one rep max when every set is incomplete")
    void getSetForOneRepMax_shouldReturnEmptyWhenSetsAreIncomplete() {
        User user = testEntityFactory.createAndPersistUser();
        Exercise exercise = testEntityFactory.createAndPersistExercise();
        WorkoutSession session = persistCompletedSession(user, Instant.now().minusSeconds(100), Instant.now());
        SessionExercise sessionExercise = testEntityFactory.createAndPersistSessionExercise(session, exercise);
        testEntityFactory.createAndPersistSessionSet(SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                .forSessionExercise(sessionExercise)
                .withWeightKg(100.0)
                .withReps(5)
                .withCompleted(false));

        assertThat(statsRepository.getSetForOneRepMax(user.getId(), exercise.getId()))
                .isEmpty();
    }

    @Test
    @DisplayName("Should return the strongest set from each session in progress range")
    void getExerciseProgressPoints_shouldReturnBestSetPerSession() {
        User user = testEntityFactory.createAndPersistUser();
        Exercise exercise = testEntityFactory.createAndPersistExercise();
        Instant completedAt = Instant.parse("2026-09-10T10:00:00Z");
        WorkoutSession session = persistCompletedSession(user, completedAt.minusSeconds(3600), completedAt);
        SessionExercise sessionExercise = testEntityFactory.createAndPersistSessionExercise(session, exercise);
        testEntityFactory.createAndPersistSessionSet(SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                .forSessionExercise(sessionExercise)
                .withWeightKg(80.0)
                .withReps(5)
                .withCompleted(true));
        testEntityFactory.createAndPersistSessionSet(SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                .forSessionExercise(sessionExercise)
                .withSetNumber(2)
                .withWeightKg(100.0)
                .withReps(5)
                .withCompleted(true));

        var result = statsRepository.getExerciseProgressPoints(
                user.getId(), exercise.getId(), completedAt.minusSeconds(1), completedAt.plusSeconds(1));

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().weightKg()).isEqualTo(100.0);
        assertThat(result.getFirst().reps()).isEqualTo(5);
    }

    @Test
    @DisplayName("Should return no progress points outside the requested range")
    void getExerciseProgressPoints_shouldRespectDateRange() {
        User user = testEntityFactory.createAndPersistUser();
        Exercise exercise = testEntityFactory.createAndPersistExercise();
        Instant completedAt = Instant.parse("2026-09-10T10:00:00Z");
        WorkoutSession session = persistCompletedSession(user, completedAt.minusSeconds(3600), completedAt);
        SessionExercise sessionExercise = testEntityFactory.createAndPersistSessionExercise(session, exercise);
        testEntityFactory.createAndPersistSessionSet(SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                .forSessionExercise(sessionExercise)
                .withCompleted(true));

        assertThat(statsRepository.getExerciseProgressPoints(
                        user.getId(), exercise.getId(), completedAt.plusSeconds(1), completedAt.plusSeconds(2)))
                .isEmpty();
    }

    @Test
    @DisplayName("Should return every muscle with zero stimulus when no data qualifies")
    void getMuscleIntensity_shouldReturnZeroForEveryMuscleWhenNoDataQualifies() {
        Muscle unstimulatedMuscle =
                testEntityFactory.createAndPersistMuscle(MuscleBuilder.aMuscle(testEntityFactory.faker())
                        .withName("Unstimulated Muscle")
                        .withSlug("unstimulated-muscle")
                        .withBodyRegion(BodyRegion.OTHER));
        Instant from = Instant.parse("2026-01-01T00:00:00Z");

        List<MuscleIntensityProjection> result =
                statsRepository.getMuscleIntensity(UUID.randomUUID(), from, from.plusSeconds(86400));

        assertThat(result).isNotEmpty().allSatisfy(projection -> {
            assertThat(projection.impactLevel()).isNull();
            assertThat(projection.rawStimulus()).isZero();
        });
        assertThat(result)
                .contains(new MuscleIntensityProjection(
                        unstimulatedMuscle.getId(),
                        "Unstimulated Muscle",
                        "unstimulated-muscle",
                        BodyRegion.OTHER,
                        null,
                        null,
                        null,
                        0.0));
    }

    @Test
    @DisplayName("Should count completed strength sets by impact level")
    void getMuscleIntensity_shouldCountStrengthSetsByImpactLevel() {
        Muscle targetMuscle = testEntityFactory.createAndPersistMuscle(MuscleBuilder.aMuscle(testEntityFactory.faker())
                .withName("Strength Muscle")
                .withSlug("strength-muscle")
                .withBodyRegion(BodyRegion.CHEST));
        Muscle zeroMuscle = testEntityFactory.createAndPersistMuscle(MuscleBuilder.aMuscle(testEntityFactory.faker())
                .withName("Zero Strength Muscle")
                .withSlug("zero-strength-muscle")
                .withBodyRegion(BodyRegion.BACK));
        Exercise primaryExercise = persistExercise(Category.STRENGTH, targetMuscle, ImpactLevel.PRIMARY);
        Exercise secondaryExercise = persistExercise(Category.STRENGTH, targetMuscle, ImpactLevel.SECONDARY);
        User user = testEntityFactory.createAndPersistUser();
        Instant completedAt = Instant.parse("2026-09-10T10:00:00Z");
        WorkoutSession session = persistCompletedSession(user, completedAt.minusSeconds(3600), completedAt);

        SessionExercise primarySessionExercise = persistSessionExercise(session, primaryExercise, 1);
        persistSet(primarySessionExercise, 1, 1000, 1000.0, null, null, true);

        SessionExercise secondarySessionExercise = persistSessionExercise(session, secondaryExercise, 2);
        persistSet(secondarySessionExercise, 1, 5, null, null, null, true);
        persistSet(secondarySessionExercise, 2, 8, 0.0, null, null, true);

        List<MuscleIntensityProjection> result = statsRepository.getMuscleIntensity(
                user.getId(), completedAt.minusSeconds(1), completedAt.plusSeconds(1));

        List<MuscleIntensityProjection> targetRows = result.stream()
                .filter(projection -> projection.muscleId().equals(targetMuscle.getId()))
                .toList();
        assertThat(targetRows)
                .extracting(MuscleIntensityProjection::impactLevel)
                .containsExactlyInAnyOrder(ImpactLevel.PRIMARY, ImpactLevel.SECONDARY);
        assertThat(targetRows)
                .filteredOn(projection -> projection.impactLevel() == ImpactLevel.PRIMARY)
                .singleElement()
                .extracting(MuscleIntensityProjection::rawStimulus)
                .isEqualTo(1.0);
        assertThat(targetRows)
                .filteredOn(projection -> projection.impactLevel() == ImpactLevel.SECONDARY)
                .singleElement()
                .extracting(MuscleIntensityProjection::rawStimulus)
                .isEqualTo(2.0);
        assertThat(result)
                .contains(new MuscleIntensityProjection(
                        zeroMuscle.getId(),
                        "Zero Strength Muscle",
                        "zero-strength-muscle",
                        BodyRegion.BACK,
                        null,
                        null,
                        null,
                        0.0));
    }

    @Test
    @DisplayName("Should count sets equally regardless of strength load")
    void getMuscleIntensity_shouldCountStrengthSetsWithoutLoadScaling() {
        Muscle highVolumeMuscle =
                testEntityFactory.createAndPersistMuscle(MuscleBuilder.aMuscle(testEntityFactory.faker())
                        .withName("High Volume Muscle")
                        .withSlug("high-volume-muscle")
                        .withBodyRegion(BodyRegion.LEGS));
        Muscle lowVolumeMuscle =
                testEntityFactory.createAndPersistMuscle(MuscleBuilder.aMuscle(testEntityFactory.faker())
                        .withName("Low Volume Muscle")
                        .withSlug("low-volume-muscle")
                        .withBodyRegion(BodyRegion.BACK));
        Exercise highVolumeExercise = persistExercise(Category.STRENGTH, highVolumeMuscle, ImpactLevel.PRIMARY);
        Exercise lowVolumeExercise = persistExercise(Category.STRENGTH, lowVolumeMuscle, ImpactLevel.PRIMARY);
        User user = testEntityFactory.createAndPersistUser();
        Instant completedAt = Instant.parse("2026-09-10T10:00:00Z");
        WorkoutSession session = persistCompletedSession(user, completedAt.minusSeconds(3600), completedAt);

        persistSet(persistSessionExercise(session, highVolumeExercise, 1), 1, 1_000_000, 1_000_000.0, null, null, true);
        persistSet(persistSessionExercise(session, lowVolumeExercise, 2), 1, 1, 1.0, null, null, true);

        List<MuscleIntensityProjection> result = statsRepository.getMuscleIntensity(
                user.getId(), completedAt.minusSeconds(1), completedAt.plusSeconds(1));
        double highVolumeStimulus = result.stream()
                .filter(projection -> projection.muscleId().equals(highVolumeMuscle.getId()))
                .findFirst()
                .orElseThrow()
                .rawStimulus();
        double lowVolumeStimulus = result.stream()
                .filter(projection -> projection.muscleId().equals(lowVolumeMuscle.getId()))
                .findFirst()
                .orElseThrow()
                .rawStimulus();

        assertThat(highVolumeStimulus).isEqualTo(1.0);
        assertThat(lowVolumeStimulus).isEqualTo(1.0);
    }

    @Test
    @DisplayName("Should count completed cardio sets regardless of recorded measurements")
    void getMuscleIntensity_shouldCountCardioSetsWithoutMetricScaling() {
        Muscle muscle = testEntityFactory.createAndPersistMuscle(MuscleBuilder.aMuscle(testEntityFactory.faker())
                .withName("Cardio Muscle")
                .withSlug("cardio-muscle")
                .withBodyRegion(BodyRegion.LEGS));
        Exercise exercise = persistExercise(Category.CARDIO, muscle, ImpactLevel.PRIMARY);
        User user = testEntityFactory.createAndPersistUser();
        Instant completedAt = Instant.parse("2026-09-10T10:00:00Z");
        WorkoutSession session = persistCompletedSession(user, completedAt.minusSeconds(3600), completedAt);
        SessionExercise sessionExercise = testEntityFactory.createAndPersistSessionExercise(session, exercise);

        persistSet(sessionExercise, 1, null, null, 1000, null, true);
        persistSet(sessionExercise, 2, null, null, 100, 9.0, true);
        persistSet(sessionExercise, 3, null, null, 100, 10.0, true);
        persistSet(sessionExercise, 4, null, null, null, null, true);

        List<MuscleIntensityProjection> result = statsRepository.getMuscleIntensity(
                user.getId(), completedAt.minusSeconds(1), completedAt.plusSeconds(1));

        assertThat(result)
                .filteredOn(projection -> projection.muscleId().equals(muscle.getId()))
                .singleElement()
                .extracting(MuscleIntensityProjection::rawStimulus)
                .isEqualTo(4.0);
    }

    @Test
    @DisplayName("Should count mobility sets regardless of duration")
    void getMuscleIntensity_shouldCountMobilitySetsWithoutDurationScaling() {
        Muscle muscle = testEntityFactory.createAndPersistMuscle(MuscleBuilder.aMuscle(testEntityFactory.faker())
                .withName("Mobility Muscle")
                .withSlug("mobility-muscle")
                .withBodyRegion(BodyRegion.OTHER));
        Exercise exercise = persistExercise(Category.MOBILITY, muscle, ImpactLevel.PRIMARY);
        User user = testEntityFactory.createAndPersistUser();
        Instant completedAt = Instant.parse("2026-09-10T10:00:00Z");
        WorkoutSession session = persistCompletedSession(user, completedAt.minusSeconds(3600), completedAt);
        SessionExercise sessionExercise = testEntityFactory.createAndPersistSessionExercise(session, exercise);

        // MOBILITY guarantees duration only: reps, weight and distance are always null.
        persistSet(sessionExercise, 1, null, null, 100, null, true);
        persistSet(sessionExercise, 2, null, null, 25, null, true);

        List<MuscleIntensityProjection> result = statsRepository.getMuscleIntensity(
                user.getId(), completedAt.minusSeconds(1), completedAt.plusSeconds(1));

        assertThat(result)
                .filteredOn(projection -> projection.muscleId().equals(muscle.getId()))
                .singleElement()
                .extracting(MuscleIntensityProjection::rawStimulus)
                .isEqualTo(2.0);
    }

    @Test
    @DisplayName("Should count completed mobility sets even when duration is missing")
    void getMuscleIntensity_shouldCountMobilitySetsWithMissingDuration() {
        Muscle muscle = testEntityFactory.createAndPersistMuscle(MuscleBuilder.aMuscle(testEntityFactory.faker())
                .withName("Timeless Mobility Muscle")
                .withSlug("timeless-mobility-muscle")
                .withBodyRegion(BodyRegion.OTHER));
        Exercise exercise = persistExercise(Category.MOBILITY, muscle, ImpactLevel.PRIMARY);
        User user = testEntityFactory.createAndPersistUser();
        Instant completedAt = Instant.parse("2026-09-10T10:00:00Z");
        WorkoutSession session = persistCompletedSession(user, completedAt.minusSeconds(3600), completedAt);
        SessionExercise sessionExercise = testEntityFactory.createAndPersistSessionExercise(session, exercise);

        persistSet(sessionExercise, 1, null, null, null, null, true);
        persistSet(sessionExercise, 2, null, null, 0, null, true);

        List<MuscleIntensityProjection> result = statsRepository.getMuscleIntensity(
                user.getId(), completedAt.minusSeconds(1), completedAt.plusSeconds(1));

        assertThat(result)
                .filteredOn(projection -> projection.muscleId().equals(muscle.getId()))
                .singleElement()
                .extracting(MuscleIntensityProjection::rawStimulus)
                .isEqualTo(2.0);
    }

    @Test
    @Transactional
    @DisplayName("Should count completed sets without modality-specific scoring")
    void getMuscleIntensity_shouldCountSetsForUnknownCategory() {
        Muscle muscle = testEntityFactory.createAndPersistMuscle(MuscleBuilder.aMuscle(testEntityFactory.faker())
                .withName("Outsider Muscle")
                .withSlug("outsider-muscle")
                .withBodyRegion(BodyRegion.OTHER));
        Exercise exercise = persistExercise(Category.STRENGTH, muscle, ImpactLevel.PRIMARY);
        User user = testEntityFactory.createAndPersistUser();
        Instant completedAt = Instant.parse("2026-09-10T10:00:00Z");
        WorkoutSession session = persistCompletedSession(user, completedAt.minusSeconds(3600), completedAt);
        SessionExercise sessionExercise = testEntityFactory.createAndPersistSessionExercise(session, exercise);

        persistSet(sessionExercise, 1, 10, 50.0, null, null, true);

        // The production schema only permits the three known modalities, so an out-of-domain
        // category can exist only by relaxing the constraint inside this rolled-back
        // transaction. Both names are dropped because the Hibernate test schema and the
        // Flyway migration name the same check differently.
        jdbcTemplate.execute("ALTER TABLE exercises DROP CONSTRAINT IF EXISTS ck_exercises_category");
        jdbcTemplate.execute("ALTER TABLE exercises DROP CONSTRAINT IF EXISTS exercises_category_check");
        jdbcTemplate.update("UPDATE exercises SET category = 'CALISTHENICS' WHERE id = ?", exercise.getId());

        // The category flip is a raw UPDATE that can silently match no rows, so prove the
        // premise: without this the test could pass without ever reaching the query's
        // unknown-category branch.
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT category FROM exercises WHERE id = ?", String.class, exercise.getId()))
                .isEqualTo("CALISTHENICS");

        List<MuscleIntensityProjection> result = statsRepository.getMuscleIntensity(
                user.getId(), completedAt.minusSeconds(1), completedAt.plusSeconds(1));

        assertThat(result)
                .filteredOn(projection -> projection.muscleId().equals(muscle.getId()))
                .singleElement()
                .extracting(MuscleIntensityProjection::rawStimulus)
                .isEqualTo(1.0);
    }

    @Test
    @DisplayName("Should filter muscle intensity by ownership, completion, and date boundaries")
    void getMuscleIntensity_shouldApplyAllQualifyingFilters() {
        Muscle muscle = testEntityFactory.createAndPersistMuscle(MuscleBuilder.aMuscle(testEntityFactory.faker())
                .withName("Filtered Muscle")
                .withSlug("filtered-muscle")
                .withBodyRegion(BodyRegion.BACK));
        Exercise exercise = persistExercise(Category.STRENGTH, muscle, ImpactLevel.PRIMARY);
        User user = testEntityFactory.createAndPersistUser();
        User otherUser = testEntityFactory.createAndPersistUser();
        Instant from = Instant.parse("2026-09-10T00:00:00Z");
        Instant toExclusive = from.plusSeconds(86400);

        WorkoutSession includedSession = persistCompletedSession(user, from.minusSeconds(3600), from);
        persistSet(
                testEntityFactory.createAndPersistSessionExercise(includedSession, exercise),
                1,
                10,
                10.0,
                null,
                null,
                true);

        WorkoutSession upperBoundarySession = persistCompletedSession(user, from, toExclusive);
        persistSet(
                testEntityFactory.createAndPersistSessionExercise(upperBoundarySession, exercise),
                1,
                100000,
                100000.0,
                null,
                null,
                true);

        WorkoutSession incompleteSetSession = persistCompletedSession(user, from, from.plusSeconds(3600));
        persistSet(
                testEntityFactory.createAndPersistSessionExercise(incompleteSetSession, exercise),
                1,
                100000,
                100000.0,
                null,
                null,
                false);

        WorkoutSession inProgressSession =
                persistSession(user, SessionStatus.IN_PROGRESS, from.minusSeconds(3600), from.plusSeconds(7200));
        persistSet(
                testEntityFactory.createAndPersistSessionExercise(inProgressSession, exercise),
                1,
                100000,
                100000.0,
                null,
                null,
                true);

        WorkoutSession missingCompletionTimeSession = persistCompletedSession(user, from.minusSeconds(3600), null);
        persistSet(
                testEntityFactory.createAndPersistSessionExercise(missingCompletionTimeSession, exercise),
                1,
                100000,
                100000.0,
                null,
                null,
                true);

        WorkoutSession otherUserSession =
                persistCompletedSession(otherUser, from.minusSeconds(3600), from.plusSeconds(60));
        persistSet(
                testEntityFactory.createAndPersistSessionExercise(otherUserSession, exercise),
                1,
                100000,
                100000.0,
                null,
                null,
                true);

        List<MuscleIntensityProjection> result = statsRepository.getMuscleIntensity(user.getId(), from, toExclusive);

        assertThat(result)
                .filteredOn(projection -> projection.muscleId().equals(muscle.getId()))
                .singleElement()
                .extracting(MuscleIntensityProjection::rawStimulus)
                .isEqualTo(1.0);
    }

    @Test
    @DisplayName("Should return every catalog muscle with session effective-set counts")
    void getSessionMuscleIntensity_shouldCountCompletedSetsAndReturnCatalog() {
        Muscle trainedMuscle = testEntityFactory.createAndPersistMuscle(MuscleBuilder.aMuscle(testEntityFactory.faker())
                .withName("Session Muscle")
                .withSlug("session-muscle")
                .withBodyRegion(BodyRegion.CHEST));
        Muscle untrainedMuscle =
                testEntityFactory.createAndPersistMuscle(MuscleBuilder.aMuscle(testEntityFactory.faker())
                        .withName("Untrained Session Muscle")
                        .withSlug("untrained-session-muscle")
                        .withBodyRegion(BodyRegion.BACK));
        Exercise exercise = persistExercise(Category.STRENGTH, trainedMuscle, ImpactLevel.PRIMARY);
        User user = testEntityFactory.createAndPersistUser();
        User otherUser = testEntityFactory.createAndPersistUser();
        Instant startedAt = Instant.parse("2026-09-10T10:00:00Z");
        WorkoutSession session = persistSession(user, SessionStatus.IN_PROGRESS, startedAt, null);
        SessionExercise sessionExercise = persistSessionExercise(session, exercise, 1);
        persistSet(sessionExercise, 1, 10, 20.0, null, null, true);
        persistSet(sessionExercise, 2, 10, 20.0, null, null, true);
        persistSet(sessionExercise, 3, 1000, 1000.0, null, null, false);

        List<MuscleIntensityProjection> result =
                statsRepository.getSessionMuscleIntensity(session.getId(), user.getId());

        assertThat(result).hasSizeGreaterThanOrEqualTo(2);
        assertThat(result)
                .filteredOn(projection -> projection.muscleId().equals(trainedMuscle.getId()))
                .singleElement()
                .extracting(MuscleIntensityProjection::rawStimulus)
                .isEqualTo(2.0);
        assertThat(result)
                .contains(new MuscleIntensityProjection(
                        untrainedMuscle.getId(),
                        "Untrained Session Muscle",
                        "untrained-session-muscle",
                        BodyRegion.BACK,
                        null,
                        null,
                        null,
                        0.0));
        assertThat(statsRepository.getSessionMuscleIntensity(session.getId(), otherUser.getId()))
                .isEmpty();
    }

    private SessionExercise persistSessionExercise(WorkoutSession session, Exercise exercise, int position) {
        return testEntityFactory.createAndPersistSessionExercise(
                SessionExerciseBuilder.aSessionExercise(testEntityFactory.faker())
                        .forWorkoutSession(session)
                        .forExercise(exercise)
                        .withPosition(position));
    }

    private Exercise persistExercise(Category category, Muscle muscle, ImpactLevel impactLevel) {
        return testEntityFactory.createAndPersistExerciseWithMuscles(
                ExerciseBuilder.anExercise(testEntityFactory.faker()).withCategory(category),
                List.of(muscle),
                impactLevel);
    }

    private SessionSet persistSet(
            SessionExercise sessionExercise,
            int setNumber,
            Integer reps,
            Double weightKg,
            Integer durationSeconds,
            Double distanceKm,
            boolean completed) {
        return testEntityFactory.createAndPersistSessionSet(SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                .forSessionExercise(sessionExercise)
                .withSetNumber(setNumber)
                .withReps(reps)
                .withWeightKg(weightKg)
                .withDurationSeconds(durationSeconds)
                .withDistanceKm(distanceKm)
                .withCompleted(completed));
    }

    private WorkoutSession persistSession(User user, SessionStatus status, Instant startedAt, Instant completedAt) {
        return testEntityFactory.createAndPersistWorkoutSession(
                WorkoutSessionBuilder.aWorkoutSession(testEntityFactory.faker())
                        .forUser(user)
                        .withStatus(status)
                        .withStartedAt(startedAt)
                        .withCompletedAt(completedAt));
    }

    private WorkoutSession persistCompletedSession(User user, Instant startedAt, Instant completedAt) {
        return persistSession(user, SessionStatus.COMPLETED, startedAt, completedAt);
    }
}
