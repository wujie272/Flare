package dev.dimension.flare.data.datasource.guest.xhamster

import dev.dimension.flare.data.datasource.microblog.MicroblogDataSource
import dev.dimension.flare.data.datasource.microblog.ProfileTab
import dev.dimension.flare.data.datasource.microblog.paging.RemoteLoader
import dev.dimension.flare.data.datasource.microblog.paging.notSupported
import dev.dimension.flare.data.datasource.xhamster.XhamsterDetailLoader
import dev.dimension.flare.data.datasource.xhamster.XhamsterTimelineLoader
import dev.dimension.flare.data.datasource.xhamster.xhamsterDetailPost
import dev.dimension.flare.data.model.ProxyRef
import dev.dimension.flare.data.network.ktorClient
import dev.dimension.flare.data.network.xhamster.XhamsterClient
import dev.dimension.flare.data.network.xhamster.XhamsterEndpoint
import dev.dimension.flare.data.platform.XhamsterCredential
import dev.dimension.flare.model.AccountType
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.ui.model.UiHashtag
import dev.dimension.flare.ui.model.UiProfile
import dev.dimension.flare.ui.model.UiState
import dev.dimension.flare.ui.model.UiTimelineV2
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Anonymous browsing: no cookie, no account key, own read-only listings and detail. */
internal class GuestXhamsterDataSource(
    private val host: String,
) : MicroblogDataSource {
    private val client =
        XhamsterClient(
            credential = { XhamsterCredential() },
            httpClient = ktorClient(proxy = ProxyRef.Global),
        )

    private val accountType = AccountType.GuestHost(host)

    private fun loader(listingBase: String) =
        XhamsterTimelineLoader(
            client = client,
            accountType = accountType,
            listingBase = listingBase,
        )

    override fun homeTimeline(): RemoteLoader<UiTimelineV2> = loader(XhamsterEndpoint.NEWEST)

    override fun userTimeline(
        userKey: MicroBlogKey,
        mediaOnly: Boolean,
    ): RemoteLoader<UiTimelineV2> = notSupported()

    override fun context(statusKey: MicroBlogKey): RemoteLoader<UiTimelineV2> =
        XhamsterDetailLoader(
            client = client,
            accountType = accountType,
            statusKey = statusKey,
        )

    override fun postDetailPost(statusKey: MicroBlogKey): Flow<UiState<UiTimelineV2>> =
        flow {
            emit(UiState.Loading())
            val state: UiState<UiTimelineV2> =
                runCatching {
                    val html = client.getPage(XhamsterEndpoint.page(statusKey))
                    xhamsterDetailPost(statusKey, html, accountType)
                }.fold(
                    onSuccess = { UiState.Success(it) },
                    onFailure = { UiState.Error(it) },
                )
            emit(state)
        }

    override fun searchStatus(query: String): RemoteLoader<UiTimelineV2> = notSupported()

    override fun searchUser(query: String): RemoteLoader<UiProfile> = notSupported()

    override fun discoverUsers(): RemoteLoader<UiProfile> = notSupported()

    override fun discoverStatuses(): RemoteLoader<UiTimelineV2> = loader(XhamsterEndpoint.BEST)

    override fun discoverHashtags(): RemoteLoader<UiHashtag> = notSupported()

    override fun following(userKey: MicroBlogKey): RemoteLoader<UiProfile> = notSupported()

    override fun fans(userKey: MicroBlogKey): RemoteLoader<UiProfile> = notSupported()

    override suspend fun profileTabs(userKey: MicroBlogKey): ImmutableList<ProfileTab> = persistentListOf()
}
