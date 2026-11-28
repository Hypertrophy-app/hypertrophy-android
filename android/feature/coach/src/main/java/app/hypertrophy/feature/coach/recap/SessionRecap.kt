package app.hypertrophy.feature.coach.recap

import app.hypertrophy.core.kinematics.FormFault
import app.hypertrophy.core.kinematics.TempoSnapshot
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Compact per-exercise snapshot kept on device for the next recap. */
data class ExerciseDetail(
    val exerciseId: String,
    val name: String,
    val sets: Int,
    val reps: Int,
    val avgRomPercent: Float,
    val topWeightKg: Double,
)

/** Aggregate metrics for one finished coach session. */
data class SessionMetrics(
    val exerciseName: String,
    val sets: Int,
    val reps: Int,
    val avgRomPercent: Float,
    val tempoConsistencyPercent: Float,
    val formScore: Int,
    val topWeightKg: Double,
    val estimated1RmKg: Double,
    val exerciseDetails: List<ExerciseDetail> = emptyList(),
    val recurringFaults: Map<FormFault, Int> = emptyMap(),
    val targetRomPercent: Float = 100f,
    val tempoTargetLabel: String = "3-1-1",
)

data class SessionRecap(
    val headline: String,
    val body: String,
    val shareText: String,
    val formScore: Int,
    val romPercent: Float,
    val newPr: Boolean,
    val insights: List<String> = emptyList(),
)

/** Everything the on-device rule engine needs for one recap. */
data class SessionRecapInput(
    val current: SessionMetrics,
    val previous: SessionMetrics?,
    val isNewPr: Boolean,
)

/**
 * Deterministic natural-language recap. No network call and no generative
 * model: the same metrics always produce the same summary, which keeps the
 * post-workout review instant, reproducible, and offline.
 */
object SessionRecapGenerator {
    /**
     * A finished quick workout with no logged sets. It still ends the session
     * and gives the user a way out, but nothing is persisted or reported as a
     * personal record.
     */
    fun empty(exerciseName: String): SessionRecap = SessionRecap(
        headline = "$exerciseName: session ended",
        body = "No sets were logged, so nothing was saved. " +
            "Start again whenever you are ready.",
        shareText = "HYPERTROPHY | $exerciseName | Quick workout ended with no sets.",
        formScore = 0,
        romPercent = 0f,
        newPr = false,
    )

    fun generate(
        current: SessionMetrics,
        previous: SessionMetrics?,
        isNewPr: Boolean,
    ): SessionRecap = generate(SessionRecapInput(current, previous, isNewPr))

    fun generate(input: SessionRecapInput): SessionRecap {
        val current = input.current
        val previous = input.previous
        val rom = current.avgRomPercent.coerceIn(0f, 100f)
        val form = current.formScore.coerceIn(0, 100)
        val tempo = current.tempoConsistencyPercent.coerceIn(0f, 100f)

        val headline = buildString {
            append(current.exerciseName)
            append(": ")
            append(current.reps)
            append(" reps at ")
            append(kg(current.topWeightKg))
            append(" kg")
        }

        val romLine = deltaLine("ROM", rom, previous?.avgRomPercent, "%")
        val tempoLine = deltaLine(
            "Tempo consistency",
            tempo,
            previous?.tempoConsistencyPercent,
            "%",
        )
        val formLine = deltaLine(
            "Form score",
            form.toFloat(),
            previous?.formScore?.toFloat(),
            "",
        )

        val prLine = if (input.isNewPr) {
            "New personal record at ${kg(current.topWeightKg)} kg."
        } else {
            val previousBest = previous?.topWeightKg
            if (previousBest == null) {
                "First logged session, baseline saved."
            } else {
                val gap = (previousBest - current.topWeightKg).coerceAtLeast(0.0)
                "Top set ${kg(current.topWeightKg)} kg, ${kg(gap)} kg under your prior best."
            }
        }

        val insights = coachingInsights(input)
        val insightText = if (insights.isEmpty()) "" else " " + insights.joinToString(" ")
        val body = "${current.sets} sets, ${current.reps} reps. " +
            "$romLine $tempoLine $formLine $prLine$insightText"

        val prTag = if (input.isNewPr) " | New PR" else ""
        val shareText = "HYPERTROPHY | $headline | ROM ${rom.roundToInt()}% | " +
            "Form $form | Tempo ${tempo.roundToInt()}%$prTag"

        return SessionRecap(
            headline = headline,
            body = body,
            shareText = shareText,
            formScore = form,
            romPercent = rom,
            newPr = input.isNewPr,
            insights = insights,
        )
    }

