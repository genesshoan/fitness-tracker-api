package dev.genesshoan.fitnesstrackerapi.progressrecord;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import dev.genesshoan.fitnesstrackerapi.common.domain.BaseEntity;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

/**
 * Represents a user's body measurement snapshot at a specific date.
 *
 * <p>Each progress record captures the user's weight and optional body fat percentage
 * on a given date. The combination of user_id and recorded_at is unique, ensuring
 * only one measurement per day per user.
 *
 * <p>Fields are immutable after creation (updatable = false).
 */
@Entity
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "progress_records", uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "recorded_at"}))
public class ProgressRecord extends BaseEntity {

    /**
     * The date when the measurement was recorded.
     * Immutable after creation.
     */
    @Column(nullable = false, updatable = false)
    private LocalDate recordedAt;

    /**
     * User weight in kilograms.
     * Immutable after creation.
     */
    @Column(nullable = false, updatable = false)
    private Double weightKg;

    /**
     * Optional body fat percentage (0-100).
     */
    private Double bodyFatPercentage;

    /**
     * The user who owns this progress record.
     *
     * <p>Stored as the plain identifier of the owner, the same way the routine
     * stores its owner. The progress records never read the user, so an
     * association would load a row that no response uses, and a GraalVM native
     * image cannot generate the Hibernate proxy that a lazy to-one needs.
     */
    @Column(name = "user_id", nullable = false)
    private UUID userId;
}
