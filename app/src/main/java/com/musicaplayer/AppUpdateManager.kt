package com.musicaplayer

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

private const val UPDATE_REPOSITORY = "candidohernandez148-spec/M-sica"
private const val UPDATE_API = "https://api.github.com/repos/$UPDATE_REPOSITORY/releases/latest"
private const val UPDATE_WORK_NAME = "musica_app_update_check"

private const val UPDATE_PERIODIC_NAME = "musica_periodic_app_update_check"

object AppUpdateScheduler {
    fun ensureScheduled(context: Context) {
        val manager = WorkManager.getInstance(context.applicationContext)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val periodic = PeriodicWorkRequestBuilder<AppUpdateWorker>(24, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        manager.enqueueUniquePeriodicWork(
            UPDATE_PERIODIC_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            periodic
        )
        val immediate = OneTimeWorkRequestBuilder<AppUpdateWorker>()
            .setConstraints(constraints)
            .build()
        manager.enqueueUniqueWork(
            UPDATE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            immediate
        )
    }

    suspend fun checkNow(context: Context): String {
        val manager = WorkManager.getInstance(context.applicationContext)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<AppUpdateWorker>()
            .setConstraints(constraints)
            .build()
        manager.enqueueUniqueWork(
            UPDATE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
        repeat(60) {
            kotlinx.coroutines.delay(1_000)
            if (AppUpdateInstaller.pendingFile(context) != null) {
                return "Hay una actualización lista para instalar."
            }
            val work = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                manager.getWorkInfosForUniqueWork(UPDATE_WORK_NAME).get().firstOrNull()
            }
            when (work?.state) {
                androidx.work.WorkInfo.State.SUCCEEDED -> return "Ya tienes la versión más reciente."
                androidx.work.WorkInfo.State.FAILED -> return "No se pudo comprobar la actualización. Inténtalo de nuevo."
                else -> Unit
            }
        }
        return "La comprobación tardó demasiado. Revisa tu conexión e inténtalo de nuevo."
    }
}

class AppUpdateWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val pending = AppUpdateInstaller.pendingFile(applicationContext)
            if (pending != null) return@withContext Result.success()

            val release = requestJson(UPDATE_API)
            if (release.optBoolean("draft", false) || release.optBoolean("prerelease", false)) {
                return@withContext Result.success()
            }
            val assets = release.optJSONArray("assets") ?: return@withContext Result.success()
            val apkAssets = (0 until assets.length()).mapNotNull { index ->
                assets.optJSONObject(index)?.let { asset ->
                    val name = asset.optString("name")
                    val url = asset.optString("browser_download_url")
                    if (name.endsWith(".apk", ignoreCase = true) && url.startsWith("https://")) {
                        Triple(name, url, asset.optLong("size", 0L))
                    } else null
                }
            }
            if (apkAssets.isEmpty()) return@withContext Result.success()

            val selected = apkAssets.firstOrNull {
                it.first.contains("universal", ignoreCase = true) ||
                    it.first.equals("musica.apk", ignoreCase = true)
            } ?: apkAssets.singleOrNull() ?: return@withContext Result.success()

            val updateDirectory = File(applicationContext.filesDir, "updates").apply { mkdirs() }
            val temporary = File(updateDirectory, "pending-update.apk.part")
            val finalFile = File(updateDirectory, "pending-update.apk")
            temporary.delete()
            download(selected.second, temporary, selected.third)
            if (!temporary.isFile || temporary.length() < 1024L) {
                temporary.delete()
                return@withContext Result.retry()
            }

            val archive = packageInfoFromArchive(temporary)
                ?: run { temporary.delete(); return@withContext Result.success() }
            if (archive.packageName != applicationContext.packageName ||
                packageVersionCode(archive) <= installedVersionCode(applicationContext)
            ) {
                temporary.delete()
                return@withContext Result.success()
            }
            if (!hasSameSigningCertificate(applicationContext, archive)) {
                temporary.delete()
                return@withContext Result.success()
            }

