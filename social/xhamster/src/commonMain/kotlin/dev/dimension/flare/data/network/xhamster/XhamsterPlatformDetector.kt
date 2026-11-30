package dev.dimension.flare.data.network.xhamster

import dev.dimension.flare.ui.presenter.login.NodeDetection
import dev.dimension.flare.ui.presenter.login.PlatformDetector

/**
 * Recognises the site's own hostnames.
 *
 * Only the canonical hosts are claimed: mirror domains are deliberately not matched so a
 * pasted foreign host is never silently routed into this platform.
 */
internal data object XhamsterPlatformDetector : PlatformDetector {
    private val hosts =
        setOf(
            "www.xhamster.com",
            "xhamster.com",
            "www.xhamster2.com",
            "www.xhamster.desi",
        )

    override val priority: Int = 95

    override suspend fun detect(host: String): NodeDetection? {
        val normalized = host.trim().trimEnd('/').lowercase()
        if (normalized !in hosts) return null
        return NodeDetection(
            host = XHAMSTER_HOST,
            software = "xHamster",
            compatibleMode = false,
        )
    }
}
