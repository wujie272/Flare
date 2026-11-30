package dev.dimension.flare.data.datasource.xhamster

import dev.dimension.flare.data.datasource.microblog.paging.PagingRequest
import dev.dimension.flare.data.datasource.microblog.paging.PagingResult
import dev.dimension.flare.data.datasource.microblog.paging.RemoteLoader
import dev.dimension.flare.data.network.xhamster.XhamsterClient
import dev.dimension.flare.data.network.xhamster.XhamsterEndpoint
import dev.dimension.flare.model.AccountType
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.ui.model.UiTimelineV2

/**
 * Resolves one video page into a single-item timeline.
 *
 * This is the only place the HLS manifest is available: listing cards carry just a page
 * path, so full playback costs one extra request per opened post.
 */
internal class XhamsterDetailLoader(
    private val client: XhamsterClient,
    private val accountType: AccountType,
    private val statusKey: MicroBlogKey,
) : RemoteLoader<UiTimelineV2> {
    override suspend fun load(
        pageSize: Int,
        request: PagingRequest,
    ): PagingResult<UiTimelineV2> {
        if (request != PagingRequest.Refresh) return PagingResult(endOfPaginationReached = true)
        val html = client.getPage(XhamsterEndpoint.page(statusKey))
        return PagingResult(
            data = listOf(xhamsterDetailPost(statusKey, html, accountType)),
        )
    }
}
