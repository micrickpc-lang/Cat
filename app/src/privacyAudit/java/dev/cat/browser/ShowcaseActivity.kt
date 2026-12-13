package dev.cat.browser

import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.core.view.WindowCompat

/** Allows screenshot capture of shared Compose surfaces using fixed, synthetic data in the audit APK. */
class ShowcaseActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val dark = intent.getBooleanExtra("dark", false)
        val scene = intent.getStringExtra("scene")
        val section = when (scene) {
            "privacy" -> SettingsSection.Privacy
            "search" -> SettingsSection.Search
            "settings" -> SettingsSection.Overview
            else -> null
        }
        val populated = scene == "tabs" || scene == "menu"
        val tabs = if (populated) listOf(ExampleTab(1, "Field notes"), ExampleTab(2, "Typography"),
            ExampleTab(3, "New tab")) else listOf(ExampleTab(1, "New tab"))
        val selected = if (scene == "menu") 1 else tabs.last().id
        val address = ExampleAddress(if (scene == "menu") "https://example.org/" else "")
        val prefs = BrowserPreferencesState()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
        setContent {
            BrowserTheme(dark) { colors ->
                val effects = useGlassEffects()
                if (section != null) {
                    SettingsScreen(section, prefs, colors, effects, onNavigate = { finish() })
                } else {
                    Column(Modifier.fillMaxSize().background(colors.background)) {
                        BrowserChrome(tabs, selected, address, colors, effects, remember { FocusRequester() },
                            onSubmit = { false }, onBack = {}, onForward = {}, onReload = {}, onSelect = {},
                            onClose = {}, onCloseOthers = {}, onNew = {}, onCloseAll = {},
                            onSettings = {}, onCopy = {}, onShare = {}, menuInitiallyOpen = scene == "menu")
                        Column(Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(
                            WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
                            NewTabPage(prefs, colors, effects, onSubmit = { false })
                        }
                    }
                }
            }
        }
    }

    private data class ExampleTab(override val id: Int, override val displayTitle: String) : TabSummary {
        override val favicon: Bitmap? = null
    }

    private data class ExampleAddress(override val location: String) : AddressState {
        override val canGoBack = false
        override val canGoForward = false
        override val progress: Int? = null
        override val secureConnection = location.isNotEmpty()
    }
}
