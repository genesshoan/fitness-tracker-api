ALTER TABLE routine_exercises
    DROP CONSTRAINT uk_routine_exercise_position,
    ADD CONSTRAINT uk_routine_exercise_position
        UNIQUE (routine_id, position)
        DEFERRABLE INITIALLY DEFERRED;
