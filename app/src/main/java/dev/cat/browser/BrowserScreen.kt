package dev.cat.browser

import android.view.View
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.PersistableBundle
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndSelectAll
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.mozilla.geckoview.GeckoView

@Composable
internal fun BrowserScreen(browser: BrowserTabs, prefs: BrowserPreferencesState, store: BrowserPreferences,
                           colors: GlassColors, onExit: () -> Unit) {
    val effects = useGlassEffects() && !prefs.lightweight
    val focus = LocalFocusManager.current
    val addressFocus = remember { FocusRequester() }
    val selected = browser.selected
    val context = LocalContext.current
    var settings by remember { mutableStateOf<SettingsSection?>(null) }
    var confirmCloseAll by remember { mutableStateOf(false) }

    BackHandler(enabled = settings == null || browser.clearing) {
        when {
            browser.clearing -> Unit
            selected.canGoBack -> selected.goBack()
            browser.tabs.size > 1 -> browser.closeTab(selected)
            else -> onExit()
        }
    }
    if (settings != null) {
        SettingsScreen(settings ?: SettingsSection.Overview, prefs, colors, effects,
            onNavigate = { settings = it }, store = store, browser = browser)
        return
    }
    LaunchedEffect(selected, selected.iconAddress) { selected.requestFavicon() }
    val submit = { text: String ->
        !browser.clearing && selected.submit(text, prefs.search.selected.takeIf { prefs.available })
    }
    val closeAll = { confirmCloseAll = true }

    Column(Modifier.fillMaxSize().background(colors.background).imePadding()) {
        BrowserChrome(browser.tabs, selected.id, selected, colors, effects, addressFocus, submit,
            onBack = selected::goBack, onForward = selected::goForward, onReload = selected::reloadOrStop,
            onSelect = { id -> focus.clearFocus(); browser.tabs.find { it.id == id }?.let(browser::select) },
            onClose = { id ->
                browser.tabs.find { it.id == id }?.let { tab ->
                    if (tab === selected) focus.clearFocus()
                    browser.closeTab(tab)
                }
            },
            onCloseOthers = { id -> focus.clearFocus(); browser.tabs.find { it.id == id }?.let(browser::closeOtherTabs) },
            onNew = { focus.clearFocus(); browser.openTab() }, onCloseAll = closeAll,
            onSettings = { focus.clearFocus(); settings = SettingsSection.Overview },
            onCopy = {
                val url = selected.location
                if (url.isNotEmpty()) {
                    val clip = ClipData.newPlainText("Cat URL", url).apply {
                        description.extras = PersistableBundle().apply {
                            putBoolean("android.content.extra.IS_SENSITIVE", true)
                        }
                    }
                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
                }
            },
            onShare = {
                val url = selected.location
                if (url.isNotEmpty()) context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, url)
                }, "Share address"))
            },
        )
        selected.message?.let { message ->
            Surface(color = MaterialTheme.colorScheme.errorContainer) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(message, Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer)
                    TextButton(onClick = selected::dismissMessage) { Text("Dismiss") }
                }
            }
        }
        Page(selected, prefs, effects, colors, submit, modifier = Modifier
            .fillMaxWidth().weight(1f)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)))
    }
    if (confirmCloseAll) {
        GlassConfirmation("Close all private tabs?", "Cat will open a fresh tab and discard the current private session.",
            "Close all tabs", colors, effects, onDismiss = { confirmCloseAll = false }, onConfirm = {
                confirmCloseAll = false
                focus.clearFocus()
                browser.closeAllTabs()
            })
    }
}

@Composable
internal fun BrowserChrome(
    tabs: List<TabSummary>, selectedId: Int, address: AddressState, colors: GlassColors, effects: Boolean,
    focusRequester: FocusRequester, onSubmit: (String) -> Boolean, onBack: () -> Unit,
    onForward: () -> Unit, onReload: () -> Unit, onSelect: (Int) -> Unit, onClose: (Int) -> Unit,
    onCloseOthers: (Int) -> Unit, onNew: () -> Unit, onCloseAll: () -> Unit, onSettings: () -> Unit,
    onCopy: () -> Unit, onShare: () -> Unit, menuInitiallyOpen: Boolean = false,
) {
    GlassChrome(colors, effects, Modifier.fillMaxWidth()) {
        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
        ))) {
            TabStrip(tabs, selectedId, colors, effects, onSelect, onClose, onCloseOthers, onNew, onCloseAll)
            NavigationBar(address, colors, effects, focusRequester, onSubmit, onBack, onForward, onReload,
                onSettings, onCopy, onShare, onCloseAll, menuInitiallyOpen)
            LoadProgress(address, colors)
        }
    }
}

