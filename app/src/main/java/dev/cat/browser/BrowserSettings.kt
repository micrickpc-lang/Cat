package dev.cat.browser

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.launch
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

internal enum class SettingsSection(val title: String, val summary: String) {
    Overview("Settings", ""),
    Privacy("Privacy and security", "Tracking protection and site data"),
    Search("Search engine", "Choose where Cat sends searches"),
    Appearance("Appearance", "System, light, or dark"),
    Tabs("Tabs", "Private tabs and session controls"),
    Performance("Performance", "Optical effects and rendering"),
    About("About Cat Browser", "App and engine versions"),
}

@Composable
internal fun SettingsScreen(section: SettingsSection, prefs: BrowserPreferencesState, colors: GlassColors,
                            effects: Boolean, onNavigate: (SettingsSection?) -> Unit,
                            store: BrowserPreferences? = null, browser: BrowserTabs? = null) {
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmTabs by remember { mutableStateOf(false) }
    var confirmSearch by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SearchEngine?>(null) }
    var removing by remember { mutableStateOf<SearchEngine?>(null) }
    val clearing = browser?.clearing == true
    val goBack = { onNavigate(SettingsSection.Overview.takeUnless { section == it }) }
    var gesture by remember { mutableFloatStateOf(0f) }
    val offset = animateFloatAsState(gesture, spring(stiffness = Spring.StiffnessMedium), label = "settings back")
    val travel = with(LocalDensity.current) { 24.dp.toPx() }

    fun write(operation: suspend BrowserPreferences.() -> Unit) {
        val target = store ?: return
        scope.launch {
            try {
                target.operation()
                status = null
            } catch (_: IOException) {
                status = "Cat could not save the preference. Try again."
            }
        }
    }

    PredictiveBackHandler(enabled = !clearing) { progress ->
        try {
            progress.collect { gesture = it.progress }
            goBack()
        } catch (_: CancellationException) {
            // A cancelled gesture returns the settings surface to its starting position.
        } finally {
            gesture = 0f
        }
    }

    Column(Modifier.fillMaxSize().background(colors.background).imePadding()
        .graphicsLayer { translationX = offset.value * travel }) {
        GlassChrome(colors, effects, Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(
                WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                ActionIcon(Glyph.Back, "Back from settings", colors, !clearing, goBack)
                Text(section.title, Modifier.padding(vertical = 13.dp), color = colors.ink,
                    style = MaterialTheme.typography.titleLarge)
            }
        }
        key(section) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(
                WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
                contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!prefs.available) Detail("Preferences unavailable", "Cat will wait for preferences before submitting searches.", colors)
                    status?.let { Text(it, color = colors.ink, style = MaterialTheme.typography.bodyMedium) }
                    when (section) {
                        SettingsSection.Overview -> SettingsSection.entries.drop(1).forEach { page ->
                            GlassCard(colors, effects) {
                                Row(Modifier.fillMaxWidth().clickable { onNavigate(page) }.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) { Detail(page.title, page.summary, colors) }
                                    BrowserGlyph(Glyph.Forward, colors.accent, Modifier.size(20.dp))
                                }
                            }
                        }
                        SettingsSection.Privacy -> {
                            GlassCard(colors, effects) {
                                DetailBlock("Private by default", "Each tab uses a separate storage context. Cat keeps no browsing or search history and starts fresh after restart.", colors)
                                DetailBlock("Site protection", "Gecko isolates websites in separate processes, blocks known trackers, partitions embedded site storage, and applies Mozilla Android fingerprinting protection and Global Privacy Control.", colors)
                                DetailBlock("Connections and permissions", "HTTPS and valid certificates are required. WebRTC, web push, notifications and site permission grants are disabled.", colors)
                            }
                            GlassCard(colors, effects) {
                                DetailBlock("Site data", "Closes every tab, then asks Gecko to clear cookies, site storage, caches, authentication sessions, and site permissions. Search and appearance settings stay. Android clipboard contents and data stored by websites are separate.", colors)
                                TextButton(onClick = { confirmClear = true }, enabled = !clearing) {
                                    Text(if (clearing) "Clearing browsing data…" else "Clear browsing data")
                                }
                            }
                        }
                        SettingsSection.Search -> {
                            Text("Google and other providers receive your submitted queries and may collect information under their own privacy policies. Cat stores no search history and sends no partial queries.",
                                color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                            GlassCard(colors, effects) {
                                Column(Modifier.selectableGroup()) {
                                    prefs.search.engines.forEach { engine ->
                                        val chosen = prefs.search.selected.id == engine.id
                                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Row(Modifier.weight(1f).selectable(chosen, enabled = prefs.available,
                                                role = Role.RadioButton, onClick = { write { selectEngine(engine.id) } })
                                                .padding(horizontal = 13.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically) {
                                                RadioButton(selected = chosen, onClick = null)
                                                Text(engine.name, Modifier.padding(start = 12.dp), color = colors.ink)
                                            }
                                            if (engine.id.startsWith("custom-")) {
                                                TextButton(onClick = { editing = engine; editor = true }) { Text("Edit") }
                                                ActionIcon(Glyph.Close, "Remove ${engine.name}", colors) { removing = engine }
                                            }
                                        }
                                    }
                                }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                TextButton(onClick = { editing = null; editor = true }, enabled = prefs.available) { Text("Add custom engine") }
                                TextButton(onClick = { confirmSearch = true }, enabled = prefs.available) { Text("Restore defaults") }
                            }
                        }
                        SettingsSection.Appearance -> GlassCard(colors, effects) {
                            Column(Modifier.selectableGroup()) {
                                Appearance.entries.forEach { mode ->
                                    val chosen = prefs.appearance == mode
                                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).selectable(chosen,
                                        enabled = prefs.available, role = Role.RadioButton,
                                        onClick = { write { setAppearance(mode) } }).padding(horizontal = 16.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        RadioButton(chosen, onClick = null)
                                        Text(mode.label, Modifier.padding(start = 12.dp), color = colors.ink)
                                    }
                                }
                            }
                        }
                        SettingsSection.Tabs -> GlassCard(colors, effects) {
                            DetailBlock("${browser?.tabs?.size ?: 3} private tabs open", "Touch and hold a tab to close it or close its neighbors. Site data is isolated per tab. Gecko can retain a closed tab’s inaccessible cookies in memory until the last private tab closes.", colors)
                            TextButton(onClick = { confirmTabs = true }, enabled = !clearing) { Text("Close all tabs") }
                        }
                        SettingsSection.Performance -> GlassCard(colors, effects) {
                            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Detail("Lightweight glass", "Use the drawn finish without shader refraction or blur. Cat also adapts to battery saver, low-memory devices, and increased system contrast.", colors)
                                }
                                Switch(prefs.lightweight, enabled = prefs.available,
                                    onCheckedChange = { enabled -> write { setLightweight(enabled) } })
                            }
                        }
                        SettingsSection.About -> GlassCard(colors, effects) {
                            DetailBlock("Cat Browser ${BuildConfig.VERSION_NAME}", "Mozilla GeckoView ${BuildConfig.GECKO_VERSION}", colors)
                            DetailBlock("Privacy limits", "Websites see your public IP address and can correlate accounts or fingerprinting signals. Cat does not provide anonymity.", colors)
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) GlassConfirmation("Clear browsing data?", "All private tabs will close. Cat will clear the listed site data from this app. This is not forensic erasure.",
        "Clear browsing data", colors, effects, { confirmClear = false }) {
        confirmClear = false
        browser?.clearBrowsingData { ok -> status = if (ok) "Browsing data cleared." else "Gecko reported a clearing error." }
    }
    if (confirmTabs) GlassConfirmation("Close all private tabs?", "Cat will end this private session and open a fresh tab.",
        "Close all tabs", colors, effects, { confirmTabs = false }) {
        confirmTabs = false
        browser?.closeAllTabs()
    }
    if (confirmSearch) GlassConfirmation("Restore search defaults?", "Google will become the default and custom search engines will be removed.",
        "Restore defaults", colors, effects, { confirmSearch = false }) {
        confirmSearch = false
        write { resetSearch() }
    }
    if (editor) EngineEditor(editing, colors, effects, onDismiss = { editor = false }) { name, template ->
        val id = editing?.id
        editor = false
        write { saveEngine(id, name, template) }
    }
    removing?.let { engine ->
        GlassConfirmation("Remove ${engine.name}?", "If this engine is your default, Cat will switch back to Google.",
            "Remove engine", colors, effects, { removing = null }) {
            removing = null
            write { removeEngine(engine.id) }
        }
    }
}

