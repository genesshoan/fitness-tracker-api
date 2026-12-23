package dev.genesshoan.fitnesstrackerapi.workout.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import dev.genesshoan.fitnesstrackerapi.common.domain.BaseEntity;
import dev.genesshoan.fitnesstrackerapi.exercise.domain.Exercise;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.BatchSize;

/** An ordered exercise within a workout session and its performed sets. */
@Getter
@Setter
@Entity
@SuperBuilder
@NoArgsConstructor
@Table(
        name = "session_exercises",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_session_exercises_session_id_position",
                    columnNames = {"session_id", "position"})
        })
public class SessionExercise extends BaseEntity {

    @Column(nullable = false)
    private int position;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id")
    private WorkoutSession workoutSession;

    /**
     * The catalog exercise performed in this session exercise.
     *
     * <p>Eager on purpose: a GraalVM native image cannot generate the Hibernate
     * proxy that a lazy to-one needs, and the session row is read before the
     * association is touched. The queries that read the catalog exercise join
     * it, so the eager fetch does not add a query there.
     */
    @ManyToOne(optional = false, fetch = FetchType.EAGER)
    @JoinColumn(name = "exercise_id")
    private Exercise exercise;

    @Builder.Default
    @OneToMany(mappedBy = "sessionExercise", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("setNumber ASC")
    @BatchSize(size = 20)
    private List<SessionSet> sets = new ArrayList<>();

    /** Adds a set and synchronizes its parent relationship. */
    public void addSet(SessionSet set) {
        sets.add(set);
        set.setSessionExercise(this);
    }

    /** Removes a set and closes the following set-number gap. */
    public void removeSet(SessionSet set) {
        int deletedPosition = set.getSetNumber();

        sets.remove(set);
        set.setSessionExercise(null);

        closeSetNumberGap(deletedPosition);
    }

    /** Finds a set by its session-set ID. */
    public Optional<SessionSet> findSet(UUID sessionSetId) {
        return sets.stream().filter(set -> set.getId().equals(sessionSetId)).findFirst();
    }

    /** Returns the current number of sets in this exercise. */
    public int getSetCount() {
        return sets.size();
    }

    private void closeSetNumberGap(int deletedPosition) {
        sets.stream()
                .filter(ss -> ss.getSetNumber() >= deletedPosition)
                .forEach(ss -> ss.setSetNumber(ss.getSetNumber() - 1));
    }
}
