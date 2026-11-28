package app.hypertrophy.feature.coach.recap

import app.hypertrophy.core.kinematics.FormFault

/**
 * Versioned on-device encoding for recap history.
 *
 * Fields are escaped so user-editable exercise names containing separators can
 * never corrupt the snapshot. Legacy eight-field rows still decode with the
 * original defaults.
 */
object SessionHistoryCodec {
    private const val VERSION_PREFIX = "v2|"
    private const val FIELD_SEPARATOR = "|"
    private const val PART_SEPARATOR = ":"
    private const val BASE_FIELD_COUNT = 12

    fun encode(metrics: SessionMetrics): String {
        val details = metrics.exerciseDetails.map { detail ->
            listOf(
                detail.exerciseId,
                detail.name,
                detail.sets.toString(),
                detail.reps.toString(),
                detail.avgRomPercent.toString(),
                detail.topWeightKg.toString(),
            ).joinToString(PART_SEPARATOR, transform = ::escape)
        }
        val faults = metrics.recurringFaults.entries
            .sortedBy { it.key.name }
            .map { "${it.key.name}$PART_SEPARATOR${it.value}" }

        val base = listOf(
            metrics.exerciseName,
            metrics.sets.toString(),
            metrics.reps.toString(),
            metrics.avgRomPercent.toString(),
            metrics.tempoConsistencyPercent.toString(),
            metrics.formScore.toString(),
            metrics.topWeightKg.toString(),
            metrics.estimated1RmKg.toString(),
            metrics.targetRomPercent.toString(),
            metrics.tempoTargetLabel,
            details.size.toString(),
            faults.size.toString(),
        ).map(::escape)

        return VERSION_PREFIX + (base + details + faults).joinToString(FIELD_SEPARATOR)
    }

    fun decode(raw: String?): SessionMetrics? {
        if (raw.isNullOrBlank()) return null
        if (!raw.startsWith(VERSION_PREFIX)) return decodeLegacy(raw)

        val parts = raw.removePrefix(VERSION_PREFIX).split(FIELD_SEPARATOR)
        if (parts.size < BASE_FIELD_COUNT) return null

        return runCatching {
            val detailCount = parts[10].toInt()
            val faultCount = parts[11].toInt()
            val detailStart = BASE_FIELD_COUNT
            val faultStart = detailStart + detailCount
            if (detailCount < 0 || faultCount < 0 || parts.size < faultStart + faultCount) {
                return null
            }

            val details = (0 until detailCount).mapNotNull { index ->
                val values = parts[detailStart + index].split(PART_SEPARATOR)
                if (values.size != 6) return@mapNotNull null
                ExerciseDetail(
                    exerciseId = unescape(values[0]),
                    name = unescape(values[1]),
                    sets = values[2].toInt(),
                    reps = values[3].toInt(),
                    avgRomPercent = values[4].toFloat(),
                    topWeightKg = values[5].toDouble(),
                )
            }

            val faults = (0 until faultCount).mapNotNull { index ->
                val values = parts[faultStart + index].split(PART_SEPARATOR)
                if (values.size != 2) return@mapNotNull null
                runCatching { FormFault.valueOf(values[0]) to values[1].toInt() }.getOrNull()
            }.toMap()

            SessionMetrics(
                exerciseName = unescape(parts[0]),
                sets = parts[1].toInt(),
                reps = parts[2].toInt(),
                avgRomPercent = parts[3].toFloat(),
                tempoConsistencyPercent = parts[4].toFloat(),
                formScore = parts[5].toInt(),
                topWeightKg = parts[6].toDouble(),
                estimated1RmKg = parts[7].toDouble(),
                targetRomPercent = parts[8].toFloat(),
                tempoTargetLabel = unescape(parts[9]),
                exerciseDetails = details,
                recurringFaults = faults,
            )
        }.getOrNull()
    }

    private fun decodeLegacy(raw: String): SessionMetrics? {
        val parts = raw.split(FIELD_SEPARATOR)
        if (parts.size != 8) return null
        return runCatching {
            SessionMetrics(
                exerciseName = unescape(parts[0]),
                sets = parts[1].toInt(),
                reps = parts[2].toInt(),
                avgRomPercent = parts[3].toFloat(),
                tempoConsistencyPercent = parts[4].toFloat(),
                formScore = parts[5].toInt(),
                topWeightKg = parts[6].toDouble(),
                estimated1RmKg = parts[7].toDouble(),
            )
        }.getOrNull()
    }

    private fun escape(value: String): String = value
        .replace("%", "%25")
        .replace(FIELD_SEPARATOR, "%7C")
        .replace(PART_SEPARATOR, "%3A")
        .replace(",", "%2C")

    private fun unescape(value: String): String = value
        .replace("%2C", ",")
        .replace("%3A", PART_SEPARATOR)
        .replace("%7C", FIELD_SEPARATOR)
        .replace("%25", "%")
}
