ALTER TABLE `workout_sessions` ADD `duration_seconds` integer DEFAULT 0 NOT NULL;
--> statement-breakpoint
UPDATE workout_sessions
SET duration_seconds = MAX(0, (ended_at - started_at) / 1000)
WHERE duration_seconds = 0;
--> statement-breakpoint
-- Align the seeded Face Pull id with the offline Android catalog. Existing
-- sessions that reference the old id keep their history; the canonical row is
-- added idempotently for new library queries.
INSERT INTO exercises (
  id, name, primary_muscle, secondary_muscles_json, equipment, difficulty,
  instructions_json, glb_asset_key, kinematic_profile_type, created_at
)
SELECT
  'ex_face_pull', name, primary_muscle, secondary_muscles_json, equipment,
  difficulty, instructions_json, glb_asset_key, kinematic_profile_type, created_at
FROM exercises
WHERE id = 'ex_lateral_pulldown'
  AND NOT EXISTS (SELECT 1 FROM exercises WHERE id = 'ex_face_pull');
