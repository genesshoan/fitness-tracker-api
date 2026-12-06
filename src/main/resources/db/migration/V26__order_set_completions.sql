-- Completion times can tie (for example, imported completed sessions). Keep a
-- stable acceptance order so live evaluation and replay use the same ordering.
CREATE SEQUENCE session_set_completion_order_seq;

ALTER TABLE session_sets ADD COLUMN completion_order BIGINT;

WITH ordered_sets AS MATERIALIZED (
    SELECT id, nextval('session_set_completion_order_seq') AS completion_order
    FROM (
        SELECT id
        FROM session_sets
        WHERE completed = true
        ORDER BY completed_at, created_at, id
    ) existing_sets
)
UPDATE session_sets ss
SET completion_order = ordered_sets.completion_order
FROM ordered_sets
WHERE ss.id = ordered_sets.id;

CREATE UNIQUE INDEX idx_session_sets_completion_order ON session_sets (completion_order);

CREATE FUNCTION assign_session_set_completion_order() RETURNS trigger AS $$
BEGIN
    IF NEW.completed AND (TG_OP = 'INSERT' OR NOT OLD.completed) THEN
        NEW.completion_order := nextval('session_set_completion_order_seq');
    ELSIF NOT NEW.completed THEN
        NEW.completion_order := NULL;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_session_set_completion_order
    BEFORE INSERT OR UPDATE OF completed ON session_sets
    FOR EACH ROW EXECUTE FUNCTION assign_session_set_completion_order();
