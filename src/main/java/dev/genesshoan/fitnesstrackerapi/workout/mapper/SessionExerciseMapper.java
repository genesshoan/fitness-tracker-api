package dev.genesshoan.fitnesstrackerapi.workout.mapper;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import dev.genesshoan.fitnesstrackerapi.exercise.infrastructure.web.ExerciseMapper;
import dev.genesshoan.fitnesstrackerapi.workout.domain.SessionExercise;
import dev.genesshoan.fitnesstrackerapi.workout.dto.PersonalRecordResponse;
import dev.genesshoan.fitnesstrackerapi.workout.dto.SessionExerciseAddedResponse;
import dev.genesshoan.fitnesstrackerapi.workout.dto.SessionExercisePosition;
import dev.genesshoan.fitnesstrackerapi.workout.dto.SessionExerciseResponse;
import dev.genesshoan.fitnesstrackerapi.workout.dto.UnlockedAchievement;
import org.mapstruct.Builder;
import org.mapstruct.Context;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

@Mapper(
        componentModel = "spring",
        builder = @Builder(disableBuilder = true),
        uses = {SessionSetMapper.class, ExerciseMapper.class})
public interface SessionExerciseMapper {

    SessionExerciseResponse toSessionExerciseResponse(
            SessionExercise sessionExercise,
            @Context Map<UUID, List<UnlockedAchievement>> achievementsBySetId,
            @Context Map<UUID, List<PersonalRecordResponse>> personalRecordsBySetId);

    default SessionExerciseResponse toSessionExerciseResponse(
            SessionExercise sessionExercise, Map<UUID, List<UnlockedAchievement>> achievementsBySetId) {
        return toSessionExerciseResponse(sessionExercise, achievementsBySetId, Map.of());
    }

    @Named("withoutAchievements")
    default SessionExerciseResponse toResponseWithoutAchievements(SessionExercise sessionExercise) {
        return toSessionExerciseResponse(sessionExercise, Map.of(), Map.of());
    }

    @Named("withoutAchievementsWithPersonalRecords")
    default SessionExerciseResponse toResponseWithoutAchievementsWithPersonalRecords(
            SessionExercise sessionExercise, @Context Map<UUID, List<PersonalRecordResponse>> personalRecordsBySetId) {
        return toSessionExerciseResponse(sessionExercise, Map.of(), personalRecordsBySetId);
    }

    @Mapping(source = "id", target = "exerciseId")
    SessionExercisePosition toSessionExercisePosition(SessionExercise sessionExercise);

    List<SessionExercisePosition> toSessionExercisePositionList(List<SessionExercise> exercises);

    @Mapping(target = "newExercise", qualifiedByName = "withoutAchievementsWithPersonalRecords")
    SessionExerciseAddedResponse toSessionExerciseAddedResponse(
            SessionExercise newExercise,
            List<SessionExercise> shiftedPositions,
            @Context Map<UUID, List<PersonalRecordResponse>> personalRecordsBySetId);

    default SessionExerciseAddedResponse toSessionExerciseAddedResponse(
            SessionExercise newExercise, List<SessionExercise> shiftedPositions) {
        return toSessionExerciseAddedResponse(newExercise, shiftedPositions, Map.of());
    }
}
