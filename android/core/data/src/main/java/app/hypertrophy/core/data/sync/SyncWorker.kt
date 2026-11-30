package app.hypertrophy.core.data.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.hypertrophy.core.data.network.AuthSessionStore
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val repository: SyncRepository,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        // Offline rows stay queued until a signed-in session supplies a token.
        // The local user id is always present, so the token is the real gate.
        val userId = AuthSessionStore.userId?.takeIf { it.isNotBlank() }
            ?: return Result.success()
        if (AuthSessionStore.currentToken().isNullOrBlank()) return Result.success()
        return runCatching {
            repository.syncPending(userId)
            // Push first so local writes are durable before the pull cursor
            // advances; both operations write to Room, never to UI state.
            repository.pullSnapshot(userId)
        }.fold(
            onSuccess = { Result.success() },
            onFailure = { Result.retry() },
        )
    }

    companion object {
        const val UNIQUE_WORK_NAME = "hypertrophy-sync"
    }
}
