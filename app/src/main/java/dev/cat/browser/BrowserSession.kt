package dev.cat.browser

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

internal class BrowserSession(private val runtime: GeckoRuntime) {
    var location by mutableStateOf("")
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var canGoBack by mutableStateOf(false)
        private set
    var session by mutableStateOf(openPrivateSession())
        private set

    private fun openPrivateSession(): GeckoSession {
        val session = GeckoSession(BrowserPrivacy.sessionSettings())
        session.navigationDelegate = object : NavigationDelegate {
            override fun onLoadRequest(
                session: GeckoSession,
                request: NavigationDelegate.LoadRequest,
            ): GeckoResult<AllowOrDeny> {
                if (!HttpsAddress.permitsNavigation(request.uri)) {
                    message = "Cat blocked a navigation outside HTTPS."
                    return GeckoResult.deny()
                }
                if (request.target == NavigationDelegate.TARGET_WINDOW_NEW) {
                    if (request.hasUserGesture) message = "This link asked to open a new window."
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
            }

            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                this@BrowserSession.canGoBack = canGoBack
            }

            override fun onLoadError(
                session: GeckoSession,
                uri: String?,
                error: WebRequestError,
            ): GeckoResult<String>? {
                message = when {
                    error.code == WebRequestError.ERROR_HTTPS_ONLY -> "A secure connection is required."
                    error.category == WebRequestError.ERROR_CATEGORY_SECURITY -> "The secure connection failed."
                    error.category == WebRequestError.ERROR_CATEGORY_SAFEBROWSING -> "Safe Browsing blocked this page."
                    else -> "The page could not be loaded."
                }
                return null
            }
        }
        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                message = null
            }
        }
        session.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onContentPermissionRequest(
                session: GeckoSession,
                perm: ContentPermission,
            ): GeckoResult<Int> = GeckoResult.fromValue(ContentPermission.VALUE_DENY)
        }
        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onCrash(session: GeckoSession) = onContentProcessExit(session)

            override fun onKill(session: GeckoSession) = onContentProcessExit(session)
        }
        session.open(runtime)
        return session
    }

    fun load(input: String): Boolean {
        val address = HttpsAddress.fromInput(input)
        if (address == null) {
            message = "Enter a valid HTTPS address."
            return false
        }
        if (!session.isOpen) session = openPrivateSession()
        message = null
        session.loadUri(address)
        return true
    }

    fun goBack() {
        message = null
        session.goBack()
    }

    fun dismissMessage() {
        message = null
    }

    fun close() {
        discardSession(session)
    }

    private fun discardSession(session: GeckoSession) {
        if (session.isOpen) session.close()
        runtime.storageController.clearDataForSessionContext(checkNotNull(session.settings.contextId))
    }

    private fun onContentProcessExit(exited: GeckoSession) {
        discardSession(exited)
        if (exited !== session) return
        location = ""
        canGoBack = false
        message = "The web process closed. Enter an address to start again."
    }
}
