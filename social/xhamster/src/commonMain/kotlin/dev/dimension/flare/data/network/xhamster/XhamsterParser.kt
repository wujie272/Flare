package dev.dimension.flare.data.network.xhamster

import com.fleeksoft.ksoup.Ksoup
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** One listing card as delivered by the site's hydrated page data. */
internal data class XhamsterVideoThumb(
    val id: String,
    val url: String,
    val title: String,
    val duration: String? = null,
    val thumbnail: String? = null,
    val previewVideo: String? = null,
    val views: String? = null,
)

/**
 * Parses xhamster pages.
 *
 * The site ships no API. Every listing page is a shell plus
 * `<script id="initials-script">window.initials = {...}</script>`; the hydrated JSON holds
 * the real cards while the DOM mostly contains empty skeletons. So the JSON path is the
 * primary source and the DOM is only a fallback, mirroring how the reference scraper
 * (unofficial-api-for-xhamster) behaves.
 *
 * Everything here is pure string/JSON work so it can be unit-tested against fixtures.
 */
internal object XhamsterParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val INITIALS_MARKER = "window.initials="
    private val INITIALS_SCRIPT_ID = "initials-script"
    private val M3U8_REGEX = Regex("""https?://[^"'\s\\]*\.m3u8""")
    private val OG_IMAGE_REGEX =
        Regex("""<meta[^>]+property=["']og:image["'][^>]*content=["']([^"']+)["']""")
    private val OG_TITLE_REGEX =
        Regex("""<meta[^>]+property=["']og:title["'][^>]*content=["']([^"']+)["']""")
    private val TITLE_TAG_REGEX = Regex("""<title[^>]*>(.*?)</title>""", RegexOption.DOT_MATCHES_ALL)

    /** Listing JSON candidate paths, most specific first. */
    private val THUMB_PATHS: List<List<String>> =
        listOf(
            listOf("searchResult", "videoThumbProps"),
            listOf("layoutPage", "videoListProps", "videoThumbProps"),
            listOf("pagesCategoryComponent", "trendingVideoListProps", "videoThumbProps"),
            listOf("trendingVideoSectionComponent", "videoListProps", "videoThumbProps"),
            listOf("trendingVideoSectionComponent", "videoThumbProps"),
            listOf("newestVideoSectionComponent", "videoListProps", "videoThumbProps"),
            listOf("videoListProps", "videoThumbProps"),
            listOf("momentsComponent", "videoListProps", "videoThumbProps"),
        )

    fun extractInitials(html: String): JsonObject? {
        // Prefer the dedicated script element: the marker can also appear inside inlined
        // helper bundles earlier in the document, which would yield a non-data object.
        val scriptIndex = html.indexOf(INITIALS_SCRIPT_ID)
        val markerIndex =
            (if (scriptIndex >= 0) html.indexOf(INITIALS_MARKER, scriptIndex) else -1)
                .takeIf { it >= 0 }
                ?: html.indexOf(INITIALS_MARKER)
        if (markerIndex < 0) return null
        val start = html.indexOf('{', markerIndex)
        if (start < 0) return null
        val end = matchingBraceIndex(html, start)
        if (end < 0) return null
        val payload = html.substring(start, end + 1)
        return runCatching { json.parseToJsonElement(payload) as? JsonObject }.getOrNull()
    }

    private fun matchingBraceIndex(
        html: String,
        openIndex: Int,
    ): Int {
        var depth = 0
        var inString = false
        var quote = ' '
        var escaped = false
        for (index in openIndex until html.length) {
            val char = html[index]
            when {
                escaped -> escaped = false
                inString && char == '\\' -> escaped = true
                inString && char == quote -> inString = false
                inString -> Unit
                char == '"' || char == '\'' -> {
                    inString = true
                    quote = char
                }

                char == '{' -> depth++
                char == '}' -> {
                    depth--
                    if (depth == 0) return index
                }
            }
        }
        return -1
    }

    /** Cards from the hydrated JSON, then a DOM fallback. */
    fun parseThumbs(html: String): List<XhamsterVideoThumb> {
        val fromInitials =
            extractInitials(html)
                ?.let(::thumbRows)
                .orEmpty()
                .mapNotNull { it.toThumb() }
                .distinctBy { it.id }
        if (fromInitials.isNotEmpty()) return fromInitials
        return parseThumbsFromDom(html)
    }

    fun thumbRows(initials: JsonObject): List<JsonObject> {
        // First non-empty candidate wins: a page can ship its main listing next to a
        // recommendation carousel, and accumulating both would pollute the timeline
        // (a search page would also show unrelated recommended videos).
        THUMB_PATHS.forEach { path ->
            val rows = initials.valueAt(path) as? JsonArray ?: return@forEach
            val objects = rows.mapNotNull { it as? JsonObject }
            if (objects.isNotEmpty()) return objects
        }
        // Last resort: any `videoThumbProps` array anywhere in the tree.
        val fallback = mutableListOf<JsonObject>()
        collectThumbArrays(initials, fallback, depth = 0)
        return fallback
    }

    private fun collectThumbArrays(
        element: JsonElement,
        into: MutableList<JsonObject>,
        depth: Int,
    ) {
        if (depth > 8) return
        when (element) {
            is JsonObject -> {
                element.forEach { (key, value) ->
                    if (key == "videoThumbProps" && value is JsonArray) {
                        value.forEach { row -> (row as? JsonObject)?.let(into::add) }
                    } else {
                        collectThumbArrays(value, into, depth + 1)
                    }
                }
            }

            is JsonArray -> element.forEach { collectThumbArrays(it, into, depth + 1) }
            else -> Unit
        }
    }

    private fun JsonObject.valueAt(path: List<String>): JsonElement? {
        var current: JsonElement = this
        path.forEach { key ->
            current = (current as? JsonObject)?.get(key) ?: return null
        }
        return current
    }

    private fun JsonObject.toThumb(): XhamsterVideoThumb? {
        val pageUrl = stringOrNull("pageURL") ?: return null
        if (pageUrl.contains("/shorts/") || pageUrl.contains("/moments/")) return null
        if (stringOrNull("videoType") == "moment") return null
        val absoluteUrl =
            when {
                pageUrl.startsWith("http://") || pageUrl.startsWith("https://") -> pageUrl
                pageUrl.startsWith("/") -> XHAMSTER_BASE_URL + pageUrl
                else -> "$XHAMSTER_BASE_URL/$pageUrl"
            }
        return XhamsterVideoThumb(
            id = stringOrNull("id") ?: absoluteUrl.trimEnd('/').substringAfterLast('/'),
            url = absoluteUrl,
            title = stringOrNull("title") ?: stringOrNull("name") ?: "",
            duration = stringOrNull("duration"),
            thumbnail = stringOrNull("imageURL") ?: stringOrNull("thumbURL"),
            previewVideo = stringOrNull("trailerURL"),
            views = stringOrNull("views"),
        )
    }

    private fun parseThumbsFromDom(html: String): List<XhamsterVideoThumb> {
        val document = runCatching { Ksoup.parse(html) }.getOrNull() ?: return emptyList()
        val selectors =
            listOf(
                "div[data-role=video-section-content-role] .video-thumb",
                "div[data-role=favorites-video-collections] .video-thumb",
                "div[data-role=video-section-container] .video-thumb",
                "div[data-role=main-search-content] .video-thumb",
                ".video-thumb[data-video-id]",
            )
        return buildList {
            val seen = mutableSetOf<String>()
            for (selector in selectors) {
                for (element in document.select(selector)) {
                    val videoId = element.attr("data-video-id").takeIf { it.isNotBlank() } ?: continue
                    if (!seen.add(videoId)) continue
                    val link = element.selectFirst("a[data-role=thumb-link]") ?: element.selectFirst("a")
                    val href = link?.attr("href").orEmpty()
                    if (href.isBlank()) continue
                    if (href.contains("/shorts/") || href.contains("/moments/")) continue
                    val image = element.selectFirst("img")
                    add(
                        XhamsterVideoThumb(
                            id = videoId,
                            url = if (href.startsWith("http")) href else XHAMSTER_BASE_URL + href,
                            title =
                                link?.attr("aria-label").orEmpty()
                                    .ifBlank { link?.attr("title").orEmpty() }
                                    .ifBlank { element.selectFirst("[class*=title-]")?.attr("title").orEmpty() },
                            duration =
                                element.selectFirst("[data-role=video-duration]")?.text()?.trim()
                                    ?: element.selectFirst("span.eta")?.text()?.trim(),
                            thumbnail =
                                image?.attr("src")?.takeIf { it.isNotBlank() }
                                    ?: image?.attr("data-src"),
                            previewVideo = link?.attr("data-previewvideo")?.takeIf { it.isNotBlank() },
                            views = element.selectFirst("div.video-thumb-views")?.text()?.trim(),
                        ),
                    )
                }
            }
        }
    }

    /** HLS playlists embedded in a detail page, highest-quality codec first. */
    fun parseStreamUrls(html: String): List<String> =
        M3U8_REGEX.findAll(html)
            .map { it.value }
            .distinct()
            .sortedBy { if (it.contains("h264")) 0 else 1 }
            .toList()

    fun parseOgImage(html: String): String? = OG_IMAGE_REGEX.find(html)?.groupValues?.get(1)

    fun parseTitle(html: String): String? =
        OG_TITLE_REGEX.find(html)?.groupValues?.get(1)
            ?: TITLE_TAG_REGEX.find(html)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }

    private fun JsonObject.stringOrNull(key: String): String? {
        val value = this[key] as? JsonPrimitive ?: return null
        return value.content.takeIf { it.isNotBlank() && it != "null" }
    }
}
