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

class MusicLibraryScanWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val library = LocalMusicLibrary(applicationContext)
        val audioPermission = if (android.os.Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_AUDIO else android.Manifest.permission.READ_EXTERNAL_STORAGE
        val treeUri = library.savedTreeUri() ?: return Result.success()
        val hasAudioPermission = androidx.core.content.ContextCompat.checkSelfPermission(applicationContext, audioPermission) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (hasAudioPermission) return try { library.scanMediaStore(); Result.success() } catch (_: Exception) { Result.retry() }
        val hasPersistedReadGrant = applicationContext.contentResolver.persistedUriPermissions.any {
            it.uri == treeUri && it.isReadPermission
        }
        if (!hasPersistedReadGrant) return Result.success()

        return try {
            library.scan(treeUri!!)
            Result.success()
        } catch (_: SecurityException) {
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

object MusicLibraryScanScheduler {
    private const val UNIQUE_WORK_NAME = "musica_periodic_unified_library_scan"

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
