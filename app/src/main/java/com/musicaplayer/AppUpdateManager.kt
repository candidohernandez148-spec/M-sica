package com.musicaplayer

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.FileProvider
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.await
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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

private const val STATE_PREFS = "app_update_state"

private const val CACHE_PREFS = "app_update_cache"

private const val KEY_MANUAL = "manual"
private const val KEY_STATUS = "status"

private const val STATUS_DOWNLOADED = "downloaded"
private const val STATUS_UP_TO_DATE = "up_to_date"
private const val STATUS_NO_APK = "no_apk"
private const val STATUS_NO_RELEASE = "no_release"
private const val STATUS_TOO_LARGE = "too_large"
private const val STATUS_BAD_PACKAGE = "bad_package"
private const val STATUS_BAD_SIGNATURE = "bad_signature"
private const val STATUS_RATE_LIMITED = "rate_limited"
private const val STATUS_NO_SPACE = "no_space"
private const val STATUS_ERROR = "error"

private const val CACHE_ETAG = "release_etag"
private const val CACHE_EVAL_KEY = "eval_asset_key"
private const val CACHE_EVAL_STATUS = "eval_status"
private const val CACHE_EVAL_INSTALLED = "eval_installed_code"
private const val CACHE_DOWNLOADED_KEY = "downloaded_asset_key"
private const val CACHE_DOWNLOADED_CODE = "downloaded_version_code"

private const val MAX_APK_BYTES = 300L * 1024L * 1024L
private const val READY_MESSAGE = "Hay una actualización lista para instalar."

@Suppress("DEPRECATION")
private fun packageVersionCode(info: PackageInfo): Long =
    if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()

private fun installedVersionCode(context: Context): Long =
    packageVersionCode(context.packageManager.getPackageInfo(context.packageName, 0))

private fun messageForStatus(status: String?): String = when (status) {
    STATUS_DOWNLOADED -> READY_MESSAGE
    STATUS_UP_TO_DATE -> "Ya tienes la versión más reciente."
    STATUS_NO_APK -> "La versión publicada no incluye un APK compatible."
    STATUS_NO_RELEASE -> "Todavía no hay una versión publicada para Música."
    STATUS_TOO_LARGE -> "El APK publicado supera el tamaño máximo permitido para la descarga."
    STATUS_BAD_PACKAGE -> "El archivo publicado no corresponde a esta aplicación."
    STATUS_BAD_SIGNATURE ->
        "La versión publicada está firmada con otra llave y Android no la instalaría sobre esta. Instala el APK manualmente."
    STATUS_RATE_LIMITED -> "GitHub limitó temporalmente las consultas. Inténtalo de nuevo en unos minutos."
    STATUS_NO_SPACE -> "No hay espacio suficiente en el teléfono para descargar la actualización."
    else -> "No se pudo comprobar la actualización. Revisa tu conexión e inténtalo de nuevo."
}

object AppUpdateScheduler {
    private fun connectedConstraints() = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun ensureScheduled(context: Context) {
        val manager = WorkManager.getInstance(context.applicationContext)
        val periodic = PeriodicWorkRequestBuilder<AppUpdateWorker>(24, TimeUnit.HOURS)
            .setConstraints(connectedConstraints())
            .build()
        manager.enqueueUniquePeriodicWork(
            UPDATE_PERIODIC_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            periodic
        )
        val immediate = OneTimeWorkRequestBuilder<AppUpdateWorker>()
            .setConstraints(connectedConstraints())
            .build()
        manager.enqueueUniqueWork(
            UPDATE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            immediate
        )
    }

    
    suspend fun checkNow(context: Context): String {
        if (AppUpdateInstaller.pendingFile(context) != null) return READY_MESSAGE

        val manager = WorkManager.getInstance(context.applicationContext)
        val request = OneTimeWorkRequestBuilder<AppUpdateWorker>()
            .setConstraints(connectedConstraints())
            .setInputData(workDataOf(KEY_MANUAL to true))
            .build()
        manager.enqueueUniqueWork(UPDATE_WORK_NAME, ExistingWorkPolicy.KEEP, request).await()

        val states = manager.getWorkInfosForUniqueWorkFlow(UPDATE_WORK_NAME)

        val started = withTimeoutOrNull(15_000L) {
            states.first { list ->
                val state = list.firstOrNull()?.state
                state != null && state != WorkInfo.State.ENQUEUED && state != WorkInfo.State.BLOCKED
            }
        }
        if (started == null) {
            return "Sin conexión a internet. La comprobación se hará sola cuando vuelvas a tener red."
        }

        val finished = withTimeoutOrNull(10 * 60_000L) {
            states.first { list -> list.firstOrNull()?.state?.isFinished == true }
        }?.firstOrNull()
            ?: return "La descarga está tardando mucho. Se completará en segundo plano y te avisaremos."

        if (AppUpdateInstaller.pendingFile(context) != null) return READY_MESSAGE
        return when (finished.state) {
            WorkInfo.State.CANCELLED -> "La comprobación fue cancelada. Inténtalo de nuevo."
            else -> messageForStatus(finished.outputData.getString(KEY_STATUS))
        }
    }
}

