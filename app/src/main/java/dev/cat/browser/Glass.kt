package dev.cat.browser

import android.app.ActivityManager
import android.app.UiModeManager
import android.graphics.LinearGradient
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.os.PowerManager
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp

@Immutable
internal data class GlassColors(
    val background: Color,
    val panel: Color,
    val ink: Color,
    val muted: Color,
    val accent: Color,
    val reflection: Color,
    val shadow: Color,
) {
    companion object {
        fun forTheme(dark: Boolean): GlassColors = if (dark) {
            GlassColors(Color(0xFF121925), Color(0xFF263345), Color(0xFFF2F7FC), Color(0xFFB4C3D4),
                Color(0xFF96E4D7), Color(0xFF4F7F9E), Color(0xFF2C2949))
        } else {
            GlassColors(Color(0xFFECF3F4), Color(0xFFF8FBFC), Color(0xFF182834), Color(0xFF425668),
                Color(0xFF14685E), Color(0xFFBDDFE8), Color(0xFFD8DCEC))
        }
    }
}

@Composable
internal fun BrowserTheme(dark: Boolean, content: @Composable (GlassColors) -> Unit) {
    val palette = remember(dark) { GlassColors.forTheme(dark) }
    val reflection by animateColorAsState(palette.reflection, spring(stiffness = Spring.StiffnessLow), label = "reflection")
    val shadow by animateColorAsState(palette.shadow, spring(stiffness = Spring.StiffnessLow), label = "tint")
    val scheme = remember(palette, dark) {
        if (dark) darkColorScheme(primary = palette.accent, surface = palette.background, onSurface = palette.ink)
        else lightColorScheme(primary = palette.accent, surface = palette.background, onSurface = palette.ink)
    }
    MaterialTheme(colorScheme = scheme) {
        content(palette.copy(reflection = reflection, shadow = shadow))
    }
}

@Composable
internal fun useGlassEffects(): Boolean {
    val context = LocalContext.current
    val view = LocalView.current
    // Sample on activity start or a theme change. The chrome preserves contrast in either mode.
    val power = context.getSystemService(PowerManager::class.java)
    val activity = context.getSystemService(ActivityManager::class.java)
    val highContrast = Build.VERSION.SDK_INT >= 34 &&
        (context.getSystemService(UiModeManager::class.java)?.contrast ?: 0f) >= .5f
    return view.isHardwareAccelerated && activity?.isLowRamDevice != true &&
        power?.isPowerSaveMode != true && !highContrast
}

@Composable
internal fun GlassChrome(
    colors: GlassColors,
    effects: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val radius = with(LocalDensity.current) { 4.dp.toPx() }
    val shader = remember(effects) {
        if (effects && Build.VERSION.SDK_INT >= 33) LensEffect.shader() else null
    }
    val blur = remember(effects, radius, shader) {
        if (effects && shader == null && Build.VERSION.SDK_INT >= 31) BlurEffect(radius, radius, TileMode.Clamp)
        else null
    }
    Box(modifier) {
        val filterLayer = if (blur != null) Modifier.graphicsLayer { renderEffect = blur } else Modifier
        Box(Modifier.matchParentSize().then(filterLayer).drawWithCache {
            val horizon = if (Build.VERSION.SDK_INT >= 33 && shader != null && !size.isEmpty()) {
                LensEffect.brush(shader, size, colors, radius)
            } else {
                Brush.linearGradient(listOf(colors.shadow, colors.background, colors.reflection),
                    start = Offset.Zero, end = Offset(size.width, size.height * 1.7f))
            }
            val light = Brush.radialGradient(listOf(colors.panel, Color.Transparent),
                center = Offset(size.width * .73f, size.height * .18f), radius = (size.width * .62f).coerceAtLeast(1f))
            onDrawBehind {
                drawRect(horizon)
                drawRect(light)
            }
        })
        content()
    }
}

internal fun Modifier.glassPanel(
    colors: GlassColors,
    effects: Boolean,
    energy: State<Float>,
    radiusDp: Int,
    opaque: Boolean = false,
): Modifier = drawWithCache {
    val radius = CornerRadius(radiusDp.dp.toPx())
    val edgeWidth = 1.dp.toPx()
    val specular = Brush.linearGradient(
        listOf(colors.panel, colors.reflection.copy(alpha = .46f), colors.ink.copy(alpha = .20f)),
        start = Offset.Zero, end = Offset(size.width * .65f, size.height),
    )
    val glint = Brush.linearGradient(
        listOf(Color.Transparent, colors.reflection.copy(alpha = .34f), Color.Transparent),
        start = Offset(size.width * .28f, size.height), end = Offset(size.width * .83f, 0f),
    )
    onDrawBehind {
        val amount = energy.value.coerceIn(0f, 1f)
        val opacity = when {
            !effects -> if (opaque) 1f else .58f + .34f * amount
            opaque -> .85f + .13f * amount
            else -> .47f + .42f * amount
        }
        drawRoundRect(colors.panel.copy(alpha = opacity), cornerRadius = radius)
        if (effects && amount > .01f) drawRoundRect(glint, alpha = amount, cornerRadius = radius)
        val inset = edgeWidth / 2f
        drawRoundRect(specular, topLeft = Offset(inset, inset),
            size = Size((size.width - edgeWidth).coerceAtLeast(0f), (size.height - edgeWidth).coerceAtLeast(0f)),
            cornerRadius = radius, style = Stroke(edgeWidth), alpha = .5f + .5f * amount)
    }
}

@RequiresApi(33)
private object LensEffect {
    private const val source = """
        uniform shader content;
        uniform float2 bounds;
        uniform float radius;

        half4 main(float2 p) {
            float2 uv = p / bounds;
            float wave = sin(uv.y * 3.14159);
            float2 q = p + float2((uv.x - 0.5) * wave * radius * 2.4,
                                  sin(uv.x * 6.28318) * radius * 0.43);
            float2 hi = bounds - float2(1.0);
            half4 color = content.eval(clamp(q, float2(0.0), hi)) * 0.50;
            color += content.eval(clamp(q + float2(radius, radius), float2(0.0), hi)) * 0.25;
            color += content.eval(clamp(q - float2(radius, radius), float2(0.0), hi)) * 0.25;
            return color;
        }
    """

    fun shader(): RuntimeShader? = try {
        RuntimeShader(source)
    } catch (_: IllegalArgumentException) {
        null
    }

    fun brush(shader: RuntimeShader, size: Size, colors: GlassColors, radius: Float): Brush {
        val background = LinearGradient(0f, 0f, size.width, size.height * 1.7f,
            intArrayOf(colors.shadow.toArgb(), colors.background.toArgb(), colors.reflection.toArgb()),
            null, Shader.TileMode.CLAMP)
        shader.setInputShader("content", background)
        shader.setFloatUniform("bounds", size.width, size.height)
        shader.setFloatUniform("radius", radius)
        return ShaderBrush(shader)
    }
}