@Composable
private fun TabStrip(
    tabs: List<TabSummary>,
    selectedId: Int,
    colors: GlassColors,
    effects: Boolean,
    onSelect: (Int) -> Unit,
    onClose: (Int) -> Unit,
    onCloseOthers: (Int) -> Unit,
    onNew: () -> Unit,
    onCloseAll: () -> Unit,
) {
    val scroll = rememberLazyListState()
    LaunchedEffect(selectedId) {
        val index = tabs.indexOfFirst { it.id == selectedId }
        val layout = scroll.layoutInfo
        val visible = layout.visibleItemsInfo.firstOrNull { it.key == selectedId }
        if (index >= 0 && (visible == null || visible.offset < layout.viewportStartOffset ||
                visible.offset + visible.size > layout.viewportEndOffset)) {
            scroll.animateScrollToItem(index)
        }
    }

    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(
            modifier = Modifier.weight(1f).selectableGroup(),
            state = scroll,
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(tabs, key = { it.id }) { tab ->
                TabChip(tab, tab.id == selectedId, colors, effects, onSelect, onClose, onCloseOthers, onCloseAll,
                    tabs.size > 1, Modifier.animateItem(
                    fadeInSpec = spring(stiffness = Spring.StiffnessMedium),
                    placementSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow),
                    fadeOutSpec = spring(stiffness = Spring.StiffnessMedium),
                ))
            }
        }
        ActionIcon(Glyph.Plus, "New tab", colors, onClick = onNew)
        Row(Modifier.padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            BrowserGlyph(Glyph.Shield, colors.accent, Modifier.size(15.dp))
            Text("Private", style = MaterialTheme.typography.labelSmall, color = colors.ink, maxLines = 1)
        }
    }
}

@Composable
private fun TabChip(
    tab: TabSummary,
    selected: Boolean,
    colors: GlassColors,
    effects: Boolean,
    onSelect: (Int) -> Unit,
    onClose: (Int) -> Unit,
    onCloseOthers: (Int) -> Unit,
    onCloseAll: () -> Unit,
    hasOtherTabs: Boolean,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    var showActions by remember { mutableStateOf(false) }
    val deformation = animateFloatAsState(if (pressed) .976f else 1f, spring(stiffness = Spring.StiffnessMedium),
        label = "tab press")
    val energy = animateFloatAsState(
        targetValue = if (pressed) 1f else if (selected) .83f else .10f,
        animationSpec = spring(dampingRatio = .8f, stiffness = Spring.StiffnessMedium),
        label = "tab reflection",
    )
    val title = tab.displayTitle
    val icon = tab.favicon
    Box(modifier.width(152.dp)) {
        Row(Modifier.fillMaxWidth().height(48.dp)
            .graphicsLayer {
                scaleX = deformation.value
                scaleY = deformation.value
            }
            .clip(RoundedCornerShape(15.dp))
            .glassPanel(colors, effects, energy, radiusDp = 15)
            .combinedClickable(interactionSource = interaction, indication = null, role = Role.Tab,
                hapticFeedbackEnabled = false, onLongClickLabel = "Tab actions",
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    showActions = true
                },
                onClick = { onSelect(tab.id) })
            .semantics {
                contentDescription = "Tab: $title"
                this.selected = selected
            }
            .padding(start = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (icon == null) {
                BrowserGlyph(Glyph.Site, if (selected) colors.accent else colors.muted, Modifier.size(17.dp))
            } else {
                Image(remember(icon) { icon.asImageBitmap() }, contentDescription = null,
                    modifier = Modifier.size(17.dp).clip(RoundedCornerShape(4.dp)))
            }
            Text(title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge, color = if (selected) colors.ink else colors.muted)
            ActionIcon(Glyph.Close, "Close tab: $title", colors, onClick = { onClose(tab.id) })
        }
        GlassMenu(showActions, { showActions = false }, colors, effects) {
            MenuAction("Close tab") { showActions = false; onClose(tab.id) }
            MenuAction("Close other tabs", hasOtherTabs) { showActions = false; onCloseOthers(tab.id) }
            MenuAction("Close all tabs") { showActions = false; onCloseAll() }
        }
    }
}

