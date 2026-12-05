package dev.genesshoan.fitnesstrackerapi.gamification.infrastructure.persistence;

import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

/** Serializes personal-record evaluation and refreshes for one user. */
@Repository
@RequiredArgsConstructor
public class PersonalRecordEvaluationLockRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public void lockUserForRecordEvaluation(UUID userId) {
        jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE id = :userId FOR NO KEY UPDATE",
                new MapSqlParameterSource("userId", userId),
                UUID.class);
    }
}
