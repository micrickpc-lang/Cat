package dev.cat.browser

import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.view.contentcapture.ContentCaptureManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.mozilla.geckoview.GeckoView

class MainActivity : ComponentActivity() {
    private lateinit var browser: BrowserTabs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            @Suppress("DEPRECATION") // Explicit opt-out on Android versions before API 37.
            getSystemService(ContentCaptureManager::class.java)?.setContentCaptureEnabled(false)
        }

        browser = BrowserPrivacy.openBrowser(this)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                BrowserScreen(browser.selected, onExit = ::finish)
            }
        }
    }

    override fun onDestroy() {
        BrowserPrivacy.closeBrowser(browser)
        super.onDestroy()
    }
}

@Composable
private fun BrowserScreen(browser: BrowserSession, onExit: () -> Unit) {
    val focusManager = LocalFocusManager.current
    var editing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    val submit = {
        if (browser.load(if (editing) draft else browser.location)) focusManager.clearFocus()
    }

    BackHandler {
        if (browser.canGoBack) browser.goBack() else onExit()
    }
    Scaffold { insets ->
        Column(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets).imePadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(enabled = browser.canGoBack, onClick = browser::goBack) { Text("Back") }
                OutlinedTextField(
                    value = if (editing) draft else browser.location,
                    onValueChange = { draft = it },
                    modifier = Modifier.weight(1f).onFocusChanged { focus ->
                        if (focus.isFocused && !editing) draft = browser.location
                        editing = focus.isFocused
                    },
                    singleLine = true,
                    label = { Text("HTTPS address") },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Go,
                        autoCorrectEnabled = false,
                    ),
                    keyboardActions = KeyboardActions(onGo = { submit() }),
                )
                TextButton(onClick = submit) { Text("Go") }
            }
            browser.message?.let { message ->
                Surface(color = MaterialTheme.colorScheme.errorContainer) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(message, Modifier.weight(1f))
                        TextButton(onClick = browser::dismissMessage) { Text("Dismiss") }
                    }
                }
            }
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f),
                factory = { context ->
                    GeckoView(context).apply {
                        isSaveEnabled = false
                        isSaveFromParentEnabled = false
                        setAutofillEnabled(false)
                    }
                },
                onRelease = { it.releaseSession() },
                update = { view ->
                    if (view.session !== browser.session) {
                        view.releaseSession()
                        view.setSession(browser.session)
                    }
                },
            )
        }
    }
}
