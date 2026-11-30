package dev.dimension.flare.data.network.xhamster

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class XhamsterParserTest {
    private val listingHtml =
        """
        <html><head><title>Best videos</title></head><body>
        <script id="initials-script">window.initials={"searchResult":{"videoThumbProps":[
          {"id":1001,"pageURL":"/videos/example-one-1001","title":"Example one","duration":"12:34",
           "imageURL":"https://cdn.example/1.jpg","trailerURL":"https://cdn.example/1.mp4","views":"12345"},
          {"id":1002,"pageURL":"/videos/example-two-1002","title":"Example two","thumbURL":"https://cdn.example/2.jpg"},
          {"id":1003,"pageURL":"/shorts/example-short-1003","title":"A short","videoType":"moment"}
        ]},"layoutPage":{"videoListProps":{"videoThumbProps":[
          {"id":1004,"pageURL":"https://www.xhamster.com/videos/example-four-1004","title":"Example four"}
        ]}}};</script>
        </body></html>
        """.trimIndent()

    private val detailHtml =
        """
        <html><head>
          <meta property="og:image" content="https://cdn.example/cover.jpg"/>
          <meta property="og:title" content="Example video"/>
        </head><body>
        <script>
          var sources = ["https://xh.example/_TPL_.av1.mp4.m3u8",
                         "https://xh.example/_TPL_.h264.mp4.m3u8"];
        </script>
        </body></html>
        """.trimIndent()

    @Test
    fun extractsInitialsWithNestedBracesAndStrings() {
        val initials = assertNotNull(XhamsterParser.extractInitials(listingHtml))
        assertTrue(initials.containsKey("searchResult"))
    }

    @Test
    fun prefersSearchResultAndSkipsShorts() {
        val thumbs = XhamsterParser.parseThumbs(listingHtml)
        assertEquals(listOf("1001", "1002"), thumbs.map { it.id })
        val first = thumbs.first()
        assertEquals("Example one", first.title)
        assertEquals("12:34", first.duration)
        assertEquals("https://cdn.example/1.jpg", first.thumbnail)
        assertEquals("https://www.xhamster.com/videos/example-one-1001", first.url)
    }

    @Test
    fun recommendationCarouselDoesNotLeakIntoTheMainListing() {
        // The fixture carries both searchResult and layoutPage.videoListProps; the first
        // non-empty candidate must win, otherwise a search page shows recommendations too.
        val thumbs = XhamsterParser.parseThumbs(listingHtml)
        assertTrue(thumbs.none { it.id == "1004" }, "layoutPage rows leaked into the search listing")
    }

    @Test
    fun fallsBackToLayoutPageWhenSearchIsAbsent() {
        val html =
            """
            <script id="initials-script">window.initials={"layoutPage":{"videoListProps":
            {"videoThumbProps":[{"id":7,"pageURL":"/videos/seven-7","title":"Seven"}]}}};</script>
            """.trimIndent()
        val thumbs = XhamsterParser.parseThumbs(html)
        assertEquals(listOf("7"), thumbs.map { it.id })
    }

    @Test
    fun keepsHlsStreamsWithPreferredCodecFirst() {
        val streams = XhamsterParser.parseStreamUrls(detailHtml)
        assertEquals(2, streams.size)
        assertTrue(streams.first().contains("h264"))
    }

    @Test
    fun readsOpenGraphMetadata() {
        assertEquals("https://cdn.example/cover.jpg", XhamsterParser.parseOgImage(detailHtml))
        assertEquals("Example video", XhamsterParser.parseTitle(detailHtml))
    }

    @Test
    fun returnsEmptyWhenPageDataIsMissing() {
        assertTrue(XhamsterParser.parseThumbs("<html><body>no data</body></html>").isEmpty())
        assertEquals(null, XhamsterParser.extractInitials("<html></html>"))
    }
}
