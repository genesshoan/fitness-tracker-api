ALTER TABLE session_sets
    ADD COLUMN completed_at TIMESTAMP WITH TIME ZONE;

UPDATE session_sets
SET completed_at = updated_at
WHERE completed = true;

CREATE TABLE personal_record_history
(
    id          UUID                     NOT NULL DEFAULT uuidv7(),
    user_id     UUID                     NOT NULL,
    exercise_id UUID                     NOT NULL,
    metric      VARCHAR(32)              NOT NULL,
    weight_kg   DOUBLE PRECISION,
    value       DOUBLE PRECISION         NOT NULL,
    set_id      UUID,
    session_id  UUID,
    achieved_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_personal_record_history PRIMARY KEY (id),
    CONSTRAINT fk_personal_record_history_user FOREIGN KEY (user_id) REFERENCES users (id)
        ON DELETE CASCADE,
    CONSTRAINT fk_personal_record_history_exercise FOREIGN KEY (exercise_id) REFERENCES exercises (id)
        ON DELETE CASCADE,
    CONSTRAINT fk_personal_record_history_set FOREIGN KEY (set_id) REFERENCES session_sets (id)
        ON DELETE SET NULL,
    CONSTRAINT fk_personal_record_history_session FOREIGN KEY (session_id) REFERENCES workout_sessions (id)
        ON DELETE SET NULL,
    CONSTRAINT ck_personal_record_history_metric
        CHECK (metric IN ('MAX_WEIGHT', 'MAX_ESTIMATED_1RM', 'MAX_REPS_AT_WEIGHT',
            'MAX_DISTANCE', 'MAX_DURATION')),
    CONSTRAINT ck_personal_record_history_value CHECK (value > 0),
    CONSTRAINT ck_personal_record_history_weight CHECK (
        (metric = 'MAX_REPS_AT_WEIGHT' AND weight_kg IS NOT NULL AND weight_kg > 0)
            OR (metric <> 'MAX_REPS_AT_WEIGHT' AND weight_kg IS NULL))
);

CREATE INDEX idx_personal_record_history_user_session
    ON personal_record_history (user_id, session_id);

CREATE INDEX idx_personal_record_history_user_set
    ON personal_record_history (user_id, set_id);

-- Preserve the records already known before history tracking was introduced.
INSERT INTO personal_record_history (
    id, user_id, exercise_id, metric, weight_kg, value, set_id, session_id, achieved_at, created_at, updated_at)
SELECT uuidv7(), user_id, exercise_id, metric, weight_kg, value, set_id, session_id,
       achieved_at, created_at, updated_at
FROM personal_records;
