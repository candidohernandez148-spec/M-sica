package com.musicaplayer

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.NetworkType
import androidx.work.Constraints
import java.util.concurrent.TimeUnit

/**
 * Incrementally checks the user's persisted SAF folder while the app is closed.
 * Existing tracks are skipped by LocalMusicLibrary.scan(); only new files are indexed.
 */
class MusicLibraryScanWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val library = LocalMusicLibrary(applicationContext)
        val treeUri = library.savedTreeUri() ?: return Result.success()
        val hasPersistedReadGrant = applicationContext.contentResolver.persistedUriPermissions.any {
            it.uri == treeUri && it.isReadPermission
        }
        if (!hasPersistedReadGrant) return Result.success()

        return try {
            library.scan(treeUri)
            Result.success()
        } catch (_: SecurityException) {
            // An unavailable storage location or revoked SAF grant should not create a retry loop.
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

object MusicLibraryScanScheduler {
    private const val UNIQUE_WORK_NAME = "mornye_periodic_selected_folder_scan"

    fun ensureScheduled(context: Context) {
        val request = PeriodicWorkRequestBuilder<MusicLibraryScanWorker>(
            12, TimeUnit.HOURS
        )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
                    .build()
            )
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }
}
