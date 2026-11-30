package dev.dimension.flare.data.network.xhamster

import dev.dimension.flare.model.MicroBlogKey

internal const val XHAMSTER_HOST: String = "www.xhamster.com"
internal const val XHAMSTER_BASE_URL: String = "https://$XHAMSTER_HOST"
internal const val XHAMSTER_TERMS_URL: String = "$XHAMSTER_BASE_URL/information/terms"

/**
 * The desktop site embeds every listing into `<script id="initials-script">` as
 * `window.initials = {...}`. A mobile UA gets a different layout without it, so the
 * desktop UA is part of the data contract, not a cosmetic choice.
 */
internal const val XHAMSTER_USER_AGENT: String =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/131.0.0.0 Safari/537.36"

/** Listing and media endpoints reject requests without a site Referer. */
internal const val XHAMSTER_REFERER: String = "$XHAMSTER_BASE_URL/"

/**
 * Endpoint layout. Search paginates with `?page=N`; listing routes embed the page in the
 * path. Keep every route here so a site change stays a one-file edit.
 */
internal object XhamsterEndpoint {
    const val NEWEST: String = "$XHAMSTER_BASE_URL/newest"
    const val BEST: String = "$XHAMSTER_BASE_URL/best"
    const val SEARCH: String = "$XHAMSTER_BASE_URL/search"

    fun listing(
        base: String,
        page: Int,
    ): String = if (page <= 1) base else "$base/$page"

    fun search(
        query: String,
        page: Int,
    ): String = "$SEARCH?q=$query" + if (page <= 1) "" else "&page=$page"

    /** Video pages are addressed by the path stored in the key id. */
    fun page(key: MicroBlogKey): String = XHAMSTER_BASE_URL + "/" + key.id.trimStart('/')

    /** Paging keys are one-based page numbers. */
    fun pageFromKey(
        key: String?,
        fallback: Int = 1,
    ): Int = key?.toIntOrNull()?.takeIf { it > 0 } ?: fallback
}
