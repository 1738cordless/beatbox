package com.beatbox.app.updater

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.beatbox.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.security.MessageDigest

sealed interface CheckOutcome {
    data class Available(val release: ReleaseInfo, val asset: ReleaseAsset, val currentVersion: String) : CheckOutcome
    data class UpToDate(val currentVersion: String) : CheckOutcome
    data object NoReleases : CheckOutcome
    data class Failed(val message: String) : CheckOutcome
}

/**
 * Checks GitHub Releases for a newer Beatbox build, downloads the APK into
 * app-private storage and verifies it before Android's installer is offered.
 * Nothing is downloaded until the user confirms in-app.
 */
open class Updater(private val context: Context) {
    open val currentVersion: String get() = BuildConfig.VERSION_NAME

    open suspend fun check(): CheckOutcome = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(UpdateChecker.LATEST_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 10000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Beatbox/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code == 404) return@withContext CheckOutcome.NoReleases
            if (code == 403 || code == 429) return@withContext CheckOutcome.Failed("GitHub rate limit reached. Try again later.")
            if (code != 200) return@withContext CheckOutcome.Failed("Update server returned error $code")
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val release = UpdateChecker.parseRelease(body) ?: return@withContext CheckOutcome.NoReleases
            val asset = UpdateChecker.pickApkAsset(release)
                ?: return@withContext CheckOutcome.Failed("Release ${release.tag} has no APK attached")
            if (UpdateChecker.isNewer(BuildConfig.VERSION_NAME, release.version)) {
                CheckOutcome.Available(release, asset, BuildConfig.VERSION_NAME)
            } else {
                CheckOutcome.UpToDate(BuildConfig.VERSION_NAME)
            }
        } catch (_: UnknownHostException) {
            CheckOutcome.Failed("No internet connection")
        } catch (_: SocketTimeoutException) {
            CheckOutcome.Failed("Update check timed out")
        } catch (_: Exception) {
            CheckOutcome.Failed("Could not check for updates")
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun download(asset: ReleaseAsset, onProgress: (Long, Long) -> Unit): File? = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val dir = File(context.filesDir, "updates").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val safeName = asset.name.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val target = File(dir, safeName)
            val tmp = File(dir, "$safeName.part")
            conn = (URL(asset.downloadUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10000
                readTimeout = 20000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Beatbox/${BuildConfig.VERSION_NAME}")
            }
            if (conn.responseCode !in 200..299) return@withContext null
            val total = if (conn.contentLengthLong > 0) conn.contentLengthLong else asset.sizeBytes
            conn.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastReport = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (done - lastReport >= 128 * 1024 || done == total) {
                            lastReport = done
                            onProgress(done, total)
                        }
                    }
                }
            }
            if (tmp.length() < 1024) {
                tmp.delete()
                return@withContext null
            }
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.delete()
                return@withContext null
            }
            target
        } catch (e: Exception) {
            Log.w("BeatboxUpdate", "download failed: ${e.javaClass.simpleName}")
            null
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Returns null when [file] is a newer Beatbox build signed with the same
     * certificate as the installed app, otherwise a human-readable reason.
     */
    fun verifyUpdate(file: File): String? {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: return "The download is not a valid Android app"
        if (archive.packageName != context.packageName) return "The update is for a different app"
        val newCode = versionCode(archive)
        val installed = try {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, flags)
        } catch (_: Exception) {
            return "Could not read the installed app version"
        }
        if (newCode <= versionCode(installed)) return "The downloaded update is not newer than the installed app"
        val newSig = certDigest(archive)
        val curSig = certDigest(installed)
        if (newSig == null || curSig == null) return "Could not verify the update signature"
        if (!newSig.contentEquals(curSig)) return "The update is not signed by the same key as the installed app"
        return null
    }

    private fun versionCode(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()

    private fun certDigest(info: PackageInfo): ByteArray? {
        return try {
            val cert = if (Build.VERSION.SDK_INT >= 28) {
                val si = info.signingInfo ?: return null
                val signers = if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
                signers?.firstOrNull() ?: return null
            } else {
                @Suppress("DEPRECATION")
                info.signatures?.firstOrNull() ?: return null
            }
            MessageDigest.getInstance("SHA-256").digest(cert.toByteArray())
        } catch (_: Exception) {
            null
        }
    }
}
