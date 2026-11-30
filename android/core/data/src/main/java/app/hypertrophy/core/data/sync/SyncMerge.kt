package app.hypertrophy.core.data.sync

import app.hypertrophy.core.data.local.ChallengeProgressEntity
import app.hypertrophy.core.data.local.HealthSummaryEntity
import app.hypertrophy.core.data.local.WorkoutSessionEntity

data class RemoteSyncSnapshot(
    val sessions: List<WorkoutSessionEntity> = emptyList(),
    val challengeProgress: List<ChallengeProgressEntity> = emptyList(),
    val healthSummaries: List<HealthSummaryEntity> = emptyList(),
    val pulledAt: Long = 0L,
)

/**
 * Pure newer-wins merge. Local rows always win ties so an unsynced local write
 * is never replaced by a stale server row, and no row is duplicated by id.
 */
object SyncMerge {
    fun sessions(
        local: List<WorkoutSessionEntity>,
        remote: List<WorkoutSessionEntity>,
    ): List<WorkoutSessionEntity> = merge(
        local = local,
        remote = remote,
        keyOf = { it.id },
        timestampOf = { it.createdAt },
    )

    fun challengeProgress(
        local: List<ChallengeProgressEntity>,
        remote: List<ChallengeProgressEntity>,
    ): List<ChallengeProgressEntity> = merge(
        local = local,
        remote = remote,
        keyOf = { it.challengeId to it.userId },
        timestampOf = { it.updatedAt },
    )

    fun healthSummaries(
        local: List<HealthSummaryEntity>,
        remote: List<HealthSummaryEntity>,
    ): List<HealthSummaryEntity> = merge(
        local = local,
        remote = remote,
        keyOf = { it.userId to it.dayEpoch },
        timestampOf = { it.updatedAt },
    )

    private fun <K, T> merge(
        local: List<T>,
        remote: List<T>,
        keyOf: (T) -> K,
        timestampOf: (T) -> Long,
    ): List<T> {
        val merged = LinkedHashMap<K, T>()
        local.forEach { merged[keyOf(it)] = it }
        remote.forEach { incoming ->
            val key = keyOf(incoming)
            val current = merged[key]
            if (current == null || timestampOf(incoming) > timestampOf(current)) {
                merged[key] = incoming
            }
        }
        return merged.values.toList()
    }
}
