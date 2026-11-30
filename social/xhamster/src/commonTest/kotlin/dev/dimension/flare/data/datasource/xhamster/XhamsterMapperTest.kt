package dev.dimension.flare.data.datasource.xhamster

import dev.dimension.flare.data.network.xhamster.XHAMSTER_HOST
import dev.dimension.flare.data.network.xhamster.XHAMSTER_REFERER
import dev.dimension.flare.data.network.xhamster.XhamsterVideoThumb
import dev.dimension.flare.model.AccountType
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.ui.model.ClickEvent
import dev.dimension.flare.ui.model.UiMedia
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class XhamsterMapperTest {
    private val accountType = AccountType.Specific(MicroBlogKey(id = "me", host = XHAMSTER_HOST))

    private fun thumb(
        previewVideo: String? = null,
        thumbnail: String? = "https://cdn.example/thumb.jpg",
    ) = XhamsterVideoThumb(
        id = "1001",
        url = "https://$XHAMSTER_HOST/videos/example-one-1001",
        title = "Example one",
        duration = "12:34",
        thumbnail = thumbnail,
        previewVideo = previewVideo,
        views = "12345",
    )

    @Test
    fun keyUsesTheVideoPathSoTheDetailPageCanBeRebuilt() {
        val key = thumb().key()
        assertEquals("/videos/example-one-1001", key.id)
        assertEquals(XHAMSTER_HOST, key.host)
    }

    @Test
    fun listingCardPlaysTheTrailerInlineAndLinksToDetail() {
        val post = thumb(previewVideo = "https://cdn.example/trailer.mp4").toPost(accountType)
        val media = assertIs<UiMedia.Video>(post.images.single())
        assertEquals("https://cdn.example/trailer.mp4", media.url)
        assertEquals(XHAMSTER_REFERER, media.customHeaders?.get("Referer"))
        assertIs<ClickEvent.Deeplink>(post.clickEvent)
    }

    @Test
    fun listingCardWithoutTrailerHasNoMediaButKeepsTheTitle() {
        val post = thumb().toPost(accountType)
        assertTrue(post.images.isEmpty())
        assertTrue(post.content.original.raw.contains("Example one"))
        assertTrue(post.content.original.raw.contains("12:34"))
    }

    @Test
    fun detailPageCarriesTheHlsManifestWithReferer() {
        val html =
            """
            <html><head>
              <meta property="og:image" content="https://cdn.example/cover.jpg"/>
              <meta property="og:title" content="Example video"/>
            </head><body>
              <script>var s = "https://xh.example/_TPL_.av1.mp4.m3u8";
                      var t = "https://xh.example/_TPL_.h264.mp4.m3u8";</script>
            </body></html>
            """.trimIndent()
        val statusKey = MicroBlogKey(id = "/videos/example-one-1001", host = XHAMSTER_HOST)
        val post = xhamsterDetailPost(statusKey, html, accountType)
        val media = assertIs<UiMedia.Video>(post.images.single())
        assertTrue(media.url.endsWith(".m3u8"))
        assertTrue(media.url.contains("h264"))
        assertEquals("https://cdn.example/cover.jpg", media.thumbnailUrl)
        assertEquals(XHAMSTER_REFERER, media.customHeaders?.get("Referer"))
        assertEquals(statusKey, post.statusKey)
    }
}
