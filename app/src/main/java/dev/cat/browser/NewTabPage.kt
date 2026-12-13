package dev.cat.browser

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
internal fun NewTabPage(prefs: BrowserPreferencesState, colors: GlassColors, effects: Boolean,
                        onSubmit: (String) -> Boolean) {
    val focus = LocalFocusManager.current
    val query = remember { TextFieldState() }
    val energy = remember { mutableFloatStateOf(.9f) }
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val glow = animateFloatAsState(if (entered) 1f else 0f, spring(stiffness = Spring.StiffnessLow),
        label = "new tab light")
    val submit = {
        if (query.text.isNotBlank() && onSubmit(query.text.toString())) {
            focus.clearFocus()
            query.clearText()
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(colors.background).drawWithCache {
        val light = Brush.radialGradient(listOf(colors.reflection.copy(alpha = .46f), Color.Transparent),
            center = Offset(size.width * .56f, size.height * .32f), radius = size.width.coerceAtLeast(1f) * .68f)
        val depth = Brush.linearGradient(listOf(Color.Transparent, colors.shadow.copy(alpha = .56f)),
            start = Offset.Zero, end = Offset(size.width, size.height))
        onDrawBehind {
            drawRect(depth)
            if (effects) drawRect(light, alpha = .5f + .5f * glow.value.coerceIn(0f, 1f))
        }
    }, contentAlignment = Alignment.TopCenter) {
        val pageHeight = maxHeight
        Column(Modifier.widthIn(max = 540.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .heightIn(min = pageHeight).padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(70.dp).glassPanel(colors, effects, energy, radiusDp = 35, opaque = true),
                contentAlignment = Alignment.Center) {
                BrowserGlyph(Glyph.Cat, colors.accent, Modifier.size(37.dp))
            }
            Text("Cat Browser", Modifier.semantics { heading() }, color = colors.ink,
                style = MaterialTheme.typography.headlineLarge)
            Row(Modifier.fillMaxWidth().glassPanel(colors, effects, energy, radiusDp = 30, opaque = true)
                .padding(start = 20.dp, end = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(query, Modifier.weight(1f).padding(vertical = 14.dp)
                    .semantics { contentDescription = "New tab search or address" },
                    lineLimits = TextFieldLineLimits.SingleLine, textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go,
                        autoCorrectEnabled = false), onKeyboardAction = { submit() },
                    decorator = { input ->
                        Box {
                            if (query.text.isEmpty()) Text("Search or enter an address", color = colors.muted)
                            input()
                        }
                    })
                ActionIcon(Glyph.Forward, "Go", colors, query.text.isNotBlank(), submit)
            }
            Text(if (prefs.available) "Search with ${prefs.search.selected.name}" else "Loading search preferences",
                color = colors.muted, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
