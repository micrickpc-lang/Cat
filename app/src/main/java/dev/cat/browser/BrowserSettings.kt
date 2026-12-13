package dev.cat.browser

import androidx.activity.compose.PredictiveBackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.height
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.launch
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

internal enum class SettingsSection(@StringRes val title: Int, val glyph: Glyph) {
    Overview(R.string.settings, Glyph.Menu),
    Search(R.string.search_engine, Glyph.Search),
    Privacy(R.string.privacy, Glyph.Shield),
    Appearance(R.string.appearance, Glyph.Moon),
    Tabs(R.string.tabs, Glyph.Tabs),
    Performance(R.string.performance, Glyph.Speed),
    BrowsingData(R.string.browsing_data, Glyph.Trash),
    About(R.string.about, Glyph.Cat),
}

@Composable
internal fun SettingsScreen(section: SettingsSection, prefs: BrowserPreferencesState, colors: GlassColors,
                            effects: Boolean, onNavigate: (SettingsSection?) -> Unit,
                            store: BrowserPreferences? = null, browser: BrowserTabs? = null) {
    val scope = rememberCoroutineScope()
    var status by remember { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmTabs by remember { mutableStateOf(false) }
    var confirmSearch by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SearchEngine?>(null) }
    var removing by remember { mutableStateOf<SearchEngine?>(null) }
    val clearing = browser?.clearing == true
    val goBack = { onNavigate(SettingsSection.Overview.takeUnless { section == it }) }
    var gesture by remember { mutableFloatStateOf(0f) }
    val offset = animateFloatAsState(gesture, GlassMotion.move, label = "settings back")
    val travel = with(LocalDensity.current) { 24.dp.toPx() }

    fun write(operation: suspend BrowserPreferences.() -> Unit) {
        val target = store ?: return
        scope.launch {
            try {
                target.operation()
                status = 0
            } catch (_: IOException) {
                status = R.string.could_not_save
            }
        }
    }

    PredictiveBackHandler(enabled = !clearing) { progress ->
        try {
            progress.collect { gesture = it.progress }
            goBack()
        } catch (_: CancellationException) {
            // Return the settings sheet to its original position.
        } finally {
            gesture = 0f
        }
    }

    Box(Modifier.fillMaxSize().graphicsLayer { translationX = offset.value * travel }) {
        GlassBackdrop(colors, effects, Modifier.matchParentSize())
        Column(Modifier.fillMaxSize().imePadding()) {
            Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(
                WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .heightIn(min = 60.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                ActionIcon(Glyph.Back, stringResource(R.string.back_settings), colors, !clearing, onClick = goBack)
                Text(stringResource(section.title), Modifier.padding(start = 4.dp, end = 12.dp), color = colors.ink,
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            }
            key(section) {
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)), contentAlignment = Alignment.TopCenter) {
                    Column(Modifier.widthIn(max = 570.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(horizontal = 19.dp, vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                        if (!prefs.available) Detail(R.string.preferences_unavailable, R.string.wait_preferences, colors)
                        if (status != 0) Text(stringResource(status), color = colors.ink)
                        when (section) {
                            SettingsSection.Overview -> {
                                GlassCard(colors, effects) {
                                    SettingsLink(SettingsSection.Search, colors, prefs.search.selected.name,
                                        badge = prefs.search.selected.name,
                                        branded = !prefs.search.selected.id.startsWith("custom-")) { onNavigate(SettingsSection.Search) }
                                }
                                GlassCard(colors, effects) {
                                    val group = listOf(SettingsSection.Privacy, SettingsSection.Appearance,
                                        SettingsSection.Tabs, SettingsSection.Performance, SettingsSection.BrowsingData)
                                    group.forEachIndexed { index, page ->
                                        if (index != 0) RowDivider(colors)
                                        val summary = if (page == SettingsSection.Appearance) stringResource(prefs.appearance.label) else null
                                        SettingsLink(page, colors, summary) { onNavigate(page) }
                                    }
                                }
                                GlassCard(colors, effects) {
                                    SettingsLink(SettingsSection.About, colors, stringResource(R.string.version, BuildConfig.VERSION_NAME)) {
                                        onNavigate(SettingsSection.About)
                                    }
                                }
                            }
                            SettingsSection.Privacy, SettingsSection.BrowsingData -> {
                                if (section == SettingsSection.Privacy) GlassCard(colors, effects) {
                                    DetailBlock(R.string.private_default, R.string.private_default_help, colors)
                                    RowDivider(colors)
                                    DetailBlock(R.string.site_protection, R.string.site_protection_help, colors)
                                    RowDivider(colors)
                                    DetailBlock(R.string.connections, R.string.connections_help, colors)
                                }
                                GlassCard(colors, effects) {
                                    DetailBlock(R.string.site_data, R.string.site_data_help, colors)
                                    TextButton(onClick = { confirmClear = true }, enabled = !clearing) {
                                        Text(stringResource(if (clearing) R.string.clearing_data else R.string.clear_data))
                                    }
                                }
                            }
                            SettingsSection.Search -> {
                                GlassCard(colors, effects) {
                                    Column(Modifier.selectableGroup()) {
                                        prefs.search.engines.forEachIndexed { index, engine ->
                                            if (index != 0) RowDivider(colors)
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                ChoiceRow(engine.name, prefs.search.selected.id == engine.id, colors,
                                                    prefs.available, Modifier.weight(1f), badge = engine.name,
                                                    branded = !engine.id.startsWith("custom-")) {
                                                    write { selectEngine(engine.id) }
                                                }
                                                if (engine.id.startsWith("custom-")) {
                                                    TextButton(onClick = { editing = engine; editor = true }) { Text(stringResource(R.string.edit)) }
                                                    ActionIcon(Glyph.Close, stringResource(R.string.remove_named, engine.name), colors) { removing = engine }
                                                }
                                            }
                                        }
                                    }
                                }
                                GlassCard(colors, effects) {
                                    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp)
                                        .clickable(enabled = prefs.available) { editing = null; editor = true }
                                        .padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                                        SettingsIcon(Glyph.Plus, colors)
                                        Text(stringResource(R.string.add_engine), Modifier.weight(1f).padding(horizontal = 13.dp),
                                            color = colors.ink)
                                        BrowserGlyph(Glyph.Forward, colors.muted, Modifier.size(16.dp))
                                    }
                                }
                                Text(stringResource(R.string.search_privacy), Modifier.padding(horizontal = 5.dp), color = colors.muted,
                                    style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = { confirmSearch = true }, enabled = prefs.available) {
                                    Text(stringResource(R.string.restore_defaults))
                                }
                            }
                            SettingsSection.Appearance -> {
                                PreferenceGroup(R.string.browser_theme, colors, effects) {
                                    Appearance.entries.forEach { mode ->
                                        ChoiceRow(stringResource(mode.label), prefs.appearance == mode, colors, prefs.available) {
                                            write { setAppearance(mode) }
                                        }
                                    }
                                }
                                PreferenceGroup(R.string.website_appearance, colors, effects) {
                                    WebsiteAppearance.entries.forEach { mode ->
                                        ChoiceRow(stringResource(mode.label), prefs.websiteAppearance == mode, colors, prefs.available) {
                                            write { setWebsiteAppearance(mode) }
                                        }
                                    }
                                    Text(stringResource(R.string.website_theme_help), Modifier.padding(14.dp), color = colors.muted,
                                        style = MaterialTheme.typography.bodyMedium)
                                }
                                PreferenceGroup(R.string.language, colors, effects) {
                                    AppLanguage.entries.forEach { mode ->
                                        ChoiceRow(stringResource(mode.label), prefs.language == mode, colors, prefs.available) {
                                            write { setLanguage(mode) }
                                        }
                                    }
                                    Text(stringResource(R.string.language_help), Modifier.padding(14.dp), color = colors.muted,
                                        style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            SettingsSection.Tabs -> GlassCard(colors, effects) {
                                val count = browser?.tabs?.size ?: 3
                                Column(Modifier.padding(15.dp)) {
                                    Detail(pluralStringResource(R.plurals.private_tabs_open, count, count),
                                        stringResource(R.string.tab_help), colors)
                                }
                                TextButton(onClick = { confirmTabs = true }, enabled = !clearing) {
                                    Text(stringResource(R.string.close_all_tabs))
                                }
                            }
                            SettingsSection.Performance -> GlassCard(colors, effects) {
                                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp)
                                    .toggleable(effects, enabled = prefs.available, role = Role.Switch,
                                        onValueChange = { enabled -> write { setLightweight(!enabled) } })
                                    .padding(horizontal = 15.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                                    Column(Modifier.weight(1f)) {
                                        Detail(R.string.liquid_glass, R.string.glass_help, colors)
                                    }
                                    GlassSwitch(effects, colors)
                                }
                                RowDivider(colors)
                                Text(stringResource(if (effects) R.string.glass_on else R.string.glass_off),
                                    Modifier.padding(15.dp), color = colors.accent)
                            }
                            SettingsSection.About -> GlassCard(colors, effects) {
                                Column(Modifier.padding(15.dp)) {
                                    Detail(stringResource(R.string.version, BuildConfig.VERSION_NAME),
                                        stringResource(R.string.engine_version, BuildConfig.GECKO_VERSION), colors)
                                }
                                RowDivider(colors)
                                DetailBlock(R.string.privacy_limits, R.string.privacy_limits_help, colors)
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) GlassConfirmation(stringResource(R.string.clear_data_confirm), stringResource(R.string.clear_data_confirm_help),
        stringResource(R.string.clear_data), colors, effects, { confirmClear = false }) {
        confirmClear = false
        browser?.clearBrowsingData { ok -> status = if (ok) R.string.data_cleared else R.string.data_clear_error }
    }
    if (confirmTabs) GlassConfirmation(stringResource(R.string.close_all_confirm), stringResource(R.string.close_all_help),
        stringResource(R.string.close_all_tabs), colors, effects, { confirmTabs = false }) {
        confirmTabs = false
        browser?.closeAllTabs()
    }
    if (confirmSearch) GlassConfirmation(stringResource(R.string.restore_confirm), stringResource(R.string.restore_help),
        stringResource(R.string.restore_defaults), colors, effects, { confirmSearch = false }) {
        confirmSearch = false
        write { resetSearch() }
    }
    if (editor) EngineEditor(editing, colors, effects, onDismiss = { editor = false }) { name, template ->
        val id = editing?.id
        editor = false
        write { saveEngine(id, name, template) }
    }
    removing?.let { engine ->
        GlassConfirmation(stringResource(R.string.remove_confirm, engine.name), stringResource(R.string.remove_engine_help),
            stringResource(R.string.remove_engine), colors, effects, { removing = null }) {
            removing = null
            write { removeEngine(engine.id) }
        }
    }
}

@Composable
private fun PreferenceGroup(@StringRes label: Int, colors: GlassColors, effects: Boolean, content: @Composable ColumnScope.() -> Unit) {
    GlassCard(colors, effects) {
        Text(stringResource(label), Modifier.padding(start = 15.dp, top = 13.dp, bottom = 3.dp),
            color = colors.muted, style = MaterialTheme.typography.titleSmall)
        Column(Modifier.selectableGroup(), content = content)
    }
}

@Composable
private fun SettingsLink(page: SettingsSection, colors: GlassColors, summary: String? = null,
                         badge: String? = null, branded: Boolean = true, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = if (summary == null) 62.dp else 72.dp)
        .clickable(onClick = action).padding(horizontal = 15.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (badge == null) SettingsIcon(page.glyph, colors) else SiteBadge(badge, colors, Modifier.size(34.dp), branded)
        Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
            Text(stringResource(page.title), color = colors.ink, style = MaterialTheme.typography.titleMedium)
            if (summary != null) Text(summary, color = colors.muted, style = MaterialTheme.typography.bodySmall)
        }
        BrowserGlyph(Glyph.Forward, colors.muted, Modifier.size(16.dp))
    }
}

@Composable
private fun SettingsIcon(glyph: Glyph, colors: GlassColors) {
    Box(Modifier.size(35.dp).background(colors.ink.copy(alpha = .07f), CircleShape)
        .border(.75.dp, colors.reflection.copy(alpha = .24f), CircleShape), contentAlignment = Alignment.Center) {
        BrowserGlyph(glyph, colors.ink, Modifier.size(19.dp))
    }
}

@Composable
private fun ChoiceRow(label: String, chosen: Boolean, colors: GlassColors, enabled: Boolean,
                      modifier: Modifier = Modifier, badge: String? = null, branded: Boolean = true, action: () -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = 51.dp).selectable(chosen, enabled = enabled,
        role = Role.RadioButton, onClick = action).padding(horizontal = 15.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (badge != null) SiteBadge(badge, colors, Modifier.size(29.dp), branded)
        Text(label, Modifier.weight(1f).padding(start = if (badge == null) 0.dp else 13.dp), color = colors.ink)
        Canvas(Modifier.size(19.dp)) {
            val color = if (chosen) colors.accent else colors.muted
            drawCircle(color, radius = 8.dp.toPx(), style = Stroke((if (chosen) 2.dp else 1.dp).toPx()))
            if (chosen) drawCircle(color, 4.dp.toPx())
        }
    }
}

@Composable
private fun RowDivider(colors: GlassColors) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 15.dp).height(1.dp).background(colors.ink.copy(alpha = .12f)))
}