@Composable
private fun NavigationBar(tab: AddressState, colors: GlassColors, effects: Boolean, requester: FocusRequester,
                          onSubmit: (String) -> Boolean, onBack: () -> Unit, onForward: () -> Unit, onReload: () -> Unit,
                          onSettings: () -> Unit, onCopy: () -> Unit, onShare: () -> Unit, onCloseAll: () -> Unit,
                          menuInitiallyOpen: Boolean) {
    val focus = LocalFocusManager.current
    var editing by remember(tab) { mutableStateOf(false) }
    val draft = remember(tab) { TextFieldState() }
    LaunchedEffect(tab.location, editing) {
        if (!editing) {
            draft.edit { replace(0, length, tab.location) }
        }
    }
    val loading by remember(tab) { derivedStateOf { tab.progress != null } }
    var showMenu by remember { mutableStateOf(menuInitiallyOpen) }
    BackHandler(enabled = editing && !showMenu) { focus.clearFocus() }
    val submit = { if (onSubmit(if (editing) draft.text.toString() else tab.location)) focus.clearFocus() }
    val energy = animateFloatAsState(if (editing) 1f else .36f, spring(stiffness = Spring.StiffnessMedium),
        label = "address reflection")
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 6.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (!editing) {
            ActionIcon(Glyph.Back, "Back", colors, tab.canGoBack, onBack)
            ActionIcon(Glyph.Forward, "Forward", colors, tab.canGoForward, onForward)
        }
        Row(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp))
            .glassPanel(colors, effects, energy, radiusDp = 24, opaque = true).padding(start = 13.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val secure = !editing && tab.secureConnection
            BrowserGlyph(if (secure) Glyph.Lock else Glyph.Site, if (secure) colors.accent else colors.muted,
                Modifier.size(18.dp).semantics {
                    contentDescription = if (secure) "Verified HTTPS connection" else "Site address"
                })
            BasicTextField(
                state = draft,
                modifier = Modifier.weight(1f).focusRequester(requester).onFocusChanged { state ->
                    if (state.isFocused != editing) {
                        editing = state.isFocused
                        if (editing) draft.setTextAndSelectAll(tab.location)
                    }
                }.semantics { contentDescription = "HTTPS address" },
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.accent),
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go,
                    autoCorrectEnabled = false),
                onKeyboardAction = { submit() },
                decorator = { input ->
                    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 14.dp),
                        contentAlignment = Alignment.CenterStart) {
                        if (draft.text.isEmpty()) {
                            Text("Address or search", color = colors.muted, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        }
                        input()
                    }
                },
            )
            if (editing && draft.text.isNotEmpty()) ActionIcon(Glyph.Close, "Clear address", colors, onClick = draft::clearText)
            if (editing) ActionIcon(Glyph.Forward, "Open address", colors, draft.text.isNotBlank(), onClick = submit)
        }
        if (!editing) ActionIcon(if (loading) Glyph.Stop else Glyph.Reload, if (loading) "Stop loading" else "Reload", colors,
            loading || tab.location.isNotEmpty(), onClick = onReload)
        Box {
            ActionIcon(Glyph.Menu, "Browser menu", colors) { focus.clearFocus(); showMenu = true }
            GlassMenu(showMenu, { showMenu = false }, colors, effects) {
                MenuAction("Copy current URL", tab.location.isNotEmpty()) { showMenu = false; onCopy() }
                MenuAction("Share current URL", tab.location.isNotEmpty()) { showMenu = false; onShare() }
                MenuAction("Close all tabs") { showMenu = false; onCloseAll() }
                MenuAction("Settings") { showMenu = false; onSettings() }
            }
        }
    }
}

@Composable
private fun LoadProgress(tab: AddressState, colors: GlassColors) {
    val progress = tab.progress
    val fill = animateFloatAsState((progress ?: 0).coerceIn(0, 100) / 100f,
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium), label = "load progress")
    Box(Modifier.fillMaxWidth().height(2.dp).background(colors.ink.copy(alpha = .09f))) {
        if (progress != null) {
            Canvas(Modifier.matchParentSize()) { drawRect(colors.accent, size = Size(size.width * fill.value, size.height)) }
        }
    }
}

@Composable
private fun Page(tab: BrowserSession, prefs: BrowserPreferencesState, effects: Boolean, colors: GlassColors,
                 onSubmit: (String) -> Boolean, modifier: Modifier) {
    val showStart by remember(tab) { derivedStateOf { tab.location.isEmpty() && tab.progress == null } }
    Box(modifier) {
        AndroidView(
            factory = { context ->
                GeckoView(context).apply {
                    isSaveEnabled = false
                    isSaveFromParentEnabled = false
                    setAutofillEnabled(false)
                }
            },
            modifier = Modifier.fillMaxSize(),
            onRelease = { it.releaseSession() },
            update = { view ->
                // GeckoView updates session visibility when a display detaches or attaches.
                if (view.session !== tab.session) {
                    view.releaseSession()
                    view.setSession(tab.session)
                }
                val accessibility = if (showStart) {
                    View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                } else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                if (view.importantForAccessibility != accessibility) view.importantForAccessibility = accessibility
            },
        )
        if (showStart) {
            NewTabPage(prefs, colors, effects, onSubmit)
        }
    }
}

