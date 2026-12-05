-- Keep achievements focused on milestones and exercise-specific personal records.
DELETE FROM achievement_definitions
WHERE code IN (
    'PR_FIRST_MAX_WEIGHT',
    'PR_FIRST_MAX_1RM',
    'PR_FIRST_MAX_REPS',
    'PR_FIRST_MAX_DISTANCE',
    'PR_FIRST_MAX_DURATION'
);

ALTER TABLE achievement_definitions
    DROP COLUMN tier,
    DROP COLUMN icon_key;

ALTER TABLE user_achievements
    DROP COLUMN seen,
    DROP COLUMN seen_at;

DROP INDEX IF EXISTS idx_user_achievements_unseen;
DROP INDEX IF EXISTS idx_user_achievements_feed;
