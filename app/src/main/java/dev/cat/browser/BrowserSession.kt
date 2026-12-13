package dev.cat.browser

import android.graphics.Bitmap
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.NavigationDelegate
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission
import org.mozilla.geckoview.WebRequestError
import java.net.URI

internal interface TabSummary {
    val id: Int
    val displayTitle: String
    val favicon: Bitmap?
}

internal interface AddressState {
    val location: String
    val canGoBack: Boolean
    val canGoForward: Boolean
    val progress: Int?
    val secureConnection: Boolean
}

@Stable
internal class BrowserSession(private val runtime: GeckoRuntime, override val id: Int) : TabSummary, AddressState {
    private var closed = false
    private var title by mutableStateOf("")
    private var attemptedIcon: String? = null
    var iconAddress by mutableStateOf<String?>(null)
        private set
    override var favicon by mutableStateOf<Bitmap?>(null)
        private set
    override var location by mutableStateOf("")
        private set
    var message by mutableStateOf<Int?>(null)
        private set
    override var canGoBack by mutableStateOf(false)
        private set
    override var canGoForward by mutableStateOf(false)
        private set
    override var progress by mutableStateOf<Int?>(null)
        private set
    private var verifiedOrigin by mutableStateOf<String?>(null)
    override val secureConnection: Boolean get() = verifiedOrigin != null && verifiedOrigin == originOf(location)
    val host: String get() = if (location.isEmpty()) "" else URI.create(location).host.orEmpty()
    override val displayTitle: String get() = title.ifBlank { host }
    var session by mutableStateOf<GeckoSession?>(null)
        private set

    private fun openPrivateSession(): GeckoSession {
        val session = GeckoSession(BrowserPrivacy.sessionSettings())
        session.navigationDelegate = object : NavigationDelegate {
            override fun onLoadRequest(
                session: GeckoSession,
                request: NavigationDelegate.LoadRequest,
            ): GeckoResult<AllowOrDeny> {
                if (!HttpsAddress.permitsNavigation(request.uri)) {
                    message = R.string.blocked_non_https
                    return GeckoResult.deny()
                }
                if (request.target == NavigationDelegate.TARGET_WINDOW_NEW) {
                    if (request.hasUserGesture) message = R.string.new_window_blocked
                    return GeckoResult.deny()
                }
                return GeckoResult.allow()
            }

            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<ContentPermission>,
                hasUserGesture: Boolean,
            ) {
                location = url?.takeIf(HttpsAddress::permitsNavigation).orEmpty()
                if (SiteIcons.addressFor(location) != attemptedIcon) {
                    favicon = null
                    attemptedIcon = null
                }
            }

            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                this@BrowserSession.canGoBack = canGoBack
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                this@BrowserSession.canGoForward = canGoForward
            }

            override fun onLoadError(
                session: GeckoSession,
                uri: String?,
                error: WebRequestError,
            ): GeckoResult<String>? {
                progress = null
                verifiedOrigin = null
                message = when {
                    error.code == WebRequestError.ERROR_HTTPS_ONLY -> R.string.secure_required
                    error.category == WebRequestError.ERROR_CATEGORY_SECURITY -> R.string.secure_error
                    error.category == WebRequestError.ERROR_CATEGORY_SAFEBROWSING -> R.string.safe_browsing_error
                    else -> R.string.load_error
                }
                return null
            }
        }
        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                message = null
                title = ""
                verifiedOrigin = null
                iconAddress = null
                progress = 0
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                if (this@BrowserSession.progress != null) this@BrowserSession.progress = progress
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                progress = null
                if (success) iconAddress = SiteIcons.addressFor(location)
            }

            override fun onSecurityChange(session: GeckoSession, securityInfo: GeckoSession.ProgressDelegate.SecurityInformation) {
                val info = securityInfo
                verifiedOrigin = if (info.isSecure && !info.isException &&
                    info.mixedModeActive != GeckoSession.ProgressDelegate.SecurityInformation.CONTENT_LOADED &&
                    info.mixedModePassive != GeckoSession.ProgressDelegate.SecurityInformation.CONTENT_LOADED) {
                    originOf(info.origin.orEmpty())
                } else null
            }
        }
        session.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onContentPermissionRequest(
                session: GeckoSession,
                perm: ContentPermission,
            ): GeckoResult<Int> = GeckoResult.fromValue(ContentPermission.VALUE_DENY)
        }
        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                this@BrowserSession.title = title.orEmpty().trim().take(256)
            }

            override fun onCrash(session: GeckoSession) = onContentProcessExit(session)

            override fun onKill(session: GeckoSession) = onContentProcessExit(session)
        }
        session.open(runtime)
        return session
    }

    fun submit(input: String, engine: SearchEngine?): Boolean {
        val url = when (val inputType = parseAddressInput(input)) {
            is AddressSubmission.Navigate -> inputType.url
            is AddressSubmission.Search -> engine?.searchUrl(inputType.query) ?: run {
                message = R.string.search_unavailable
                return false
            }
            AddressSubmission.Rejected -> {
                message = R.string.invalid_https
                return false
            }
            AddressSubmission.Empty -> return false
        }
        return load(url)
    }

    private fun load(input: String): Boolean {
        if (closed) return false
        val address = HttpsAddress.fromInput(input)
        if (address == null) {
            message = R.string.invalid_https
            return false
        }
        message = null
        verifiedOrigin = null
        val target = session?.takeIf { it.isOpen } ?: openPrivateSession().also { session = it }
        progress = 0
        target.loadUri(address)
        return true
    }

    fun goBack() {
        message = null
        session?.goBack()
    }

    fun goForward() {
        message = null
        session?.goForward()
    }

    fun reloadOrStop() {
        val target = session ?: return
        if (progress != null) {
            target.stop()
            progress = null
        } else if (target.isOpen && location.isNotEmpty()) {
            message = null
            target.reload()
        }
    }

    fun requestFavicon() {
        val address = iconAddress ?: return
        if (closed || address == attemptedIcon) return
        attemptedIcon = address
        val owner = session ?: return
        SiteIcons.load(runtime, address) { bitmap ->
            if (!closed && session === owner && attemptedIcon == address) favicon = bitmap
        }
    }

    fun dismissMessage() {
        message = null
    }

    fun close() {
        if (closed) return
        closed = true
        favicon = null
        iconAddress = null
        session?.let(::discardSession)
        session = null
    }

    private fun discardSession(session: GeckoSession) {
        if (session.isOpen) session.close()
        runtime.storageController.clearDataForSessionContext(checkNotNull(session.settings.contextId))
    }

    private fun onContentProcessExit(exited: GeckoSession) {
        discardSession(exited)
        if (exited !== session) return
        session = null
        location = ""
        title = ""
        verifiedOrigin = null
        favicon = null
        attemptedIcon = null
        iconAddress = null
        canGoBack = false
        canGoForward = false
        progress = null
        message = R.string.web_process_closed
    }

    private fun originOf(value: String): String? {
        if (!HttpsAddress.permitsNavigation(value)) return null
        val url = URI.create(value)
        val port = if (url.port == -1) 443 else url.port
        return "${url.host.lowercase()}:$port"
    }
}