@Composable
private fun Detail(title: String, text: String, colors: GlassColors) {
    Text(title, color = colors.ink, style = MaterialTheme.typography.titleSmall)
    Text(text, Modifier.padding(top = 5.dp), color = colors.muted, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun DetailBlock(title: String, text: String, colors: GlassColors) {
    Column(Modifier.padding(16.dp)) { Detail(title, text, colors) }
}

@Composable
private fun EngineEditor(engine: SearchEngine?, colors: GlassColors, effects: Boolean, onDismiss: () -> Unit,
                         onSave: (String, String) -> Unit) {
    var name by remember { mutableStateOf(engine?.name.orEmpty()) }
    var template by remember { mutableStateOf(engine?.template.orEmpty()) }
    val valid = SearchEngine.validCustom(name.trim(), template.trim())
    GlassDialog(if (engine == null) "Add custom engine" else "Edit search engine", colors, effects, onDismiss) {
        Text("Use an HTTPS search URL with {query} inside one query parameter value.", color = colors.muted)
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
        OutlinedTextField(template, { template = it }, Modifier.fillMaxWidth(), label = { Text("HTTPS URL template") },
            supportingText = { Text("https://example.org/search?q={query}") })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text("Cancel") }
            TextButton(onClick = { onSave(name.trim(), template.trim()) }, enabled = valid) { Text("Save engine") }
        }
    }
}

@Composable
internal fun GlassConfirmation(title: String, description: String, action: String, colors: GlassColors, effects: Boolean,
                               onDismiss: () -> Unit, onConfirm: () -> Unit) {
    GlassDialog(title, colors, effects, onDismiss) {
        Text(description, color = colors.muted, style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text("Cancel") }
            TextButton(onClick = onConfirm) { Text(action) }
        }
    }
}

@Composable
private fun GlassDialog(title: String, colors: GlassColors, effects: Boolean, onDismiss: () -> Unit,
                        content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        GlassCard(colors, effects) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, color = colors.ink, style = MaterialTheme.typography.titleLarge)
                content()
            }
        }
    }
}

@Composable
internal fun GlassCard(colors: GlassColors, effects: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val energy = remember { mutableFloatStateOf(.9f) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(colors.background)
        .glassPanel(colors, effects, energy, radiusDp = 24, opaque = true), content = content)
}
