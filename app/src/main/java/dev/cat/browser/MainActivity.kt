package dev.cat.browser

import android.os.Build
import android.os.Bundle
import android.content.res.Configuration
import android.view.View
import android.view.WindowManager
import android.view.contentcapture.ContentCaptureManager
import android.view.inputmethod.EditorInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.core.view.WindowCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import java.util.Locale

class MainActivity : ComponentActivity() {
    private lateinit var browser: BrowserTabs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 35) voteForImeFrames(window.decorView)
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            @Suppress("DEPRECATION") // Explicit opt-out on Android versions before API 37.
            getSystemService(ContentCaptureManager::class.java)?.setContentCaptureEnabled(false)
        }

        browser = BrowserPrivacy.openBrowser(this)
        val store = BrowserPreferences(this)
        setContent {
            val preferences by store.state.collectAsState(initial = BrowserPreferencesState(available = false))
            val dark = preferences.appearance.dark(isSystemInDarkTheme())
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
                if (preferences.available) BrowserPrivacy.applyWebsiteAppearance(preferences.websiteAppearance.resolve(dark))
            }
            BrowserLanguage(preferences.language) {
                BrowserTheme(dark) { glass ->
                    InterceptPlatformTextInput(NoKeyboardLearning) {
                        BrowserScreen(browser, preferences, store, glass, onExit = ::finish)
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        BrowserPrivacy.closeBrowser(browser)
        super.onDestroy()
    }
}

@Composable
internal fun BrowserLanguage(language: AppLanguage, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val resources = remember(context, configuration, language) {
        // Override only Android UI resources. GeckoView's process locales feed Accept-Language.
        language.tag?.let {
            context.createConfigurationContext(Configuration(configuration).apply { setLocale(Locale.forLanguageTag(it)) })
                .resources
        } ?: context.resources
    }
    CompositionLocalProvider(LocalResources provides resources, content = content)
}

private val NoKeyboardLearning = PlatformTextInputInterceptor { request, next ->
    next.startInputMethod(PlatformTextInputMethodRequest { editorInfo ->
        request.createInputConnection(editorInfo).also {
            editorInfo.imeOptions = editorInfo.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }
    })
}

@androidx.annotation.RequiresApi(35)
private fun voteForImeFrames(window: View) {
    val transitions = mutableSetOf<WindowInsetsAnimationCompat>()
    ViewCompat.setWindowInsetsAnimationCallback(window, object : WindowInsetsAnimationCompat.Callback(
        DISPATCH_MODE_CONTINUE_ON_SUBTREE,
    ) {
        override fun onPrepare(animation: WindowInsetsAnimationCompat) {
            if (animation.typeMask and WindowInsetsCompat.Type.ime() != 0) {
                transitions.add(animation)
                window.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_HIGH)
            }
        }

        override fun onProgress(insets: WindowInsetsCompat, runningAnimations: List<WindowInsetsAnimationCompat>) = insets

        override fun onEnd(animation: WindowInsetsAnimationCompat) {
            if (transitions.remove(animation) && transitions.isEmpty()) {
                window.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT)
            }
        }
    })
}
