package dev.dimension.flare.data.datasource.xhamster

import dev.dimension.flare.data.network.xhamster.XHAMSTER_BASE_URL
import dev.dimension.flare.data.network.xhamster.XHAMSTER_HOST
import dev.dimension.flare.data.network.xhamster.XHAMSTER_PLATFORM_ID
import dev.dimension.flare.data.network.xhamster.XHAMSTER_REFERER
import dev.dimension.flare.data.network.xhamster.XhamsterParser
import dev.dimension.flare.data.network.xhamster.XhamsterVideoThumb
import dev.dimension.flare.model.AccountType
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.ui.model.ClickEvent
import dev.dimension.flare.ui.model.UiMedia
import dev.dimension.flare.ui.model.UiTimelineV2
import dev.dimension.flare.ui.model.UiTranslatableText
import dev.dimension.flare.ui.render.toUi
import dev.dimension.flare.ui.render.toUiPlainText
import dev.dimension.flare.ui.route.DeeplinkRoute
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlin.time.Instant

/**
 * Media header map every card carries.
 *
 * A non-empty [UiMedia.customHeaders] makes MediaProxy start its local relay and rewrite
 * the HLS playlist, so the Referer reaches every segment rather than only the manifest.
 */
private val mediaHeaders = persistentMapOf("Referer" to XHAMSTER_REFERER)

/**
 * Keys use the video's own path (`/videos/slug-123`) as the id: it is the only reversible
 * identity the listing gives us, and `XhamsterEndpoint.page` can rebuild the URL from it.
 */
internal fun XhamsterVideoThumb.key(): MicroBlogKey =
    MicroBlogKey(
        id = url.substringAfter(XHAMSTER_BASE_URL, url).ifBlank { "/$id" },
        host = XHAMSTER_HOST,
    )

/** Listing card → post. Plays the short trailer inline; the stream itself needs the page. */
internal fun XhamsterVideoThumb.toPost(accountType: AccountType): UiTimelineV2.Post {
    val videoKey = key()
    val trailer = previewVideo?.takeIf { it.isNotBlank() }
    return UiTimelineV2.Post(
        platformId = XHAMSTER_PLATFORM_ID,
        images =
            if (trailer == null) {
                persistentListOf()
            } else {
                persistentListOf(
                    UiMedia.Video(
                        url = trailer,
                        thumbnailUrl = thumbnail.orEmpty(),
                        description = title.takeIf { it.isNotBlank() },
                        height = 9f,
                        width = 16f,
                        customHeaders = mediaHeaders,
                    ),
                )
            },
        sensitive = true,
        contentWarning = null,
        user = null,
        content = UiTranslatableText(original = contentText(title, views, duration)),
        actions = persistentListOf(),
        poll = null,
        statusKey = videoKey,
        card = null,
        // Listing data carries no timestamp; a stable value keeps the cache key steady.
        createdAt = Instant.DISTANT_PAST.toUi(),
        clickEvent =
            ClickEvent.Deeplink(
                DeeplinkRoute.Status.Detail(
                    statusKey = videoKey,
                    accountType = accountType,
                ),
            ),
        mediaClickPolicy = UiTimelineV2.Post.MediaClickPolicy.OpenStatusMedia,
        accountType = accountType,
    )
}

/** Detail page → post. Only here do we know the real HLS manifest. */
internal fun xhamsterDetailPost(
    statusKey: MicroBlogKey,
    html: String,
    accountType: AccountType,
): UiTimelineV2.Post {
    val stream = XhamsterParser.parseStreamUrls(html).firstOrNull()
    val title = XhamsterParser.parseTitle(html).orEmpty()
    val cover = XhamsterParser.parseOgImage(html).orEmpty()
    return UiTimelineV2.Post(
        platformId = XHAMSTER_PLATFORM_ID,
        images =
            if (stream == null) {
                persistentListOf()
            } else {
                persistentListOf(
                    UiMedia.Video(
                        url = stream,
                        thumbnailUrl = cover,
                        description = title.takeIf { it.isNotBlank() },
                        height = 9f,
                        width = 16f,
                        customHeaders = mediaHeaders,
                    ),
                )
            },
        sensitive = true,
        contentWarning = null,
        user = null,
        content = UiTranslatableText(original = contentText(title, null, null)),
        actions = persistentListOf(),
        poll = null,
        statusKey = statusKey,
        card = null,
        createdAt = Instant.DISTANT_PAST.toUi(),
        clickEvent = ClickEvent.Noop,
        mediaClickPolicy = UiTimelineV2.Post.MediaClickPolicy.OpenStatusMedia,
        accountType = accountType,
    )
}

private fun contentText(
    title: String,
    views: String?,
    duration: String?,
) = buildString {
    append(title)
    val meta = listOfNotNull(views?.takeIf { it.isNotBlank() }, duration?.takeIf { it.isNotBlank() })
    if (meta.isNotEmpty()) {
        append('\n')
        append(meta.joinToString(" · "))
    }
}.toUiPlainText()