    /**
     * Percentage agreement with the prescription. Exact target reps score 100;
     * large phase deviations pull the score toward zero.
     */
    fun tempoConsistency(
        tempos: List<TempoSnapshot>,
        targetEccentricMs: Long = 3_000L,
        targetPauseMs: Long = 1_000L,
        targetConcentricMs: Long = 1_000L,
    ): Float {
        if (tempos.isEmpty()) return 0f

        var deviation = 0.0
        for (tempo in tempos) {
            deviation += deviationRatio(tempo.eccentricMs, targetEccentricMs)
            deviation += deviationRatio(tempo.pauseMs, targetPauseMs)
            deviation += deviationRatio(tempo.concentricMs, targetConcentricMs)
        }
        val average = deviation / (tempos.size * 3)
        return (100.0 - average * 100.0).coerceIn(0.0, 100.0).toFloat()
    }

    private fun coachingInsights(input: SessionRecapInput): List<String> {
        val insights = mutableListOf<String>()
        val current = input.current
        val previous = input.previous
        val details = current.exerciseDetails
        val previousDetails = previous?.exerciseDetails.orEmpty()

        if (details.isNotEmpty()) {
            val biggestLoadGain = details.mapNotNull { detail ->
                val prior = previousDetails.firstOrNull { it.exerciseId == detail.exerciseId }
                prior?.let { detail.topWeightKg - it.topWeightKg to detail }
            }.maxByOrNull { it.first }
            if (biggestLoadGain != null && biggestLoadGain.first >= 0.5) {
                insights += "${biggestLoadGain.second.name} top set up " +
                    "${kg(biggestLoadGain.first)} kg from last session."
            }

            val target = current.targetRomPercent.coerceIn(1f, 100f)
            val shallowest = details.minByOrNull { it.avgRomPercent }
            if (shallowest != null && shallowest.avgRomPercent < target - 5f) {
                insights += "${shallowest.name} ROM held at " +
                    "${shallowest.avgRomPercent.roundToInt()}%; " +
                    "chase the ${target.roundToInt()}% depth target next time."
            }

            if (previousDetails.isEmpty()) {
                insights += "${details.first().name} is now the saved baseline."
            }
        }

        if (previous != null) {
            val romDelta = current.avgRomPercent - previous.avgRomPercent
            when {
                romDelta >= 3f -> insights += "Depth is trending up across the session."
                romDelta <= -3f -> insights += "Depth slipped; rebuild range before adding load."
            }
            val tempoDelta = current.tempoConsistencyPercent - previous.tempoConsistencyPercent
            when {
                tempoDelta >= 3f -> insights += "Tempo control is improving."
                tempoDelta <= -3f -> insights += "Tempo drifted; keep the eccentric slow."
            }
        }

        val recurring = current.recurringFaults.maxByOrNull { it.value }
        if (recurring != null && recurring.value >= 2) {
            insights += "${faultAdvice(recurring.key)} " +
                "It showed up ${recurring.value} times."
        }

        if (current.tempoTargetLabel.isNotBlank() && current.tempoTargetLabel != "3-1-1") {
            insights += "Tempo was scored against ${current.tempoTargetLabel}."
        }

        return insights.distinct()
    }

    private fun faultAdvice(fault: FormFault): String = when (fault) {
        FormFault.KNEE_CAVE -> "Knees caved in. Drive them out over your toes."
        FormFault.TORSO_LEAN -> "Torso lean crept in. Brace and stay upright."
        FormFault.INSUFFICIENT_DEPTH -> "Several reps stopped short. Prioritise full depth."
        FormFault.BAR_PATH_ASYMMETRY -> "One side drifted. Keep the bar level."
        FormFault.HEEL_RISE -> "Heels lifted. Stay flat through the whole foot."
        FormFault.ELBOW_FLARE -> "Elbows flared out. Tuck them closer to your ribs."
        FormFault.SHOULDER_SHRUG -> "Shoulders climbed toward your ears. Pull them down."
        FormFault.WRIST_DEVIATION -> "Wrists bent out of line. Stack them over your elbows."
        FormFault.BACK_ROUNDED -> "Your back rounded. Hinge from the hips."
        FormFault.KNEE_BEND -> "Knees bent too deeply. Hold a softer knee bend."
        FormFault.ELBOW_DRIFT -> "Elbows drifted away from your sides."
    }

    private fun deviationRatio(actualMs: Long, targetMs: Long): Double {
        if (targetMs <= 0L) return 0.0
        return abs(actualMs - targetMs).toDouble() / targetMs.toDouble()
    }

    private fun deltaLine(
        label: String,
        current: Float,
        previous: Float?,
        suffix: String,
    ): String {
        val value = current.roundToInt()
        if (previous == null) {
            return "$label $value$suffix in this baseline session."
        }

        val delta = (current - previous).roundToInt()
        return when {
            delta > 0 -> "$label $value$suffix, up $delta from last session."
            delta < 0 -> "$label $value$suffix, down ${-delta} from last session."
            else -> "$label $value$suffix, matching last session."
        }
    }

    private fun kg(value: Double): String =
        if (value == value.toLong().toDouble()) {
            value.toLong().toString()
        } else {
            String.format(Locale.US, "%.1f", value)
        }
}
