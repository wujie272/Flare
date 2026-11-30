package dev.dimension.flare.data.platform

import dev.dimension.flare.data.datasource.guest.xhamster.GuestXhamsterDataSource
import dev.dimension.flare.data.datasource.microblog.MicroblogDataSource
import dev.dimension.flare.data.datasource.xhamster.XhamsterDataSource
import dev.dimension.flare.data.model.tab.TimelineSpec
import dev.dimension.flare.data.network.xhamster.XHAMSTER_HOST
import dev.dimension.flare.data.network.xhamster.XHAMSTER_PLATFORM_ID
import dev.dimension.flare.model.AccountType
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.model.PlatformDataSourceContext
import dev.dimension.flare.model.PlatformDeepLink
import dev.dimension.flare.model.PlatformMetadata
import dev.dimension.flare.model.PlatformSpec
import dev.dimension.flare.ui.model.UiIcon
import dev.dimension.flare.ui.model.asType
import dev.dimension.flare.ui.presenter.login.LoginPlatformProvider
import dev.dimension.flare.ui.presenter.login.XhamsterLoginProvider
import dev.dimension.flare.ui.route.DeeplinkRoute
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.serialization.Serializable
import kotlin.native.HiddenFromObjC

/**
 * xHamster integration.
 *
 * Listings, single-video detail and cookie login are wired. Search, profiles, relations
 * and mutations are intentionally absent: [XhamsterDataSource] answers `notSupported()`
 * for them so no dead UI entry appears.
 */
@HiddenFromObjC
public data object XhamsterPlatformSpec :
    PlatformSpec,
    LoginPlatformProvider by XhamsterLoginProvider {
    override val platformId: String = XHAMSTER_PLATFORM_ID

    override val metadata: PlatformMetadata =
        PlatformMetadata(
            displayName = "xHamster",
            icon = UiIcon.Xhamster.asType(),
            agentAliases = listOf("xh", "xhamster"),
        )

    override val order: Int = 80

    override val timelineSpecs: ImmutableList<TimelineSpec<out TimelineSpec.Data>> =
        persistentListOf(
            CommonTimelineSpecs.home,
            CommonTimelineSpecs.discover,
        )

    override fun deepLinks(accountKey: MicroBlogKey): ImmutableList<PlatformDeepLink<*>> =
        persistentListOf(
            PlatformDeepLink(
                uriPattern = "https://$XHAMSTER_HOST/videos/{slug}",
                serializer = XhamsterVideoDeepLink.serializer(),
                callback = { data ->
                    DeeplinkRoute.Status.Detail(
                        statusKey = MicroBlogKey(id = "/videos/${data.slug}", host = XHAMSTER_HOST),
                        accountType = AccountType.Specific(accountKey),
                    )
                },
            ),
        )

    override fun createDataSource(context: PlatformDataSourceContext): MicroblogDataSource =
        XhamsterDataSource(
            accountKey = context.accountKey,
            credentialFlow = context.credentialFlow(XhamsterCredential.serializer()),
        )

    override fun guestDataSource(
        host: String,
        locale: String,
    ): MicroblogDataSource = GuestXhamsterDataSource(host = host.ifBlank { XHAMSTER_HOST })
}

@Serializable
private data class XhamsterVideoDeepLink(
    val slug: String,
)
