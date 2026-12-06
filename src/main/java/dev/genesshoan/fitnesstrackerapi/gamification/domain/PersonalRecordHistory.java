package dev.genesshoan.fitnesstrackerapi.gamification.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import dev.genesshoan.fitnesstrackerapi.common.domain.BaseEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

/** A historical event recording that a set established a new personal record. */
@Entity
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@Table(name = "personal_record_history")
public class PersonalRecordHistory extends BaseEntity {

    @Column(nullable = false, updatable = false)
    private UUID userId;

    @Column(nullable = false, updatable = false)
    private UUID exerciseId;

    @Column(nullable = false, updatable = false, length = 32)
    @Enumerated(EnumType.STRING)
    private PersonalRecordMetric metric;

    @Column(updatable = false)
    private Double weightKg;

    @Column(nullable = false, updatable = false)
    private Double value;

    @Column(updatable = false)
    private UUID setId;

    @Column(updatable = false)
    private UUID sessionId;

    @Column(nullable = false, updatable = false)
    private Instant achievedAt;
}