private sealed interface ReleaseResponse {
    class Ok(val json: JSONObject, val etag: String?) : ReleaseResponse
    object NotModified : ReleaseResponse
    object NotFound : ReleaseResponse
    object RateLimited : ReleaseResponse
}

private class ReleaseApk(val name: String, val url: String, val size: Long, val key: String)

class AppUpdateWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    private var foregroundAvailable = true
    private val notifications by lazy { UpdateNotificationManager(applicationContext) }
    private val cache get() = applicationContext.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
    private val isManual get() = inputData.getBoolean(KEY_MANUAL, false)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            checkForUpdate()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            transientFailure()
        } finally {
            notifications.cancelProgress()
        }
    }

    private fun done(status: String): Result = Result.success(workDataOf(KEY_STATUS to status))

    
    private fun transientFailure(): Result =
        if (isManual) Result.failure(workDataOf(KEY_STATUS to STATUS_ERROR)) else Result.retry()

    private fun rememberEvaluation(assetKey: String, status: String, installedCode: Long) {
        cache.edit()
            .putString(CACHE_EVAL_KEY, assetKey)
            .putString(CACHE_EVAL_STATUS, status)
            .putLong(CACHE_EVAL_INSTALLED, installedCode)
            .apply()
    }

    private fun finishWithoutUpdate(status: String, etag: String?): Result {
        if (status == STATUS_UP_TO_DATE && etag != null) {
            cache.edit().putString(CACHE_ETAG, etag).apply()
        }
        return done(status)
    }

    private suspend fun checkForUpdate(): Result {
        if (AppUpdateInstaller.pendingFile(applicationContext) != null) return done(STATUS_DOWNLOADED)

        val installedCode = installedVersionCode(applicationContext)
        val response = fetchLatestRelease(useEtag = !isManual)
        val ok = when (response) {
            is ReleaseResponse.Ok -> response
            ReleaseResponse.NotModified -> return done(STATUS_UP_TO_DATE)
            ReleaseResponse.NotFound -> return done(STATUS_NO_RELEASE)
            ReleaseResponse.RateLimited -> return done(STATUS_RATE_LIMITED)
        }
        val release = ok.json
        val etag = ok.etag

        if (release.optBoolean("draft", false) || release.optBoolean("prerelease", false)) {
            return finishWithoutUpdate(STATUS_UP_TO_DATE, etag)
        }

        val assets = release.optJSONArray("assets")
        val apkAssets = if (assets == null) emptyList() else (0 until assets.length()).mapNotNull { index ->
            assets.optJSONObject(index)?.let { asset ->
                val name = asset.optString("name")
                val url = asset.optString("browser_download_url")
                if (name.endsWith(".apk", ignoreCase = true) && url.startsWith("https://")) {
                    val size = asset.optLong("size", 0L)
                    
                    val key = "${asset.optLong("id")}:$size:${asset.optString("updated_at")}"
                    ReleaseApk(name, url, size, key)
                } else null
            }
        }
        val selected = apkAssets.firstOrNull {
            it.name.contains("universal", ignoreCase = true) ||
                it.name.equals("musica.apk", ignoreCase = true)
        } ?: apkAssets.singleOrNull()
            ?: return finishWithoutUpdate(STATUS_NO_APK, etag)

        
        
        val savedEvalKey = cache.getString(CACHE_EVAL_KEY, null)
        if (savedEvalKey == selected.key && cache.getLong(CACHE_EVAL_INSTALLED, -1L) == installedCode) {
            return done(cache.getString(CACHE_EVAL_STATUS, STATUS_UP_TO_DATE) ?: STATUS_UP_TO_DATE)
        }
        if (cache.getString(CACHE_DOWNLOADED_KEY, null) == selected.key &&
            installedCode >= cache.getLong(CACHE_DOWNLOADED_CODE, Long.MAX_VALUE)
        ) {
            return finishWithoutUpdate(STATUS_UP_TO_DATE, etag)
        }

        if (selected.size > MAX_APK_BYTES) return done(STATUS_TOO_LARGE)

        val updateDirectory = File(applicationContext.filesDir, "updates").apply { mkdirs() }
        if (selected.size > 0L && updateDirectory.usableSpace < selected.size + 32L * 1024L * 1024L) {
            return done(STATUS_NO_SPACE)
        }
        val temporary = File(updateDirectory, "pending-update.apk.part")
        val finalFile = File(updateDirectory, "pending-update.apk")
        temporary.delete()

        try {
            download(selected.url, temporary, selected.size, selected.name)
            if (!temporary.isFile || temporary.length() < 1024L ||
                (selected.size > 0L && temporary.length() != selected.size)
            ) {
                
                return transientFailure()
            }

            val archive = applicationContext.packageManager
                .getPackageArchiveInfo(temporary.absolutePath, 0)
            if (archive == null || archive.packageName != applicationContext.packageName) {
                rememberEvaluation(selected.key, STATUS_BAD_PACKAGE, installedCode)
                return done(STATUS_BAD_PACKAGE)
            }
            val archiveCode = packageVersionCode(archive)
            if (archiveCode <= installedCode) {
                rememberEvaluation(selected.key, STATUS_UP_TO_DATE, installedCode)
                return finishWithoutUpdate(STATUS_UP_TO_DATE, etag)
            }
            if (!hasSameSigningCertificate(temporary)) {
                rememberEvaluation(selected.key, STATUS_BAD_SIGNATURE, installedCode)
                return done(STATUS_BAD_SIGNATURE)
            }

            val assetDigest = releaseAssetDigest(release, selected.name)
            if (assetDigest != null && sha256(temporary) != assetDigest) {
                return transientFailure()
            }
            if (finalFile.exists() && !finalFile.delete()) return transientFailure()
            if (!temporary.renameTo(finalFile)) return transientFailure()

            val versionLabel = archive.versionName
                ?: release.optString("tag_name").takeIf { it.isNotBlank() }
                ?: "nueva versión"
            applicationContext.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString("pending_version_name", versionLabel)
                .putLong("pending_version_code", archiveCode)
                .putString("release_tag", release.optString("tag_name"))
                .apply()
            cache.edit()
                .remove(CACHE_ETAG)
                .putString(CACHE_DOWNLOADED_KEY, selected.key)
                .putLong(CACHE_DOWNLOADED_CODE, archiveCode)
                .apply()
            notifications.showReady(versionLabel)
            return done(STATUS_DOWNLOADED)
        } finally {
            temporary.delete() 
        }
    }

    private fun fetchLatestRelease(useEtag: Boolean): ReleaseResponse {
        val connection = (URL(UPDATE_API).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "Musica-Android-Updater")
            
            if (useEtag) cache.getString(CACHE_ETAG, null)?.let { setRequestProperty("If-None-Match", it) }
        }
        try {
            return when (val code = connection.responseCode) {
                200 -> ReleaseResponse.Ok(
                    JSONObject(connection.inputStream.bufferedReader().use { it.readText() }),
                    connection.getHeaderField("ETag")
                )
                304 -> ReleaseResponse.NotModified
                403, 429 -> ReleaseResponse.RateLimited
                404 -> ReleaseResponse.NotFound
                else -> error("GitHub release request failed: HTTP $code")
            }
        } finally {
            connection.disconnect()
        }
    }

    
    
    
    private suspend fun showProgress(name: String, received: Long, total: Long, complete: Boolean = false) {
        val info = notifications.progressInfo(name, received, total, complete)
        if (foregroundAvailable) {
            try {
                setForeground(info)
                return
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                foregroundAvailable = false
            }
        }
        notifications.notifyProgress(info)
    }

    private suspend fun download(address: String, destination: File, expectedSize: Long, archiveName: String) {
        var lastPercent = -1
        var lastUpdateAt = 0L
        showProgress(archiveName, 0L, expectedSize)
        val connection = (URL(address).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 20_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "Musica-Android-Updater")
            setRequestProperty("Accept", "application/octet-stream")
            
            setRequestProperty("Accept-Encoding", "identity")
        }
        try {
            if (connection.responseCode !in 200..299) error("APK download failed")
            val declaredLength = connection.contentLengthLong
            val totalExpected = declaredLength.takeIf { it > 0L } ?: expectedSize
            if (declaredLength > MAX_APK_BYTES || expectedSize > MAX_APK_BYTES) error("APK is too large")
            connection.inputStream.use { input ->
                destination.outputStream().buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        if (isStopped) throw CancellationException("Update download cancelled")
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_APK_BYTES) error("APK is too large")
                        output.write(buffer, 0, count)
                        val percent = if (totalExpected > 0L) ((total * 100L) / totalExpected).toInt().coerceIn(0, 99) else -1
                        val now = SystemClock.elapsedRealtime()
                        if (percent != lastPercent || now - lastUpdateAt >= 750L) {
                            showProgress(archiveName, total, totalExpected)
                            lastPercent = percent
                            lastUpdateAt = now
                        }
                    }
                    output.flush()
                    showProgress(archiveName, total, totalExpected, complete = true)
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

    @Suppress("DEPRECATION")
    private fun archiveSigners(file: File): Set<String> {
        val manager = applicationContext.packageManager
        if (Build.VERSION.SDK_INT >= 28) {
            val signers = manager
                .getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
                ?.signingInfo?.apkContentsSigners
            if (!signers.isNullOrEmpty()) return signers.map { it.toCharsString() }.toSet()
        }
        
        return manager.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNATURES)
            ?.signatures?.map { it.toCharsString() }?.toSet().orEmpty()
    }

    @Suppress("DEPRECATION")
    private fun installedSigners(): Set<String> {
        val manager = applicationContext.packageManager
        val name = applicationContext.packageName
        if (Build.VERSION.SDK_INT >= 28) {
            val signers = manager.getPackageInfo(name, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners
            if (!signers.isNullOrEmpty()) return signers.map { it.toCharsString() }.toSet()
        }
        return manager.getPackageInfo(name, PackageManager.GET_SIGNATURES)
            .signatures?.map { it.toCharsString() }?.toSet().orEmpty()
    }

    private fun hasSameSigningCertificate(archive: File): Boolean {
        val installed = installedSigners()
        val candidate = archiveSigners(archive)
        return installed.isNotEmpty() && candidate.isNotEmpty() && installed == candidate
    }
}

