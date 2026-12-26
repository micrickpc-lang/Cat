package dev.cat.browser

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.io.IOException

@Composable
internal fun NewTabPage(prefs: BrowserPreferencesState, colors: GlassColors, effects: Boolean,
                        onSubmit: (String) -> Boolean, store: BrowserPreferences? = null,
                        onSettings: ((SettingsSection) -> Unit)? = null, tabCount: Int = 1) {
    val focus = LocalFocusManager.current
    val query = remember { TextFieldState() }
    val scope = rememberCoroutineScope()
    val energy = remember { mutableFloatStateOf(.9f) }
    var editor by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<SiteShortcut?>(null) }
    var error by remember { mutableStateOf(false) }
    val submit = {
        if (query.text.isNotBlank() && onSubmit(query.text.toString())) {
            focus.clearFocus()
            query.clearText()
        }
    }

    fun write(operation: suspend BrowserPreferences.() -> Unit) {
        val target = store ?: return
        scope.launch {
            error = false
            try {
                target.operation()
            } catch (_: IOException) {
                error = true
            }
        }
    }

    val engine = prefs.search.selected.name
    val label = stringResource(R.string.new_tab_search)
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val portraitDock = maxHeight >= 515.dp && onSettings != null
        val top = if (maxHeight < 360.dp) 15.dp else (maxHeight * .16f).coerceAtMost(112.dp)
        Column(Modifier.widthIn(max = 510.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = 19.dp, end = 19.dp, top = top, bottom = if (portraitDock) 80.dp else 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BrowserGlyph(Glyph.Cat, colors.accent, Modifier.size(44.dp))
                Text(stringResource(R.string.app_name), Modifier.weight(1f).semantics { heading() },
                    color = colors.ink, style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold, letterSpacing = (-.6).sp)
            }
            Row(Modifier.padding(top = 20.dp).fillMaxWidth().heightIn(min = 54.dp)
                .glassPanel(colors, effects, energy, radiusDp = 16, opaque = true)
                .padding(start = 15.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                SiteBadge(engine, colors, Modifier.size(29.dp), branded = !prefs.search.selected.id.startsWith("custom-"))
                BasicTextField(query, Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 13.dp)
                    .semantics { contentDescription = label },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go,
                        autoCorrectEnabled = false), onKeyboardAction = { submit() },
                    decorator = { input ->
                        Box {
                            if (query.text.isEmpty()) {
                                Text(if (prefs.available) stringResource(R.string.search_with, engine)
                                    else stringResource(R.string.loading_preferences), color = colors.muted,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            input()
                        }
                    })
                ActionIcon(Glyph.Forward, stringResource(R.string.go), colors, query.text.isNotBlank(), onClick = submit)
            }
            LazyRow(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(prefs.shortcuts, key = { it.url }) { item ->
                    ShortcutTile(item.name, colors, effects, enabled = true, badge = item.name, branded = item in SiteShortcut.defaults,
                        onLongClick = if (store == null) null else ({ removing = item })) {
                        if (onSubmit(item.url)) focus.clearFocus()
                    }
                }
                if (prefs.shortcuts.size < SiteShortcut.limit) {
                    item {
                        ShortcutTile(stringResource(R.string.add), colors, effects, enabled = prefs.available) {
                            focus.clearFocus()
                            editor = true
                        }
                    }
                }
            }
            if (error) Text(stringResource(R.string.could_not_save), Modifier.padding(top = 9.dp), color = colors.ink)
        }
        if (portraitDock) {
            Row(Modifier.align(Alignment.BottomCenter).padding(horizontal = 19.dp, vertical = 11.dp)
                .widthIn(max = 510.dp).fillMaxWidth()
                .glassPanel(colors, effects, energy, radiusDp = 16, opaque = true, refract = false).padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                ActionIcon(Glyph.Private, stringResource(R.string.privacy), colors) { onSettings(SettingsSection.Privacy) }
                val countLabel = pluralStringResource(R.plurals.private_tabs_open, tabCount, tabCount)
                Box(Modifier.size(48.dp).semantics { contentDescription = countLabel }
                    .combinedClickable(role = Role.Button, onClick = { onSettings(SettingsSection.Tabs) }),
                    contentAlignment = Alignment.Center) {
                    Box(Modifier.size(22.dp).border(1.4.dp, colors.ink, RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center) {
                        Text(tabCount.toString(), color = colors.ink, style = MaterialTheme.typography.labelSmall)
                    }
                }
                ActionIcon(Glyph.Menu, stringResource(R.string.settings), colors) { onSettings(SettingsSection.Overview) }
            }
        }
    }
    if (editor) ShortcutEditor(prefs.shortcuts, colors, effects, onDismiss = { editor = false }) { name, url ->
        editor = false
        write { addShortcut(name, url) }
    }
    removing?.let { shortcut ->
        val title = stringResource(R.string.remove_shortcut)
        GlassConfirmation(title, shortcut.name, title, colors, effects, { removing = null }) {
            removing = null
            write { removeShortcut(shortcut.url) }
        }
    }
}

@Composable
private fun ShortcutTile(label: String, colors: GlassColors, effects: Boolean, enabled: Boolean,
                         badge: String? = null, branded: Boolean = true, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) .91f else 1f, GlassMotion.press, label = "shortcut press")
    val energy = animateFloatAsState(if (pressed) 1f else .65f, GlassMotion.settle, label = "shortcut light")
    Column(Modifier.width(63.dp).combinedClickable(interactionSource = interaction, indication = null,
        enabled = enabled, role = Role.Button, onLongClick = onLongClick, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(52.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value }
            .glassPanel(colors, effects, energy, radiusDp = 14, refract = false), contentAlignment = Alignment.Center) {
            if (badge == null) BrowserGlyph(Glyph.Plus, colors.ink, Modifier.size(24.dp))
            else SiteBadge(badge, colors, Modifier.size(31.dp), branded)
        }
        Text(label, Modifier.padding(top = 5.dp, bottom = 3.dp), color = colors.ink,
            style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ShortcutEditor(shortcuts: List<SiteShortcut>, colors: GlassColors, effects: Boolean,
                           onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    val candidate = SiteShortcut.custom(name, url)
    val duplicate = shortcuts.any { it.url == candidate?.url }
    GlassDialog(stringResource(R.string.add_shortcut), colors, effects, onDismiss) {
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.name)) }, singleLine = true)
        OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.shortcut_address)) },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false))
        if (duplicate) Text(stringResource(R.string.shortcut_exists), color = colors.muted)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            TextButton(onClick = { onSave(name, url) }, enabled = candidate != null && !duplicate) {
                Text(stringResource(R.string.add))
            }
        }
    }
}
