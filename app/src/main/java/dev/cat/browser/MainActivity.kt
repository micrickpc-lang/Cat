package dev.cat.browser

import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.view.contentcapture.ContentCaptureManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme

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
        setContent {
            val dark = isSystemInDarkTheme()
            val glass = GlassColors.forTheme(dark)
            val scheme = if (dark) {
                darkColorScheme(primary = glass.accent, surface = glass.background, onSurface = glass.ink)
            } else {
                lightColorScheme(primary = glass.accent, surface = glass.background, onSurface = glass.ink)
            }
            MaterialTheme(colorScheme = scheme) {
                BrowserScreen(browser, glass, onExit = ::finish)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        browser.selected.setVisible(true)
    }

    override fun onStop() {
        browser.selected.setVisible(false)
        super.onStop()
    }

    override fun onDestroy() {
        BrowserPrivacy.closeBrowser(browser)
        super.onDestroy()
    }
}