object AppUpdateInstaller {
    fun pendingFile(context: Context): File? {
        val preferences = context.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
        val pendingVersion = preferences.getLong("pending_version_code", 0L)
        if (pendingVersion > 0L && installedVersionCode(context) >= pendingVersion) {
            File(context.filesDir, "updates/pending-update.apk").delete()
            preferences.edit().clear().apply()
            return null
        }
        return File(context.filesDir, "updates/pending-update.apk")
            .takeIf { it.isFile && it.length() > 0L }
    }

    fun pendingVersionName(context: Context): String =
        context.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
            .getString("pending_version_name", "nueva versión") ?: "nueva versión"

    fun install(context: Context, file: File) {
        if (!file.isFile) {
            
            context.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE).edit().clear().apply()
            return
        }
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            val permissionIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(permissionIntent)
            } catch (_: ActivityNotFoundException) {
            }
            return
        }
        val apkUri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        }.getOrNull() ?: return
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(installIntent)
        } catch (_: ActivityNotFoundException) {
        }
    }
}

private class UpdateNotificationManager(private val context: Context) {
    private val notificationManager = context.getSystemService(NotificationManager::class.java)

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notificationManager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Actualizaciones de Música", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Progreso de las actualizaciones de Música"
                    setShowBadge(false)
                }
            )
            notificationManager.createNotificationChannel(
                NotificationChannel(READY_CHANNEL_ID, "Actualizaciones listas", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Avisos cuando una actualización está lista para instalar"
                }
            )
        }
    }

    fun progressInfo(name: String, received: Long, total: Long, complete: Boolean = false): ForegroundInfo {
        val percent = if (total > 0L) (received * 100L / total).toInt().coerceIn(0, 100) else -1
        val text = if (total > 0L) percent.toString() + "% · " + formatBytes(received) + " de " + formatBytes(total) else formatBytes(received) + " descargados"
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(if (complete) "Verificando actualización" else "Descargando actualización de Música")
            .setContentText(if (complete) "Descarga terminada · Comprobando archivo" else name + " · " + text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(if (complete) "Descarga terminada. Música está verificando la firma y la integridad del APK." else name + " · " + text))
            .setProgress(100, if (percent >= 0) percent else 0, percent < 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        return ForegroundInfo(PROGRESS_NOTIFICATION_ID, notification, serviceType)
    }

    
    fun notifyProgress(info: ForegroundInfo) {
        runCatching { NotificationManagerCompat.from(context).notify(info.notificationId, info.notification) }
    }

    fun cancelProgress() {
        runCatching { notificationManager.cancel(PROGRESS_NOTIFICATION_ID) }
    }

    fun showReady(version: String) {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP) ?: return
        val pendingIntent = PendingIntent.getActivity(
            context, READY_REQUEST_CODE, launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, READY_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Actualización lista para instalar")
            .setContentText("Música " + version + " ya está descargada. Toca para instalar.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("La versión " + version + " de Música está lista. Toca esta notificación para abrir Música y continuar con la instalación."))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(READY_NOTIFICATION_ID, notification) }
    }

    private fun formatBytes(value: Long): String {
        val mb = value / (1024.0 * 1024.0)
        return if (mb >= 1.0) String.format(java.util.Locale.ROOT, "%.1f MB", mb) else (value / 1024L).coerceAtLeast(0L).toString() + " KB"
    }

    companion object {
        private const val CHANNEL_ID = "app_update_progress"
        private const val READY_CHANNEL_ID = "app_update_ready"
        private const val PROGRESS_NOTIFICATION_ID = 7401
        private const val READY_NOTIFICATION_ID = 7402
        private const val READY_REQUEST_CODE = 7403
    }
}