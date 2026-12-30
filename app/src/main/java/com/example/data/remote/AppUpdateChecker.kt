package com.example.data.remote

import android.os.Build
import com.example.BuildConfig
import com.example.core.config.FptnConstants
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

data class ReleaseApkAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
)

data class AppUpdateInfo(
    val currentVersion: String,
    val latestVersion: String,
    val releaseUrl: String,
    val releaseNotes: String,
    val recommendedAsset: ReleaseApkAsset?,
    val devicePrimaryAbi: String?,
)

sealed interface AppUpdateStatus {
    data object Idle : AppUpdateStatus
    data object Checking : AppUpdateStatus
    data class UpToDate(val currentVersion: String) : AppUpdateStatus
    data class UpdateAvailable(val info: AppUpdateInfo) : AppUpdateStatus
    data class NoReleasesYet(val currentVersion: String) : AppUpdateStatus
    data class Error(val message: String) : AppUpdateStatus
}

/**
 * Checks GitHub Releases for newer versions of FPTN VPN.
 * Opens the official release page or direct APK asset URL in the user's browser -
 * never requests REQUEST_INSTALL_PACKAGES or silently installs binaries.
 */
object AppUpdateChecker {

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    suspend fun checkLatestRelease(
        currentVersion: String = BuildConfig.VERSION_NAME,
        supportedAbis: Array<String> = Build.SUPPORTED_ABIS ?: emptyArray(),
    ): AppUpdateStatus = withContext(Dispatchers.IO) {
        try {
            val releaseJson = fetchLatestReleaseJson(currentVersion)
                ?: return@withContext AppUpdateStatus.NoReleasesYet(currentVersion)

            val tagName = releaseJson.optString("tag_name", "").trim()
            if (tagName.isBlank()) {
                return@withContext AppUpdateStatus.NoReleasesYet(currentVersion)
            }

            val rawHtmlUrl = releaseJson.optString("html_url", "").trim()
            val htmlUrl = if (isTrustedGithubUrl(rawHtmlUrl)) rawHtmlUrl else FptnConstants.FORK_RELEASES_URL
            val notes = releaseJson.optString("body", "").trim()
            val assets = parseApkAssets(releaseJson.optJSONArray("assets"))
            val normalizedRemote = normalizeVersion(tagName)

            if (!isNewerVersion(remoteVersion = tagName, currentVersion = currentVersion)) {
                return@withContext AppUpdateStatus.UpToDate(currentVersion)
            }

            val recommendedAsset = pickRecommendedAsset(assets, supportedAbis.toList())
            AppUpdateStatus.UpdateAvailable(
                AppUpdateInfo(
                    currentVersion = currentVersion,
                    latestVersion = normalizedRemote,
                    releaseUrl = htmlUrl,
                    releaseNotes = notes,
                    recommendedAsset = recommendedAsset,
                    devicePrimaryAbi = supportedAbis.firstOrNull(),
                ),
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: HttpStatusException) {
            AppUpdateStatus.Error("HTTP ${e.statusCode}")
        } catch (e: Exception) {
            AppUpdateStatus.Error(e.message ?: e::class.java.simpleName)
        }
    }

    private class HttpStatusException(val statusCode: Int) : RuntimeException("HTTP $statusCode")

    private fun fetchLatestReleaseJson(currentVersion: String): JSONObject? {
        val latestReq = buildGithubRequest(FptnConstants.FORK_RELEASES_API_URL, currentVersion)
        client.newCall(latestReq).execute().use { response ->
            when {
                response.isSuccessful -> {
                    val body = readBodyUtf8Bounded(response.body, MAX_RELEASE_JSON_BYTES)
                    if (body.isBlank()) throw IllegalStateException("Empty response")
                    return JSONObject(body)
                }
                response.code != 404 -> throw HttpStatusException(response.code)
            }
        }

        // Fallback for repositories whose newest published release is marked as a pre-release.
        val listReq = buildGithubRequest(FptnConstants.FORK_RELEASES_LIST_API_URL, currentVersion)
        client.newCall(listReq).execute().use { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful) throw HttpStatusException(response.code)
            val body = readBodyUtf8Bounded(response.body, MAX_RELEASE_JSON_BYTES)
            if (body.isBlank()) return null
            val array = JSONArray(body)
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                if (!item.optBoolean("draft", false)) return item
            }
            return null
        }
    }

    private fun buildGithubRequest(url: String, currentVersion: String): Request =
        Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "FPTN-VPN/$currentVersion (Android)")
            .build()

    fun normalizeVersion(raw: String): String {
        return raw.trim().removePrefix("v").removePrefix("V")
    }

    /**
     * Compares semantic dotted version strings (e.g. "v0.2" > "0.1", "0.10" > "0.2", "1.0.0" > "0.9.9").
     * A stable release ("0.2") is treated as newer than a prerelease with the same numeric parts ("0.2-beta").
     */
    fun isNewerVersion(remoteVersion: String, currentVersion: String): Boolean {
        val remoteNorm = normalizeVersion(remoteVersion)
        val currentNorm = normalizeVersion(currentVersion)
        if (remoteNorm.isBlank() || currentNorm.isBlank()) return false

        val remoteCore = remoteNorm.substringBefore('-').substringBefore('+')
        val currentCore = currentNorm.substringBefore('-').substringBefore('+')

        val remoteParts = remoteCore.split('.').map { it.toIntOrNull() ?: 0 }
        val currentParts = currentCore.split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(remoteParts.size, currentParts.size)

        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }

        val remoteIsPre = remoteNorm.contains('-')
        val currentIsPre = currentNorm.contains('-')
        return currentIsPre && !remoteIsPre
    }

    fun pickRecommendedAsset(
        assets: List<ReleaseApkAsset>,
        supportedAbis: List<String>,
    ): ReleaseApkAsset? {
        if (assets.isEmpty()) return null
        for (abi in supportedAbis) {
            val lowerAbi = abi.lowercase()
            val match = assets.firstOrNull { it.name.lowercase().contains(lowerAbi) }
            if (match != null) return match
        }
        return assets.firstOrNull { it.name.lowercase().contains("universal") }
            ?: assets.firstOrNull()
    }

    private fun parseApkAssets(array: JSONArray?): List<ReleaseApkAsset> {
        if (array == null) return emptyList()
        val result = mutableListOf<ReleaseApkAsset>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val name = item.optString("name", "")
            val url = item.optString("browser_download_url", "")
            val size = item.optLong("size", 0L)
            if (name.endsWith(".apk", ignoreCase = true) && isTrustedGithubUrl(url)) {
                result += ReleaseApkAsset(name = name, downloadUrl = url, sizeBytes = size)
            }
        }
        return result
    }

    private fun isTrustedGithubUrl(rawUrl: String): Boolean {
        val parsed = rawUrl.trim().toHttpUrlOrNull() ?: return false
        if (!parsed.isHttps) return false
        val host = parsed.host.lowercase()
        return host == "github.com" ||
            host.endsWith(".github.com") ||
            host == "githubusercontent.com" ||
            host.endsWith(".githubusercontent.com")
    }

    private fun readBodyUtf8Bounded(body: ResponseBody?, maxBytes: Int): String {
        if (body == null) return ""
        val declared = body.contentLength()
        if (declared > maxBytes) throw IllegalStateException("Response exceeds $maxBytes bytes")
        val input = body.byteStream()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) throw IllegalStateException("Response exceeds $maxBytes bytes")
            out.write(buf, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private const val MAX_RELEASE_JSON_BYTES = 512 * 1024
}
