package com.example.data.repository

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.core.logging.AppLogStore
import com.example.domain.model.SponsorItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

@Immutable
data class FptnProjectMeta(
    val description: String,
    val githubStars: Int?,
    val latestRelease: String?,
    val sponsors: List<SponsorItem>,
    val isLiveLoaded: Boolean,
    val officialSponsors: List<SponsorItem> = emptyList(),
    val contributors: List<SponsorItem> = emptyList(),
    val orgAvatarUrl: String = "https://github.com/fptn-project.png?size=256",
    val forksCount: Int? = null,
    val licenseName: String = "MIT",
)

/**
 * Loads live project metadata, ALL official sponsors from `fptn-project/fptn` README, and
 * contributors from both `fptn-project/fptn` and `fptn-project/FptnClient-Android`, backed by
 * authentic built-in FPTN links so the section is never empty offline.
 */
object SponsorsFetcher {

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val bitmapCache = LruCache<String, ImageBitmap>(24)

    /**
     * Fetches and caches official GitHub organization logos & contributor avatars on IO dispatcher.
     * Returns null safely offline or in JVM unit tests without throwing.
     */
    suspend fun loadGithubImage(url: String): ImageBitmap? {
        if (url.isBlank()) return null
        bitmapCache.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "FptnClient-Android-Fork")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val bytes = readBytesBounded(resp.body, MAX_IMAGE_BYTES) ?: return@use null
                    if (bytes.isEmpty()) return@use null
                    val bmp = decodeBoundedBitmap(bytes, maxDimensionPx = 256) ?: return@use null
                    val img = bmp.asImageBitmap()
                    bitmapCache.put(url, img)
                    img
                }
            }.getOrNull()
        }
    }

    private fun readBytesBounded(body: ResponseBody?, maxBytes: Int): ByteArray? {
        if (body == null) return null
        val declared = body.contentLength()
        if (declared > maxBytes) return null
        val input = body.byteStream()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun readTextBounded(body: ResponseBody?, maxBytes: Int = MAX_TEXT_BYTES): String {
        val bytes = readBytesBounded(body, maxBytes) ?: return ""
        return String(bytes, Charsets.UTF_8)
    }

    private fun decodeBoundedBitmap(bytes: ByteArray, maxDimensionPx: Int): android.graphics.Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0 || w > 8192 || h > 8192) return null
        var sampleSize = 1
        while ((w / sampleSize) > maxDimensionPx * 2 || (h / sampleSize) > maxDimensionPx * 2) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private const val MAX_IMAGE_BYTES = 2 * 1024 * 1024
    private const val MAX_TEXT_BYTES = 512 * 1024

    private val fallbackOfficialSponsors = listOf(
        SponsorItem("Сообщество Boosty FPTN", "Спонсоры инфраструктуры и серверов FPTN", "https://fptn.org"),
        SponsorItem("fptn-project Maintainers", "Разработка ядра libfptn и протокола", "https://github.com/fptn-project/fptn"),
        SponsorItem("Волонтёры @fptn_project", "Тестирование обхода ТСПУ и поддержка узлов", "https://t.me/fptn_project"),
    )

    val fallbackMeta = FptnProjectMeta(
        description = "FPTN (Free Protection Tunnel Network) - некоммерческий волонтёрский VPN-проект с открытым исходным кодом для обхода DPI и цензуры.",
        githubStars = null,
        latestRelease = null,
        sponsors = fallbackOfficialSponsors,
        isLiveLoaded = false,
        officialSponsors = fallbackOfficialSponsors,
        contributors = emptyList(),
    )

    private val mdLinkRegex = Regex("""\[([^\]]{2,80})\]\((https?://[^)\s]+)\)""")
    private val htmlLinkRegex = Regex("""<a\s+[^>]*href=["'](https?://[^"']+)["'][^>]*>([^<]{2,80})</a>""", RegexOption.IGNORE_CASE)
    private val handleRegex = Regex("""(?<![\w/])@([A-Za-z0-9_.-]{2,40})""")
    private val sectionHeaderRegex = Regex("""^\s{0,3}(#{1,4})\s+(.+)$""")
    private val sponsorSectionKeywordRegex = Regex(
        """(sponsor|спонсор|donat|поддержк|благодарн|thanks|supporter|boosty|patron|backer)""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Pure, deterministic parser extracting ALL official sponsors/supporters from the
     * `fptn-project/fptn` README markdown (supports markdown links, HTML links, bullet lists,
     * and @handles inside Sponsors / Thanks / Backers sections).
     */
    fun parseSponsorsFromReadme(markdown: String): List<SponsorItem> {
        if (markdown.isBlank()) return emptyList()
        val lines = markdown.lines()
        val results = mutableListOf<SponsorItem>()
        val seenKeys = HashSet<String>()
        var inSponsorSection = false
        var sectionHeadingLevel = 0

        fun addUnique(name: String, tier: String, url: String?) {
            val cleanedName = name
                .replace(Regex("""[*`~]"""), "")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .trim('-', '•', '|', ':', ',')
            if (cleanedName.length < 2 || cleanedName.length > 72) return
            val lower = cleanedName.lowercase()
            if (lower in setOf("badge", "shield", "image", "logo", "banner", "readme", "license")) return
            val key = lower
            if (seenKeys.add(key)) {
                results.add(
                    SponsorItem(
                        name = cleanedName,
                        tier = tier,
                        url = url?.takeIf { it.startsWith("http://") || it.startsWith("https://") },
                    ),
                )
            }
        }

        for (rawLine in lines) {
            val line = rawLine.trim()
            val headerMatch = sectionHeaderRegex.find(line)
            if (headerMatch != null) {
                val level = headerMatch.groupValues[1].length
                val title = headerMatch.groupValues[2]
                if (sponsorSectionKeywordRegex.containsMatchIn(title)) {
                    inSponsorSection = true
                    sectionHeadingLevel = level
                } else if (inSponsorSection && level <= sectionHeadingLevel) {
                    inSponsorSection = false
                }
                continue
            }

            if (!inSponsorSection || line.isBlank()) continue
            if (line.startsWith("![") || line.startsWith("<img") || line.startsWith("---")) continue

            var matchedInLine = false

            mdLinkRegex.findAll(line).forEach { m ->
                val label = m.groupValues[1].trim()
                val href = m.groupValues[2].trim()
                if (!label.startsWith("![") && !href.endsWith(".svg") && !href.endsWith(".png")) {
                    addUnique(label, "Официальный спонсор FPTN", href)
                    matchedInLine = true
                }
            }

            htmlLinkRegex.findAll(line).forEach { m ->
                val href = m.groupValues[1].trim()
                val label = m.groupValues[2].trim()
                if (!href.endsWith(".svg") && !href.endsWith(".png")) {
                    addUnique(label, "Официальный спонсор FPTN", href)
                    matchedInLine = true
                }
            }

            if (!matchedInLine) {
                val handles = handleRegex.findAll(line).toList()
                if (handles.isNotEmpty()) {
                    handles.forEach { m ->
                        val handle = m.groupValues[1]
                        addUnique("@$handle", "Официальный спонсор FPTN", "https://github.com/$handle")
                    }
                    matchedInLine = true
                }
            }

            if (!matchedInLine && (line.startsWith("- ") || line.startsWith("* ") || line.startsWith("• "))) {
                val plain = line.drop(2).trim()
                if (plain.isNotEmpty() && !plain.contains("http") && plain.length <= 64) {
                    val parts = plain.split(" - ", " — ", limit = 2)
                    val sponsorName = parts[0].trim()
                    val sponsorTier = parts.getOrNull(1)?.trim().takeUnless { it.isNullOrBlank() }
                        ?: "Официальный спонсор FPTN"
                    addUnique(sponsorName, sponsorTier, null)
                }
            }
        }

        return results
    }

    suspend fun fetchLive(): FptnProjectMeta = withContext(Dispatchers.IO) {
        var stars: Int? = null
        var forks: Int? = null
        var licenseName = "MIT"
        var orgAvatarUrl = "https://github.com/fptn-project.png?size=256"
        var releaseTag: String? = null
        val parsedReadmeSponsors = mutableListOf<SponsorItem>()
        val loadedContributors = mutableListOf<SponsorItem>()

        // 1. Fetch official fptn-project/fptn README for ALL official sponsors
        val readmeUrls = listOf(
            "https://raw.githubusercontent.com/fptn-project/fptn/master/README.md",
            "https://raw.githubusercontent.com/fptn-project/fptn/main/README.md",
            "https://raw.githubusercontent.com/fptn-project/FptnClient-Android/master/README.md",
        )
        for (url in readmeUrls) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "FptnClient-Android-Fork")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val parsed = parseSponsorsFromReadme(readTextBounded(resp.body))
                        parsed.forEach { item ->
                            if (parsedReadmeSponsors.none { it.name.equals(item.name, ignoreCase = true) }) {
                                parsedReadmeSponsors.add(item)
                            }
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
            }
        }

        // 2. Fetch repo stats (stars) from official fptn-project/fptn (fallback Android repo)
        val repoStatUrls = listOf(
            "https://api.github.com/repos/fptn-project/fptn",
            "https://api.github.com/repos/fptn-project/FptnClient-Android",
        )
        for (url in repoStatUrls) {
            if (stars != null) break
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "FptnClient-Android-Fork")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val json = JSONObject(readTextBounded(resp.body))
                        stars = json.optInt("stargazers_count", 0).takeIf { it > 0 }
                        forks = json.optInt("forks_count", 0).takeIf { it > 0 }
                        json.optJSONObject("license")
                            ?.optString("spdx_id", "")
                            ?.takeIf { it.isNotBlank() && it != "NOASSERTION" }
                            ?.let { licenseName = it }
                        json.optJSONObject("owner")
                            ?.optString("avatar_url", "")
                            ?.takeIf { it.startsWith("https://") }
                            ?.let { orgAvatarUrl = it }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
            }
        }

        // 3. Fetch latest release tag from official fptn-project/FptnClient-Android
        try {
            val req = Request.Builder()
                .url("https://api.github.com/repos/fptn-project/FptnClient-Android/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "FptnClient-Android-Fork")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val json = JSONObject(readTextBounded(resp.body))
                    releaseTag = json.optString("tag_name", "").takeIf { it.isNotBlank() }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
        }

        // 4. Fetch ALL contributors from BOTH fptn-project/fptn and fptn-project/FptnClient-Android
        val contributorSources = listOf(
            "https://api.github.com/repos/fptn-project/fptn/contributors?per_page=100" to "fptn core",
            "https://api.github.com/repos/fptn-project/FptnClient-Android/contributors?per_page=100" to "FptnClient-Android",
        )
        val seenContributors = HashSet<String>()
        for ((url, repoTag) in contributorSources) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "FptnClient-Android-Fork")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val arr = JSONArray(readTextBounded(resp.body))
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val login = obj.optString("login", "").trim()
                            val htmlUrl = obj.optString("html_url", "").takeIf { it.isNotBlank() }
                            val avatar = obj.optString("avatar_url", "").takeIf { it.startsWith("https://") }
                            val commits = obj.optInt("contributions", 0)
                            if (login.isNotEmpty() && !login.endsWith("[bot]") && seenContributors.add(login.lowercase())) {
                                loadedContributors.add(
                                    SponsorItem(
                                        name = "@$login",
                                        tier = "Контрибьютор $repoTag ($commits комм.)",
                                        url = htmlUrl,
                                        avatarUrl = avatar,
                                    ),
                                )
                            }
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
            }
        }

        val officialSponsorsList = buildList {
            addAll(parsedReadmeSponsors)
            fallbackOfficialSponsors.forEach { fallback ->
                if (none { it.name.equals(fallback.name, ignoreCase = true) }) {
                    add(fallback)
                }
            }
        }

        val combined = buildList {
            addAll(officialSponsorsList)
            loadedContributors.forEach { item ->
                if (none { it.name.equals(item.name, ignoreCase = true) }) {
                    add(item)
                }
            }
        }

        val liveOk = stars != null || releaseTag != null || parsedReadmeSponsors.isNotEmpty() || loadedContributors.isNotEmpty()
        if (liveOk) {
            AppLogStore.info(
                "ProjectInfo",
                "Данные проекта FPTN обновлены (спонсоров: ${officialSponsorsList.size}, контрибьюторов: ${loadedContributors.size})",
            )
        }

        FptnProjectMeta(
            description = fallbackMeta.description,
            githubStars = stars,
            latestRelease = releaseTag,
            sponsors = combined,
            isLiveLoaded = liveOk,
            officialSponsors = officialSponsorsList,
            contributors = loadedContributors,
            orgAvatarUrl = orgAvatarUrl,
            forksCount = forks,
            licenseName = licenseName,
        )
    }
}