            val assetDigest = releaseAssetDigest(release, selected.first)
            if (assetDigest != null && sha256(temporary) != assetDigest) {
                temporary.delete()
                return@withContext Result.retry()
            }
            if (finalFile.exists() && !finalFile.delete()) {
                temporary.delete()
                return@withContext Result.retry()
            }
            if (!temporary.renameTo(finalFile)) {
                temporary.delete()
                return@withContext Result.retry()
            }
            applicationContext.getSharedPreferences("app_update_state", Context.MODE_PRIVATE)
                .edit()
                .putString("pending_version_name", archive.versionName)
                .putLong("pending_version_code", packageVersionCode(archive))
                .putString("release_tag", release.optString("tag_name"))
                .apply()
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private fun requestJson(address: String): JSONObject {
        val connection = (URL(address).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "Musica-Android-Updater")
        }
        try {
            if (connection.responseCode !in 200..299) error("GitHub release request failed")
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    private fun download(address: String, destination: File, expectedSize: Long) {
        val connection = (URL(address).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 20_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "Musica-Android-Updater")
            setRequestProperty("Accept", "application/octet-stream")
        }
        try {
            if (connection.responseCode !in 200..299) error("APK download failed")
            val declaredLength = connection.contentLengthLong
            val maximum = 300L * 1024L * 1024L
            if (declaredLength > maximum || expectedSize > maximum) error("APK is too large")
            connection.inputStream.use { input ->
                destination.outputStream().buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > maximum) error("APK is too large")
                        output.write(buffer, 0, count)
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun releaseAssetDigest(release: JSONObject, assetName: String): String? {
        val assets = release.optJSONArray("assets") ?: return null
        for (index in 0 until assets.length()) {
            val asset = assets.optJSONObject(index) ?: continue
            if (asset.optString("name") == assetName) {
                val digest = asset.optString("digest").removePrefix("sha256:").lowercase()
                return digest.takeIf { it.matches(Regex("[0-9a-f]{64}")) }
            }
        }
        return null
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun packageInfoFromArchive(file: File): PackageInfo? {
        val flags = if (Build.VERSION.SDK_INT >= 28) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        return applicationContext.packageManager.getPackageArchiveInfo(file.absolutePath, flags)
    }

    private fun installedVersionCode(context: Context): Long =
        packageVersionCode(context.packageManager.getPackageInfo(context.packageName, 0))

    @Suppress("DEPRECATION")
    private fun packageVersionCode(info: PackageInfo): Long {
        return if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
    }

    @Suppress("DEPRECATION")
    private fun hasSameSigningCertificate(context: Context, archive: PackageInfo): Boolean {
        val manager = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val installed = manager.getPackageInfo(context.packageName, flags)
        val installedSigners = if (Build.VERSION.SDK_INT >= 28) {
            installed.signingInfo?.apkContentsSigners
        } else installed.signatures
        val archiveSigners = if (Build.VERSION.SDK_INT >= 28) {
            archive.signingInfo?.apkContentsSigners
        } else archive.signatures
        if (installedSigners.isNullOrEmpty() || archiveSigners.isNullOrEmpty()) return false
        return installedSigners.map { it.toCharsString() }.toSet() ==
            archiveSigners.map { it.toCharsString() }.toSet()
    }
}

object AppUpdateInstaller {
    fun pendingFile(context: Context): File? {
        val preferences = context.getSharedPreferences("app_update_state", Context.MODE_PRIVATE)
        val pendingVersion = preferences.getLong("pending_version_code", 0L)
        if (pendingVersion > 0L) {
            @Suppress("DEPRECATION")
            val installedInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            val installedVersion = if (Build.VERSION.SDK_INT >= 28) installedInfo.longVersionCode else installedInfo.versionCode.toLong()
            if (installedVersion >= pendingVersion) {
                File(context.filesDir, "updates/pending-update.apk").delete()
                preferences.edit().clear().apply()
                return null
            }
        }
        return File(context.filesDir, "updates/pending-update.apk")
            .takeIf { it.isFile && it.length() > 0L }
    }

    fun pendingVersionName(context: Context): String =
        context.getSharedPreferences("app_update_state", Context.MODE_PRIVATE)
            .getString("pending_version_name", "nueva versión") ?: "nueva versión"

    fun install(context: Context, file: File) {
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            val permissionIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(permissionIntent)
            return
        }
        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.updates",
            file
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
    }
}
