UPDATE personal_records pr
SET achieved_at = COALESCE(ss.completed_at, ss.updated_at, ws.completed_at, ws.started_at)
FROM session_sets ss
JOIN session_exercises se ON ss.session_exercise_id = se.id
JOIN workout_sessions ws ON se.session_id = ws.id
WHERE pr.set_id = ss.id
    AND pr.achieved_at IS DISTINCT FROM COALESCE(ss.completed_at, ss.updated_at, ws.completed_at, ws.started_at);

UPDATE personal_record_history prh
SET achieved_at = COALESCE(ss.completed_at, ss.updated_at, ws.completed_at, ws.started_at)
FROM session_sets ss
JOIN session_exercises se ON ss.session_exercise_id = se.id
JOIN workout_sessions ws ON se.session_id = ws.id
WHERE prh.set_id = ss.id
    AND prh.achieved_at IS DISTINCT FROM COALESCE(ss.completed_at, ss.updated_at, ws.completed_at, ws.started_at);
