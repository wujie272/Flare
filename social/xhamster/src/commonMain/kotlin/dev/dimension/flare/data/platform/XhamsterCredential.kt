package dev.dimension.flare.data.platform

import kotlinx.serialization.Serializable

/**
 * Browser session captured from the login WebView.
 *
 * The site has no public API, so [cookie] is the whole authentication: a raw
 * `name=value; name2=value2` header value. [userId] is only an optimisation for
 * building keys; it is re-read from the page when blank.
 */
@Serializable
internal data class XhamsterCredential(
    val cookie: String = "",
    val userId: String = "",
    val userName: String = "",
) {
    val isLoggedIn: Boolean get() = cookie.isNotBlank()
}
