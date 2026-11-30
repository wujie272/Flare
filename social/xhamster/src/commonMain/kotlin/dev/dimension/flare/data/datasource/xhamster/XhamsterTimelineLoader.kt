package dev.dimension.flare.data.datasource.xhamster

import dev.dimension.flare.data.datasource.microblog.paging.PagingRequest
import dev.dimension.flare.data.datasource.microblog.paging.PagingResult
import dev.dimension.flare.data.datasource.microblog.paging.RemoteLoader
import dev.dimension.flare.data.network.xhamster.XhamsterClient
import dev.dimension.flare.data.network.xhamster.XhamsterEndpoint
import dev.dimension.flare.data.network.xhamster.XhamsterParser
import dev.dimension.flare.model.AccountType
import dev.dimension.flare.ui.model.UiTimelineV2

/**
 * Paging loader over one listing route.
 *
 * Paging keys are plain one-based page numbers, matching [XhamsterEndpoint.listing].
 * A page that yields no cards ends the stream.
 */
internal class XhamsterTimelineLoader(
    private val client: XhamsterClient,
    private val accountType: AccountType,
    private val listingBase: String? = null,
    private val searchQuery: String? = null,
) : RemoteLoader<UiTimelineV2> {
    override suspend fun load(
        pageSize: Int,
        request: PagingRequest,
    ): PagingResult<UiTimelineV2> {
        val page =
            when (request) {
                PagingRequest.Refresh -> 1
                is PagingRequest.Append -> XhamsterEndpoint.pageFromKey(request.nextKey)
                is PagingRequest.Prepend -> return PagingResult(endOfPaginationReached = true)
            }
        val url =
            when {
                searchQuery != null -> XhamsterEndpoint.search(searchQuery, page)
                listingBase != null -> XhamsterEndpoint.listing(listingBase, page)
                else -> return PagingResult(endOfPaginationReached = true)
            }
        val html = client.getPage(url)
        val thumbs = XhamsterParser.parseThumbs(html)
        if (thumbs.isEmpty()) return PagingResult(endOfPaginationReached = true)
        return PagingResult(
            data = thumbs.map { it.toPost(accountType) },
            nextKey = (page + 1).toString(),
        )
    }
}