internal enum class Glyph { Back, Forward, Reload, Stop, Plus, Close, Site, Shield, Menu, Lock, Cat }

@Composable
internal fun ActionIcon(glyph: Glyph, label: String, colors: GlassColors, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp).semantics {
        contentDescription = label
    }, colors = IconButtonDefaults.iconButtonColors(contentColor = colors.ink,
        disabledContentColor = colors.muted.copy(alpha = .56f))) {
        BrowserGlyph(glyph, if (enabled) colors.ink else colors.muted.copy(alpha = .56f), Modifier.size(18.dp))
    }
}

@Composable
internal fun BrowserGlyph(glyph: Glyph, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) {
            val stroke = Stroke(width = 1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun path(vararg points: Pair<Float, Float>) {
                val line = Path().apply {
                    moveTo(points[0].first, points[0].second)
                    points.drop(1).forEach { (x, y) -> lineTo(x, y) }
                }
                drawPath(line, color, style = stroke)
            }
            when (glyph) {
                Glyph.Back -> path(14f to 5f, 7f to 12f, 14f to 19f)
                Glyph.Forward -> path(9f to 5f, 16f to 12f, 9f to 19f)
                Glyph.Reload -> {
                    drawArc(color, 18f, 298f, false, Offset(4.5f, 4.5f), Size(15f, 15f), style = stroke)
                    path(19.5f to 4.5f, 19.5f to 10f, 14f to 10f)
                }
                Glyph.Stop -> drawRoundRect(color, Offset(6f, 6f), Size(12f, 12f),
                    androidx.compose.ui.geometry.CornerRadius(2f), style = stroke)
                Glyph.Plus -> { path(12f to 4f, 12f to 20f); path(4f to 12f, 20f to 12f) }
                Glyph.Close -> { path(7f to 7f, 17f to 17f); path(17f to 7f, 7f to 17f) }
                Glyph.Menu -> repeat(3) { drawCircle(color, 1.45f, Offset(5f + it * 7f, 12f)) }
                Glyph.Lock -> {
                    drawArc(color, 180f, 180f, false, Offset(8f, 3f), Size(8f, 10f), style = stroke)
                    drawRoundRect(color, Offset(6f, 10f), Size(12f, 10f),
                        androidx.compose.ui.geometry.CornerRadius(2f), style = stroke)
                    drawCircle(color, 1f, Offset(12f, 15f))
                }
                Glyph.Cat -> {
                    val cat = Path().apply {
                        moveTo(4f, 13f); lineTo(4f, 4f); lineTo(9f, 8f); quadraticTo(12f, 7f, 15f, 8f)
                        lineTo(20f, 4f); lineTo(20f, 13f); cubicTo(20f, 22f, 4f, 22f, 4f, 13f)
                    }
                    drawPath(cat, color, style = stroke)
                    drawCircle(color, 1f, Offset(9f, 13f)); drawCircle(color, 1f, Offset(15f, 13f))
                    path(11f to 16f, 12f to 16.7f, 13f to 16f)
                }
                Glyph.Site -> {
                    drawCircle(color, 8.5f, Offset(12f, 12f), style = stroke)
                    drawOval(color, Offset(8f, 3.5f), Size(8f, 17f), style = stroke)
                    path(4f to 12f, 20f to 12f)
                }
                Glyph.Shield -> {
                    path(12f to 3f, 20f to 6f, 19f to 14f, 16.5f to 18f, 12f to 21f,
                        7.5f to 18f, 5f to 14f, 4f to 6f, 12f to 3f)
                    path(8.5f to 12f, 11f to 14.5f, 15.5f to 10f)
                }
            }
        }
    }
}

@Composable
private fun GlassMenu(expanded: Boolean, onDismiss: () -> Unit, colors: GlassColors, effects: Boolean,
                      content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val energy = remember { mutableFloatStateOf(.9f) }
    DropdownMenu(expanded, onDismiss, shape = RoundedCornerShape(24.dp), containerColor = colors.panel,
        modifier = Modifier.glassPanel(colors, effects, energy, radiusDp = 24, opaque = true),
        tonalElevation = 0.dp, shadowElevation = 10.dp, content = content)
}

@Composable
private fun MenuAction(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(label) }, onClick = onClick, enabled = enabled)
}
