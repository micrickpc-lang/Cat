package dev.cat.browser

import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.view.contentcapture.ContentCaptureManager
import android.view.inputmethod.EditorInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.core.view.WindowCompat

class MainActivity : ComponentActivity() {
    private lateinit var browser: BrowserTabs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            @Suppress("DEPRECATION") // Explicit opt-out on Android versions before API 37.
            getSystemService(ContentCaptureManager::class.java)?.setContentCaptureEnabled(false)
        }

        browser = BrowserPrivacy.openBrowser(this)
        val store = BrowserPreferences(this)
        setContent {
            val preferences by store.state.collectAsState(initial = BrowserPreferencesState(available = false))
            val dark = when (preferences.appearance) {
                Appearance.System -> isSystemInDarkTheme()
                Appearance.Light -> false
                Appearance.Dark -> true
            }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            BrowserTheme(dark) { glass ->
                InterceptPlatformTextInput(NoKeyboardLearning) {
                    BrowserScreen(browser, preferences, store, glass, onExit = ::finish)
                }
            }
        }
    }

    override fun onDestroy() {
        BrowserPrivacy.closeBrowser(browser)
        super.onDestroy()
    }
}

private val NoKeyboardLearning = PlatformTextInputInterceptor { request, next ->
    next.startInputMethod(PlatformTextInputMethodRequest { editorInfo ->
        request.createInputConnection(editorInfo).also {
            editorInfo.imeOptions = editorInfo.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }
    })
}
