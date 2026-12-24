package com.luizk.navigator.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.luizk.navigator.BuildConfig
import com.luizk.navigator.core.update.Version
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

@Serializable
data class GhRelease(
    @SerialName("tag_name") val tagName: String,
    val name: String? = null,
    val body: String? = null,
    @SerialName("html_url") val htmlUrl: String,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("published_at") val publishedAt: String? = null,
    val assets: List<GhAsset> = emptyList(),
)

@Serializable
data class GhAsset(
    val name: String,
    val size: Long,
    @SerialName("browser_download_url") val downloadUrl: String,
    /** GitHub publica "sha256:<hex>" para cada asset. */
    val digest: String? = null,
)

data class AvailableUpdate(val version: Version, val release: GhRelease, val apk: GhAsset)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val update: AvailableUpdate) : UpdateState
    data class Downloading(val update: AvailableUpdate, val downloaded: Long) : UpdateState
    data class Installing(val update: AvailableUpdate) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/**
 * Actualizaciones desde los releases de GitHub (repo [BuildConfig.UPDATE_REPO]).
 * El release más reciente se compara con la versión instalada; el APK se descarga,
 * se verifica con el SHA-256 que publica GitHub y se instala con PackageInstaller.
 * Android exige que el APK nuevo esté firmado con la misma llave que el instalado.
 */
class UpdateRepository(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val installed: Version? = Version.parse(BuildConfig.VERSION_NAME)

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private var job: Job? = null

    fun check() {
        if (job?.isActive == true) return
        _state.value = UpdateState.Checking
        job = scope.launch {
            _state.value = try {
                val release = fetchLatest()
                val version = Version.parse(release.tagName)
                val apk = release.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
                when {
                    version == null || apk == null -> UpdateState.UpToDate
                    installed != null && version <= installed -> UpdateState.UpToDate
                    else -> UpdateState.Available(AvailableUpdate(version, release, apk))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                UpdateState.Failed("No se pudo consultar GitHub: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    fun downloadAndInstall(update: AvailableUpdate) {
        if (job?.isActive == true) return
        job = scope.launch {
            try {
                _state.value = UpdateState.Downloading(update, 0)
                val file = download(update) { _state.value = UpdateState.Downloading(update, it) }
                _state.value = UpdateState.Installing(update)
                install(file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = UpdateState.Failed("La actualización falló: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    /** Lo llama [InstallResultReceiver] cuando el instalador termina sin éxito. */
    fun onInstallFailed(message: String) {
        _state.value = UpdateState.Failed(message)
    }

    private suspend fun fetchLatest(): GhRelease = withContext(Dispatchers.IO) {
        val url = URL("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "Navigator/${BuildConfig.VERSION_NAME}")
        }
        try {
            when (val code = conn.responseCode) {
                200 -> json.decodeFromString(GhRelease.serializer(), conn.inputStream.bufferedReader().readText())
                404 -> throw IOException("todavía no hay versiones publicadas")
                else -> throw IOException("HTTP $code")
            }
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun download(update: AvailableUpdate, onProgress: (Long) -> Unit): File =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() } // Solo se guarda la descarga actual.
            val target = File(dir, "navigator-${update.version}.apk")
            val digest = MessageDigest.getInstance("SHA-256")

            val conn = (URL(update.apk.downloadUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Navigator/${BuildConfig.VERSION_NAME}")
            }
            try {
                if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode} al descargar")
                conn.inputStream.use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        var lastReport = 0L
                        while (true) {
                            ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            total += n
                            if (total - lastReport >= 256 * 1024) {
                                lastReport = total
                                onProgress(total)
                            }
                        }
                        onProgress(total)
                    }
                }
            } finally {
                conn.disconnect()
            }

            val expected = update.apk.digest?.removePrefix("sha256:")?.lowercase()
            if (expected != null) {
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (actual != expected) {
                    target.delete()
                    throw IOException("el SHA-256 del APK no coincide con el publicado")
                }
            }
            target
        }

    private suspend fun install(apk: File) = withContext(Dispatchers.IO) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("base.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(context, InstallResultReceiver::class.java)
            val pending = PendingIntent.getBroadcast(
                context,
                sessionId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(pending.intentSender)
        }
    }
}