@Composable
private fun GlassSwitch(checked: Boolean, colors: GlassColors) {
    val travel = animateFloatAsState(if (checked) 1f else 0f, GlassMotion.press, label = "glass switch")
    Box(Modifier.size(49.dp, 29.dp)
        .background(if (checked) colors.accent else colors.muted.copy(alpha = .28f), CircleShape)
        .padding(3.dp)) {
        val distance = with(LocalDensity.current) { 20.dp.toPx() }
        Box(Modifier.size(23.dp).graphicsLayer { translationX = travel.value * distance }
            .background(colors.panel, CircleShape))
    }
}

@Composable
private fun Detail(@StringRes title: Int, @StringRes text: Int, colors: GlassColors) =
    Detail(stringResource(title), stringResource(text), colors)

@Composable
private fun Detail(title: String, text: String, colors: GlassColors) {
    Text(title, color = colors.ink, style = MaterialTheme.typography.titleSmall)
    Text(text, Modifier.padding(top = 5.dp), color = colors.muted, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun DetailBlock(@StringRes title: Int, @StringRes text: Int, colors: GlassColors) {
    Column(Modifier.padding(15.dp)) { Detail(title, text, colors) }
}

@Composable
private fun EngineEditor(engine: SearchEngine?, colors: GlassColors, effects: Boolean, onDismiss: () -> Unit,
                         onSave: (String, String) -> Unit) {
    var name by remember { mutableStateOf(engine?.name.orEmpty()) }
    var template by remember { mutableStateOf(engine?.template.orEmpty()) }
    val valid = SearchEngine.validCustom(name.trim(), template.trim())
    GlassDialog(stringResource(if (engine == null) R.string.add_engine else R.string.edit_engine), colors, effects, onDismiss) {
        Text(stringResource(R.string.engine_template_help), color = colors.muted)
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.name)) }, singleLine = true)
        OutlinedTextField(template, { template = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.https_template)) },
            supportingText = { Text(stringResource(R.string.https_example)) })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            TextButton(onClick = { onSave(name.trim(), template.trim()) }, enabled = valid) { Text(stringResource(R.string.save_engine)) }
        }
    }
}

@Composable
internal fun GlassConfirmation(title: String, description: String, action: String, colors: GlassColors,
                               effects: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    GlassDialog(title, colors, effects, onDismiss) {
        Text(description, color = colors.muted, style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            TextButton(onClick = onConfirm) { Text(action) }
        }
    }
}

@Composable
internal fun GlassDialog(title: String, colors: GlassColors, effects: Boolean, onDismiss: () -> Unit,
                         content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        GlassCard(colors, effects) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(19.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Text(title, color = colors.ink, style = MaterialTheme.typography.titleLarge)
                content()
            }
        }
    }
}

@Composable
internal fun GlassCard(colors: GlassColors, effects: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val energy = remember { mutableFloatStateOf(.77f) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
        .glassPanel(colors, effects, energy, radiusDp = 22, opaque = true), content = content)
}
