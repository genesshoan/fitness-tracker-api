package dev.genesshoan.fitnesstrackerapi.workout.mapper;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import dev.genesshoan.fitnesstrackerapi.workout.domain.SessionSet;
import dev.genesshoan.fitnesstrackerapi.workout.dto.PersonalRecordResponse;
import dev.genesshoan.fitnesstrackerapi.workout.dto.SessionSetRequest;
import dev.genesshoan.fitnesstrackerapi.workout.dto.SessionSetResponse;
import dev.genesshoan.fitnesstrackerapi.workout.dto.UnlockedAchievement;
import org.mapstruct.Builder;
import org.mapstruct.Context;
import org.mapstruct.IterableMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

@Mapper(componentModel = "spring", builder = @Builder(disableBuilder = true))
public interface SessionSetMapper {

    @Mapping(target = "completed", constant = "false")
    SessionSetRequest toDefaultSessionSetRequest(SessionSet sessionSet);

    @Mapping(target = "achievements", expression = "java(getAchievements(set.getId(), achievementsBySetId))")
    @Mapping(target = "personalRecords", expression = "java(getPersonalRecords(set.getId(), personalRecordsBySetId))")
    @Named("withAchievements")
    SessionSetResponse toResponse(
            SessionSet set,
            @Context Map<UUID, List<UnlockedAchievement>> achievementsBySetId,
            @Context Map<UUID, List<PersonalRecordResponse>> personalRecordsBySetId);

    default SessionSetResponse toResponse(SessionSet set, Map<UUID, List<UnlockedAchievement>> achievementsBySetId) {
        return toResponse(set, achievementsBySetId, Map.of());
    }

    @IterableMapping(qualifiedByName = "withAchievements")
    List<SessionSetResponse> toResponses(
            List<SessionSet> sets,
            @Context Map<UUID, List<UnlockedAchievement>> achievementsBySetId,
            @Context Map<UUID, List<PersonalRecordResponse>> personalRecordsBySetId);

    default List<SessionSetResponse> toResponses(
            List<SessionSet> sets, Map<UUID, List<UnlockedAchievement>> achievementsBySetId) {
        return toResponses(sets, achievementsBySetId, Map.of());
    }

    @Named("withoutAchievements")
    default SessionSetResponse toResponseWithoutAchievements(SessionSet set) {
        return toResponse(set, Map.of(), Map.of());
    }

    default List<UnlockedAchievement> getAchievements(
            UUID setId, @Context Map<UUID, List<UnlockedAchievement>> achievementsBySetId) {

        return achievementsBySetId.getOrDefault(setId, List.of());
    }

    default List<PersonalRecordResponse> getPersonalRecords(
            UUID setId, @Context Map<UUID, List<PersonalRecordResponse>> personalRecordsBySetId) {
        return personalRecordsBySetId.getOrDefault(setId, List.of());
    }
}
