package dev.cat.browser

import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.mozilla.geckoview.GeckoView

@Composable
internal fun BrowserScreen(browser: BrowserTabs, colors: GlassColors, onExit: () -> Unit) {
    val effects = useGlassEffects()
    val focus = LocalFocusManager.current
    val addressFocus = remember { FocusRequester() }
    val selected = browser.selected

    BackHandler {
        when {
            selected.canGoBack -> selected.goBack()
            browser.tabs.size > 1 -> browser.closeTab(selected)
            else -> onExit()
        }
    }
    LaunchedEffect(selected, selected.iconAddress) { selected.requestFavicon() }

    Column(Modifier.fillMaxSize().background(colors.background).imePadding()) {
        GlassChrome(colors, effects, Modifier.fillMaxWidth()) {
            Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(
                WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
            ))) {
                TabStrip(browser, colors, effects, onSelect = { tab ->
                    focus.clearFocus()
                    browser.select(tab)
                }, onClose = { tab ->
                    if (tab === browser.selected) focus.clearFocus()
                    browser.closeTab(tab)
                }, onNew = {
                    focus.clearFocus()
                    browser.openTab()
                })
                NavigationBar(selected, colors, effects, addressFocus)
                LoadProgress(selected, colors)
            }
        }
        selected.message?.let { message ->
            Surface(color = MaterialTheme.colorScheme.errorContainer) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(message, Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer)
                    TextButton(onClick = selected::dismissMessage) { Text("Dismiss") }
                }
            }
        }
        Page(selected, colors, onAddress = { addressFocus.requestFocus() }, modifier = Modifier
            .fillMaxWidth().weight(1f)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)))
    }
}

@Composable
private fun TabStrip(
    browser: BrowserTabs,
    colors: GlassColors,
    effects: Boolean,
    onSelect: (BrowserSession) -> Unit,
    onClose: (BrowserSession) -> Unit,
    onNew: () -> Unit,
) {
    val scroll = rememberLazyListState()
    val selected = browser.selected
    LaunchedEffect(selected.id) {
        val index = browser.tabs.indexOf(selected)
        val layout = scroll.layoutInfo
        val visible = layout.visibleItemsInfo.firstOrNull { it.key == selected.id }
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
            items(browser.tabs, key = { it.id }) { tab ->
                TabChip(tab, tab === selected, colors, effects, onSelect, onClose, Modifier.animateItem(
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
    tab: BrowserSession,
    selected: Boolean,
    colors: GlassColors,
    effects: Boolean,
    onSelect: (BrowserSession) -> Unit,
    onClose: (BrowserSession) -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val energy = animateFloatAsState(
        targetValue = if (pressed) 1f else if (selected) .83f else .10f,
        animationSpec = spring(dampingRatio = .8f, stiffness = Spring.StiffnessMedium),
        label = "tab reflection",
    )
    val title = tab.displayTitle
    val icon = tab.favicon
    Row(modifier.width(152.dp).height(48.dp)
        .clip(RoundedCornerShape(15.dp))
        .glassPanel(colors, effects, energy, radiusDp = 15)
        .selectable(selected, interactionSource = interaction, indication = null, role = Role.Tab) { onSelect(tab) }
        .semantics { contentDescription = "Tab: $title" }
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
        ActionIcon(Glyph.Close, "Close tab: $title", colors, onClick = { onClose(tab) })
    }
}

@Composable
private fun NavigationBar(tab: BrowserSession, colors: GlassColors, effects: Boolean, requester: FocusRequester) {
    val focus = LocalFocusManager.current
    var editing by remember(tab) { mutableStateOf(false) }
    var draft by remember(tab) { mutableStateOf("") }
    val loading by remember(tab) { derivedStateOf { tab.progress != null } }
    val submit = { if (tab.load(if (editing) draft else tab.location)) focus.clearFocus() }
    val energy = animateFloatAsState(if (editing) 1f else .36f, spring(stiffness = Spring.StiffnessMedium),
        label = "address reflection")
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 6.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        ActionIcon(Glyph.Back, "Back", colors, tab.canGoBack) { focus.clearFocus(); tab.goBack() }
        ActionIcon(Glyph.Forward, "Forward", colors, tab.canGoForward) { focus.clearFocus(); tab.goForward() }
        Row(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp))
            .glassPanel(colors, effects, energy, radiusDp = 24, opaque = true).padding(start = 13.dp),
            verticalAlignment = Alignment.CenterVertically) {
            BrowserGlyph(Glyph.Site, colors.muted, Modifier.size(18.dp))
            BasicTextField(
                value = if (editing) draft else tab.location,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f).focusRequester(requester).onFocusChanged { state ->
                    if (state.isFocused != editing) {
                        editing = state.isFocused
                        draft = if (editing) tab.location else ""
                    }
                }.semantics { contentDescription = "HTTPS address" },
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.accent),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go,
                    autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onGo = { submit() }),
                decorationBox = { input ->
                    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 14.dp),
                        contentAlignment = Alignment.CenterStart) {
                        if ((if (editing) draft else tab.location).isEmpty()) {
                            Text("Enter HTTPS address", color = colors.muted, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        }
                        input()
                    }
                },
            )
            if (editing) ActionIcon(Glyph.Forward, "Open address", colors, draft.isNotBlank(), onClick = submit)
        }
        ActionIcon(if (loading) Glyph.Stop else Glyph.Reload, if (loading) "Stop loading" else "Reload", colors,
            loading || tab.location.isNotEmpty(), onClick = tab::reloadOrStop)
    }
}

@Composable
private fun LoadProgress(tab: BrowserSession, colors: GlassColors) {
    Box(Modifier.fillMaxWidth().height(2.dp).background(colors.ink.copy(alpha = .09f))) {
        tab.progress?.let { progress ->
            Box(Modifier.fillMaxWidth(progress.coerceIn(2, 100) / 100f).height(2.dp).background(colors.accent))
        }
    }
}

@Composable
private fun Page(tab: BrowserSession, colors: GlassColors, onAddress: () -> Unit, modifier: Modifier) {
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
            Column(Modifier.fillMaxSize().background(colors.background),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                BrowserGlyph(Glyph.Shield, colors.accent, Modifier.size(38.dp))
                Text("New private tab", Modifier.padding(top = 12.dp), color = colors.ink,
                    style = MaterialTheme.typography.headlineSmall)
                TextButton(onClick = onAddress) { Text("Enter address") }
            }
        }
    }
}

private enum class Glyph { Back, Forward, Reload, Stop, Plus, Close, Site, Shield }

@Composable
private fun ActionIcon(glyph: Glyph, label: String, colors: GlassColors, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp).semantics {
        contentDescription = label
    }, colors = IconButtonDefaults.iconButtonColors(contentColor = colors.ink,
        disabledContentColor = colors.muted.copy(alpha = .56f))) {
        BrowserGlyph(glyph, if (enabled) colors.ink else colors.muted.copy(alpha = .56f), Modifier.size(18.dp))
    }
}

@Composable
private fun BrowserGlyph(glyph: Glyph, color: Color, modifier: Modifier = Modifier) {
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
