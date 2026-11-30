package dev.dimension.flare.ui.presenter.login

import dev.dimension.flare.data.network.xhamster.XHAMSTER_BASE_URL
import dev.dimension.flare.data.network.xhamster.XHAMSTER_HOST
import dev.dimension.flare.data.network.xhamster.XHAMSTER_PLATFORM_ID
import dev.dimension.flare.data.network.xhamster.XHAMSTER_TERMS_URL
import dev.dimension.flare.data.network.xhamster.XhamsterPlatformDetector
import dev.dimension.flare.data.platform.XhamsterCredential
import dev.dimension.flare.data.platform.XhamsterPlatformSpec
import dev.dimension.flare.data.repository.AccountService
import dev.dimension.flare.data.repository.addAccount
import dev.dimension.flare.di.koinInject
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.model.PlatformMetadata
import dev.dimension.flare.model.RecommendedInstance
import dev.dimension.flare.ui.model.UiAccount
import dev.dimension.flare.ui.model.UiInstance
import dev.dimension.flare.ui.model.UiInstanceMetadata
import dev.dimension.flare.ui.model.UiStrings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

private const val LOGIN_ACTION = "login"

/**
 * Session login through the site's own page.
 *
 * There is no password endpoint worth emulating: the site hands the browser its session
 * cookies, so the Host opens a WebView, the user signs in normally, and we keep the
 * resulting cookie header. Nothing but the cookie string leaves the WebView.
 */
public data object XhamsterLoginProvider : LoginPlatformProvider {
    override val platformId: String = XHAMSTER_PLATFORM_ID

    override val metadata: PlatformMetadata
        get() = XhamsterPlatformSpec.metadata

    override val detector: PlatformDetector = XhamsterPlatformDetector

    override val methods: List<LoginMethodSpec> =
        listOf(
            LoginMethodSpec(
                type = LoginMethodType.WebCookie,
                title = UiStrings.WebCookieLogin,
            ),
        )

    override fun agreementUrl(host: String): String? = XHAMSTER_TERMS_URL

    override suspend fun recommendInstances(): List<RecommendedInstance> =
        listOf(
            RecommendedInstance(
                instance =
                    UiInstance(
                        name = "xHamster",
                        description = null,
                        iconUrl = null,
                        domain = XHAMSTER_HOST,
                        platformId = XHAMSTER_PLATFORM_ID,
                        bannerUrl = null,
                        usersCount = 0,
                        platformDisplayName = "xHamster",
                    ),
            ),
        )

    override suspend fun instanceMetadata(host: String): UiInstanceMetadata =
        throw UnsupportedOperationException("$platformId does not expose instance metadata")

    override fun createHandler(context: LoginContext): LoginMethodHandler {
        require(context.methodType == LoginMethodType.WebCookie) {
            "Unsupported xHamster login method: ${context.methodType}"
        }
        return XhamsterWebCookieLoginHandler(context)
    }
}

private class XhamsterWebCookieLoginHandler(
    private val context: LoginContext,
) : LoginMethodHandler {
    private val accountService: AccountService by koinInject()
    private val mutableState = MutableStateFlow(loginState())
    private val mutableEffects = MutableSharedFlow<LoginEffect>(extraBufferCapacity = 1)

    override val state: StateFlow<LoginFlowState> = mutableState
    override val effects: Flow<LoginEffect> = mutableEffects

    override fun updateField(
        id: String,
        value: String,
    ) = Unit

    override suspend fun perform(actionId: String) {
        if (actionId != LOGIN_ACTION) return
        mutableEffects.emit(
            LoginEffect.OpenWebCookieLogin(
                url = "$XHAMSTER_BASE_URL/",
                probes =
                    listOf(
                        LoginCookieProbe(
                            url = "$XHAMSTER_BASE_URL/",
                            captureAll = true,
                        ),
                    ),
            ),
        )
    }

    override suspend fun checkCookies(snapshot: LoginCookieSnapshot): Boolean {
        if (mutableState.value.loading) return false
        val header = snapshot.cookieHeaderOrNull() ?: return false
        if (!canResume(header)) return false
        resume(header)
        return true
    }

    override suspend fun resume(value: String) {
        if (mutableState.value.loading) return
        mutableState.value = loginState(loading = true)
        runCatching {
            val cookie = value.trim()
            require(cookie.isNotBlank()) { "Cookie is empty" }
            // The site has no public identity endpoint; fall back to a stable per-install id
            // so re-login refreshes the same account instead of adding a second one.
            val userId = cookie.userIdentifier() ?: DEFAULT_ACCOUNT_ID
            val accountKey = MicroBlogKey(id = userId, host = XHAMSTER_HOST)
            context.requireReloginAccount(accountKey)
            accountService.addAccount(
                UiAccount(
                    accountKey = accountKey,
                    platformId = XHAMSTER_PLATFORM_ID,
                    platformDisplayName = "xHamster",
                ),
                credential = XhamsterCredential(cookie = cookie, userId = userId),
            )
            context.onSuccess()
        }.onFailure { error ->
            if (error is CancellationException) throw error
            mutableState.value = loginState(error = error.message)
        }
    }

    override fun canResume(value: String): Boolean = value.contains('=')

    override fun clear() {
        mutableState.value = loginState()
    }

    private fun loginState(
        loading: Boolean = false,
        error: String? = null,
    ): LoginFlowState =
        LoginFlowState(
            actions =
                listOf(
                    LoginAction(
                        id = LOGIN_ACTION,
                        label = UiStrings.Login,
                        enabled = !loading,
                    ),
                ),
            loading = loading,
            error = error,
        )

    private companion object {
        const val DEFAULT_ACCOUNT_ID: String = "me"
    }
}

private fun LoginCookieSnapshot.cookieHeaderOrNull(): String? =
    rawHeader?.takeIf { it.isNotBlank() }
        ?: values
            .distinctBy { it.name }
            .joinToString("; ") { "${it.name}=${it.value}" }
            .takeIf { it.isNotBlank() }

/** Cookie names that carry the account identity when the site sets one. */
private val ID_COOKIE_NAMES: List<String> = listOf("user_id", "userId", "uid", "u_id")

private fun String.userIdentifier(): String? {
    val cookies = split(';').map { it.trim() }
    return ID_COOKIE_NAMES.firstNotNullOfOrNull { name ->
        cookies
            .firstOrNull { it.startsWith("$name=", ignoreCase = true) }
            ?.substringAfter('=')
            ?.takeIf { it.isNotBlank() }
    }
}
