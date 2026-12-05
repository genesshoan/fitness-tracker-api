package dev.genesshoan.fitnesstrackerapi.gamification.infrastructure.persistence;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import dev.genesshoan.fitnesstrackerapi.gamification.domain.PersonalRecordHistory;

/** Persistence operations for the personal-record improvement history. */
@Repository
public interface PersonalRecordHistoryRepository extends JpaRepository<PersonalRecordHistory, UUID> {

    List<PersonalRecordHistory> findByUserIdAndSessionId(UUID userId, UUID sessionId);

    List<PersonalRecordHistory> findByUserIdAndSetId(UUID userId, UUID setId);

    void deleteByUserIdAndExerciseId(UUID userId, UUID exerciseId);
}
