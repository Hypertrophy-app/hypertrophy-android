package app.hypertrophy.feature.workout.engine

/** Lightweight exercise view model for substitution matching. */
data class ExerciseOption(
    val id: String,
    val name: String,
    val primaryMuscle: String,
    val kinematicProfileType: String,
    val equipment: String,
    val secondaryMuscles: List<String> = emptyList(),
)

enum class SubstitutionReason {
    NONE,
    SAME_MUSCLE_AND_KINEMATIC,
    SAME_MUSCLE,
    SAME_KINEMATIC,
    SECONDARY_MUSCLE,
    DIFFERENT_MOVEMENT,
}

data class RankedSubstitution(
    val option: ExerciseOption,
    val reason: SubstitutionReason,
    val score: Int,
)

/**
 * Ranked, fully local substitution choices. The caller presents the ranked list
 * to the athlete; picking one is the only thing that mutates a workout. This
 * keeps movement-pattern matching deterministic and avoids a silent swap.
 */
object EquipmentSubstitutionEngine {
    fun rankSubstitutes(
        target: ExerciseOption,
        candidates: List<ExerciseOption>,
        availableEquipment: Set<String>,
        limit: Int = 5,
    ): List<RankedSubstitution> = candidates.asSequence()
        .filter { it.id != target.id }
        .mapNotNull { option -> score(target, option, availableEquipment) }
        .sortedWith(compareByDescending<RankedSubstitution> { it.score }
            .thenBy { if (it.option.equipment in availableEquipment) 0 else 1 }
            .thenBy { it.option.name })
        .take(limit)
        .toList()

    /** Backwards-compatible helper used by history/tests that only need options. */
    fun findSubstitutes(
        target: ExerciseOption,
        candidates: List<ExerciseOption>,
        availableEquipment: Set<String>,
        limit: Int = 5,
    ): List<ExerciseOption> = rankSubstitutes(target, candidates, availableEquipment, limit)
        .map { it.option }

    private fun score(
        target: ExerciseOption,
        option: ExerciseOption,
        availableEquipment: Set<String>,
    ): RankedSubstitution? {
        val sameMuscle = option.primaryMuscle == target.primaryMuscle
        val sameKinematic = option.kinematicProfileType == target.kinematicProfileType
        val secondaryMatch = option.primaryMuscle in target.secondaryMuscles ||
            target.primaryMuscle in option.secondaryMuscles

        val reason = when {
            sameMuscle && sameKinematic -> SubstitutionReason.SAME_MUSCLE_AND_KINEMATIC
            sameMuscle -> SubstitutionReason.SAME_MUSCLE
            sameKinematic && secondaryMatch -> SubstitutionReason.SAME_KINEMATIC
            secondaryMatch -> SubstitutionReason.SECONDARY_MUSCLE
            sameKinematic -> SubstitutionReason.SAME_KINEMATIC
            else -> SubstitutionReason.DIFFERENT_MOVEMENT
        }
        if (reason == SubstitutionReason.DIFFERENT_MOVEMENT) return null

        var score = when (reason) {
            SubstitutionReason.SAME_MUSCLE_AND_KINEMATIC -> 400
            SubstitutionReason.SAME_MUSCLE -> 300
            SubstitutionReason.SAME_KINEMATIC -> 250
            SubstitutionReason.SECONDARY_MUSCLE -> 150
            else -> 0
        }
        if (option.equipment in availableEquipment) score += 100
        return RankedSubstitution(option = option, reason = reason, score = score)
    }
}
