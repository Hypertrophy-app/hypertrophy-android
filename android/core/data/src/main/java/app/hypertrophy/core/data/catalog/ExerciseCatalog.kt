package app.hypertrophy.core.data.catalog

import app.hypertrophy.core.data.local.ExerciseEntity

/**
 * Offline bootstrap catalog. Mirrors the D1 seed so the exercise library and
 * substitution engine work before the first successful sync. Every row carries
 * actionable setup and execution cues; an empty instruction list is a data
 * error, not a valid catalog entry.
 */
object ExerciseCatalog {
    val exercises: List<ExerciseEntity> = listOf(
        ex(
            "ex_back_squat", "Back Squat", "quadriceps", "barbell", "SQUAT",
            listOf("glutes", "hamstrings", "core"), "intermediate",
            listOf("Brace core", "Sit back and down", "Drive through heels"),
        ),
        ex(
            "ex_front_squat", "Front Squat", "quadriceps", "barbell", "SQUAT",
            listOf("glutes", "core"), "advanced",
            listOf("Elbows high", "Upright torso", "Full depth"),
        ),
        ex(
            "ex_goblet_squat", "Goblet Squat", "quadriceps", "dumbbell", "SQUAT",
            listOf("glutes", "core"), "beginner",
            listOf("Hold weight at chest", "Sit between hips", "Knees track toes"),
        ),
        ex(
            "ex_leg_press", "Leg Press", "quadriceps", "machine", "SQUAT",
            listOf("glutes", "hamstrings"), "beginner",
            listOf("Feet shoulder width", "Control descent", "Do not lock knees"),
        ),
        ex(
            "ex_bulgarian_split_squat", "Bulgarian Split Squat", "quadriceps", "dumbbell", "SQUAT",
            listOf("glutes", "hamstrings"), "intermediate",
            listOf("Rear foot elevated", "Vertical shin", "Drive up"),
        ),
        ex(
            "ex_deadlift", "Conventional Deadlift", "hamstrings", "barbell", "HINGE",
            listOf("glutes", "lower_back", "traps"), "intermediate",
            listOf("Hinge at hips", "Bar close to shins", "Lock out hips"),
        ),
        ex(
            "ex_rdl", "Romanian Deadlift", "hamstrings", "barbell", "HINGE",
            listOf("glutes", "lower_back"), "intermediate",
            listOf("Soft knees", "Hinge until stretch", "Return with hips"),
        ),
        ex(
            "ex_hip_thrust", "Hip Thrust", "glutes", "barbell", "HINGE",
            listOf("hamstrings", "quadriceps"), "intermediate",
            listOf("Shoulders on bench", "Drive hips up", "Squeeze glutes"),
        ),
        ex(
            "ex_kettlebell_swing", "Kettlebell Swing", "glutes", "kettlebell", "HINGE",
            listOf("hamstrings", "core"), "beginner",
            listOf("Hike bell back", "Explosive hip snap", "Float to chest"),
        ),
        ex(
            "ex_good_morning", "Good Morning", "hamstrings", "barbell", "HINGE",
            listOf("glutes", "lower_back"), "advanced",
            listOf("Bar on traps", "Hinge forward", "Keep back neutral"),
        ),
        ex(
            "ex_bench_press", "Barbell Bench Press", "chest", "barbell", "HORIZONTAL_PUSH",
            listOf("triceps", "front_delts"), "intermediate",
            listOf("Retract scapulae", "Lower to chest", "Press up"),
        ),
        ex(
            "ex_dumbbell_bench", "Dumbbell Bench Press", "chest", "dumbbell", "HORIZONTAL_PUSH",
            listOf("triceps", "front_delts"), "beginner",
            listOf("Neutral wrists", "Full range", "Control descent"),
        ),
        ex(
            "ex_push_up", "Push-Up", "chest", "bodyweight", "HORIZONTAL_PUSH",
            listOf("triceps", "core"), "beginner",
            listOf("Plank position", "Elbows 45 deg", "Full lockout"),
        ),
        ex(
            "ex_incline_bench", "Incline Bench Press", "chest", "barbell", "HORIZONTAL_PUSH",
            listOf("triceps", "front_delts"), "intermediate",
            listOf("30-45 degree bench", "Lower to upper chest", "Press"),
        ),
        ex(
            "ex_dips", "Chest Dips", "chest", "bodyweight", "HORIZONTAL_PUSH",
            listOf("triceps", "front_delts"), "intermediate",
            listOf("Lean forward", "Lower until stretch", "Press up"),
        ),
        ex(
            "ex_overhead_press", "Overhead Press", "front_delts", "barbell", "VERTICAL_PUSH",
            listOf("triceps", "upper_chest"), "intermediate",
            listOf("Brace core", "Press overhead", "Lock out"),
        ),
        ex(
            "ex_dumbbell_shoulder_press", "Dumbbell Shoulder Press", "front_delts", "dumbbell", "VERTICAL_PUSH",
            listOf("triceps", "side_delts"), "beginner",
            listOf("Seated or standing", "Press up", "Control down"),
        ),
        ex(
            "ex_lateral_raise", "Lateral Raise", "side_delts", "dumbbell", "ISOLATION",
            emptyList(), "beginner",
            listOf("Slight elbow bend", "Raise to shoulder", "Lower slowly"),
        ),
        ex(
            "ex_pike_push_up", "Pike Push-Up", "front_delts", "bodyweight", "VERTICAL_PUSH",
            listOf("triceps"), "intermediate",
            listOf("Hips high", "Head toward floor", "Press up"),
        ),
        ex(
            "ex_handstand_push_up", "Handstand Push-Up", "front_delts", "bodyweight", "VERTICAL_PUSH",
            listOf("triceps", "core"), "advanced",
            listOf("Kick to wall", "Lower head", "Press"),
        ),
        ex(
            "ex_pull_up", "Pull-Up", "lats", "bodyweight", "PULL",
            listOf("biceps", "rear_delts"), "intermediate",
            listOf("Dead hang", "Pull chest to bar", "Lower controlled"),
        ),
        ex(
            "ex_chin_up", "Chin-Up", "lats", "bodyweight", "PULL",
            listOf("biceps"), "intermediate",
            listOf("Supinated grip", "Pull up", "Full hang"),
        ),
        ex(
            "ex_barbell_row", "Barbell Row", "lats", "barbell", "PULL",
            listOf("rhomboids", "biceps"), "intermediate",
            listOf("Hinge forward", "Pull to torso", "Squeeze back"),
        ),
        ex(
            "ex_dumbbell_row", "Dumbbell Row", "lats", "dumbbell", "PULL",
            listOf("rhomboids", "biceps"), "beginner",
            listOf("Support on bench", "Pull elbow back", "Lower"),
        ),
        ex(
            "ex_lat_pulldown", "Lat Pulldown", "lats", "machine", "PULL",
            listOf("biceps"), "beginner",
            listOf("Grip wide", "Pull to chest", "Control up"),
        ),
        ex(
            "ex_bicep_curl", "Bicep Curl", "biceps", "dumbbell", "ISOLATION",
            listOf("forearms"), "beginner",
            listOf("Elbows fixed", "Curl up", "Lower slowly"),
        ),
        ex(
            "ex_tricep_pushdown", "Tricep Pushdown", "triceps", "cable", "ISOLATION",
            emptyList(), "beginner",
            listOf("Elbows at sides", "Push down", "Squeeze triceps"),
        ),
        ex(
            "ex_face_pull", "Face Pull", "rear_delts", "cable", "PULL",
            listOf("rhomboids", "rotator_cuff"), "beginner",
            listOf("Pull to face", "External rotate", "Squeeze"),
        ),
        ex(
            "ex_plank", "Plank", "core", "bodyweight", "ISOLATION",
            listOf("shoulders"), "beginner",
            listOf("Straight line", "Brace core", "Breathe"),
        ),
        ex(
            "ex_hanging_leg_raise", "Hanging Leg Raise", "core", "bodyweight", "ISOLATION",
            listOf("hip_flexors"), "intermediate",
            listOf("Hang from bar", "Raise legs", "Control down"),
        ),
    )

    val muscleGroups: List<String> = exercises.map { it.primaryMuscle }.distinct().sorted()
    val equipmentTypes: List<String> = exercises.map { it.equipment }.distinct().sorted()

    private fun ex(
        id: String,
        name: String,
        primaryMuscle: String,
        equipment: String,
        kinematic: String,
        secondary: List<String>,
        difficulty: String,
        instructions: List<String>,
    ): ExerciseEntity = ExerciseEntity(
        id = id,
        name = name,
        primaryMuscle = primaryMuscle,
        secondaryMusclesJson = jsonList(secondary),
        equipment = equipment,
        difficulty = difficulty,
        instructionsJson = jsonList(instructions),
        glbAssetKey = "models/$id.glb",
        kinematicProfileType = kinematic,
        createdAt = 0L,
    )

    /** Deterministic JSON encoding keeps the catalog dependency-free and offline. */
    private fun jsonList(values: List<String>): String = values.joinToString(
        prefix = "[",
        postfix = "]",
        separator = ",",
    ) { value ->
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    }
}
