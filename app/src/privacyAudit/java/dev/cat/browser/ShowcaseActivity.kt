package dev.cat.browser

import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.core.view.WindowCompat

/** Allows screenshot capture of shared Compose surfaces using fixed, synthetic data in the audit APK. */
class ShowcaseActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val dark = intent.getBooleanExtra("dark", false)
        val effects = !intent.getBooleanExtra("solid", false)
        val fallback = intent.getBooleanExtra("fallback", false)
        val language = if (intent.getBooleanExtra("russian", false)) AppLanguage.Russian else AppLanguage.English
        val scene = intent.getStringExtra("scene")
        val section = when (scene) {
            "privacy" -> SettingsSection.Privacy
            "search" -> SettingsSection.Search
            "settings" -> SettingsSection.Overview
            "appearance" -> SettingsSection.Appearance
            else -> null
        }
        val tabs = listOf(ExampleTab(1, "Google"), ExampleTab(2, ""), ExampleTab(3, "YouTube"))
        val selected = if (scene == "menu") 1 else 2
        val address = ExampleAddress(if (scene == "menu") "https://example.org/" else "")
        val prefs = BrowserPreferencesState(lightweight = !effects)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
        setContent {
            BrowserLanguage(language) {
            BrowserTheme(dark) { colors ->
                val hardware = LocalHardwareGlass.current
                CompositionLocalProvider(LocalHardwareGlass provides (hardware && !fallback)) {
                if (section != null) {
                    SettingsScreen(section, prefs, colors, effects, onNavigate = { finish() })
                } else {
                    Box(Modifier.fillMaxSize()) {
                    GlassBackdrop(colors, effects, Modifier.matchParentSize())
                    Column(Modifier.fillMaxSize()) {
                        BrowserChrome(tabs, selected, address, colors, effects, remember { FocusRequester() },
                            onSubmit = { false }, onBack = {}, onForward = {}, onReload = {}, onSelect = {},
                            onClose = {}, onCloseOthers = {}, onNew = {}, onCloseAll = {},
                            onSettings = {}, onCopy = {}, onShare = {}, menuInitiallyOpen = scene == "menu", backdrop = false)
                        Column(Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(
                            WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
                            NewTabPage(prefs, colors, effects, onSubmit = { false }, onSettings = {}, tabCount = tabs.size)
                        }
                    }
                    }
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
