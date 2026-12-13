package dev.cat.browser

import android.app.ActivityManager
import android.app.UiModeManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.os.PowerManager
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object GlassMotion {
    val press = spring<Float>(Spring.DampingRatioNoBouncy, 950f)
    val settle = spring<Float>(.84f, 540f)
    val move = spring<Float>(Spring.DampingRatioNoBouncy, 680f)
}

@Immutable
internal data class GlassColors(
    val dark: Boolean,
    val background: Color,
    val panel: Color,
    val ink: Color,
    val muted: Color,
    val accent: Color,
    val reflection: Color,
) {
    companion object {
        fun forTheme(dark: Boolean) = if (dark) {
            GlassColors(true, Color(0xFF121722), Color(0xFF232938), Color(0xFFF7F8FC),
                Color(0xFFBFC8DB), Color(0xFF87D0FF), Color(0xFFABCAFF))
        } else {
            GlassColors(false, Color(0xFFE0E7F7), Color(0xFFF3F6FE), Color(0xFF161C29),
                Color(0xFF444E65), Color(0xFF245CAE), Color(0xFF618ED2))
        }
    }
}

private val LocalArtwork = compositionLocalOf<Bitmap?> { null }
internal val LocalHardwareGlass = compositionLocalOf { false }

@Composable
internal fun BrowserTheme(dark: Boolean, content: @Composable (GlassColors) -> Unit) {
    val resources = LocalContext.current.resources
    val pictures by produceState<Map<Boolean, Bitmap>>(emptyMap(), resources) {
        val first = dark
        val primary = withContext(Dispatchers.IO) {
            BitmapFactory.decodeResource(resources, if (first) R.drawable.glass_dark else R.drawable.glass_light)
        }
        value = mapOf(first to primary)
        val secondary = withContext(Dispatchers.IO) {
            BitmapFactory.decodeResource(resources, if (first) R.drawable.glass_light else R.drawable.glass_dark)
        }
        value = mapOf(first to primary, !first to secondary)
    }
    val palette = remember(dark) { GlassColors.forTheme(dark) }
    val scheme = remember(palette) {
        if (dark) darkColorScheme(primary = palette.accent, surface = palette.background, onSurface = palette.ink)
        else lightColorScheme(primary = palette.accent, surface = palette.background, onSurface = palette.ink)
    }
    CompositionLocalProvider(LocalArtwork provides pictures[dark], LocalHardwareGlass provides hardwareGlass()) {
        MaterialTheme(colorScheme = scheme) { content(palette) }
    }
}

@Composable
private fun hardwareGlass(): Boolean {
    val context = LocalContext.current
    val view = LocalView.current
    var supported by remember(view) { mutableStateOf(false) }
    DisposableEffect(context, view) {
        val power = context.getSystemService(PowerManager::class.java)
        val activity = context.getSystemService(ActivityManager::class.java)
        val ui = context.getSystemService(UiModeManager::class.java)
        fun refresh() {
            val highContrast = Build.VERSION.SDK_INT >= 34 && (ui?.contrast ?: 0f) >= .5f
            supported = view.isHardwareAccelerated && activity?.isLowRamDevice != true &&
                power?.isPowerSaveMode != true && !highContrast
        }
        val attach = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = refresh()
            override fun onViewDetachedFromWindow(view: View) = Unit
        }
        val battery = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = refresh()
        }
        view.addOnAttachStateChangeListener(attach)
        ContextCompat.registerReceiver(context, battery, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        val contrast = if (Build.VERSION.SDK_INT >= 34) UiModeManager.ContrastChangeListener { refresh() } else null
        if (Build.VERSION.SDK_INT >= 34 && contrast != null) ui?.addContrastChangeListener(context.mainExecutor, contrast)
        refresh()
        onDispose {
            view.removeOnAttachStateChangeListener(attach)
            context.unregisterReceiver(battery)
            if (Build.VERSION.SDK_INT >= 34 && contrast != null) ui?.removeContrastChangeListener(contrast)
        }
    }
    return supported
}

@Composable
internal fun GlassBackdrop(colors: GlassColors, enabled: Boolean, modifier: Modifier = Modifier,
                          chrome: Boolean = false) {
    val image = LocalArtwork.current
    val hardware = LocalHardwareGlass.current
    val blur = remember(enabled, hardware, chrome) {
        if (enabled && hardware && chrome && Build.VERSION.SDK_INT in 31..32) {
            BlurEffect(5f, 5f, TileMode.Clamp)
        } else null
    }
    Crossfade(image.takeIf { enabled }, modifier, animationSpec = GlassMotion.move, label = "artwork theme") { frame ->
        Box(Modifier.fillMaxSize().then(if (blur != null) Modifier.graphicsLayer { renderEffect = blur } else Modifier)
            .drawWithCache {
                val brush = if (frame != null && !size.isEmpty()) {
                    ShaderBrush(artworkShader(frame, size.width, size.height * if (chrome) 5f else 1f))
                } else null
                onDrawBehind {
                    if (brush == null) drawRect(colors.background) else drawRect(brush)
                    if (chrome) drawRect(colors.background.copy(alpha = if (colors.dark) .36f else .20f))
                }
            })
    }
}

@Composable
internal fun GlassChrome(colors: GlassColors, effects: Boolean, modifier: Modifier = Modifier,
                         backdrop: Boolean = true, content: @Composable BoxScope.() -> Unit) {
    Box(modifier) {
        if (backdrop) GlassBackdrop(colors, effects, Modifier.matchParentSize(), chrome = true)
        content()
    }
}

internal fun Modifier.glassPanel(
    colors: GlassColors,
    effects: Boolean,
    energy: State<Float>,
    radiusDp: Int,
    opaque: Boolean = false,
    refract: Boolean = true,
): Modifier = composed {
    val image = LocalArtwork.current
    val hardware = LocalHardwareGlass.current
    val compiler = remember(hardware) {
        lazy(LazyThreadSafetyMode.NONE) {
            if (hardware && Build.VERSION.SDK_INT >= 33) Lens.shader() else null
        }
    }
    val shader = if (effects && refract && image != null) compiler.value else null
    var origin by remember { mutableStateOf(Offset.Zero) }
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    val geometry = if (shader == null) Modifier else Modifier.onGloballyPositioned { coordinates ->
        origin = coordinates.positionInRoot()
        var root = coordinates
        while (root.parentLayoutCoordinates != null) root = checkNotNull(root.parentLayoutCoordinates)
        bounds = root.size
    }
    this.then(geometry).drawWithCache {
        val radius = radiusDp.dp.toPx().coerceAtMost(size.minDimension * .5f)
        val corner = CornerRadius(radius)
        val lens = if (Build.VERSION.SDK_INT >= 33 && shader != null && image != null && bounds.width > 0 &&
            bounds.height > 0 && !size.isEmpty() && origin != Offset.Unspecified) {
            Lens.brush(shader, image, size, origin, bounds, radius, 10.dp.toPx(), colors)
        } else null
        val reflect = Brush.linearGradient(
            0f to Color.White.copy(alpha = if (colors.dark) .36f else .88f),
            .31f to Color.White.copy(alpha = if (colors.dark) .08f else .28f),
            .62f to colors.reflection.copy(alpha = .14f),
            1f to colors.reflection.copy(alpha = if (colors.dark) .49f else .64f),
            start = Offset.Zero, end = Offset(size.width * .76f, size.height),
        )
        val glow = Brush.radialGradient(listOf(colors.reflection.copy(alpha = .48f), Color.Transparent),
            Offset(size.width * .79f, size.height * .58f), (size.maxDimension * .64f).coerceAtLeast(1f))
        val thickness = (if (effects) 1.dp else .65.dp).toPx()
        val stroke = if (effects) reflect else SolidColor(colors.muted.copy(alpha = .24f))
        onDrawBehind {
            val amount = energy.value.coerceIn(0f, 1f)
            if (lens != null) {
                drawRoundRect(lens, cornerRadius = corner)
            } else {
                val coverage = if (!effects || opaque) .96f else .57f + .27f * amount
                drawRoundRect(colors.panel.copy(alpha = coverage), cornerRadius = corner)
            }
            if (effects) {
                drawRoundRect(glow, alpha = .20f + .57f * amount, cornerRadius = corner)
                if (opaque && lens != null) {
                    drawRoundRect(colors.panel.copy(alpha = if (colors.dark) .30f else .37f), cornerRadius = corner)
                }
            } else if (amount > .5f) {
                drawRoundRect(colors.accent.copy(alpha = .08f * amount), cornerRadius = corner)
            }
            drawRoundRect(stroke, topLeft = Offset(thickness / 2f, thickness / 2f),
                size = Size((size.width - thickness).coerceAtLeast(0f), (size.height - thickness).coerceAtLeast(0f)),
                cornerRadius = corner, style = Stroke(thickness), alpha = .66f + .34f * amount)
        }
    }
}

private fun artworkShader(image: Bitmap, width: Float, height: Float, x: Float = 0f, y: Float = 0f): BitmapShader {
    return BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
        setLocalMatrix(Matrix().apply {
            setScale(width / image.width, height / image.height)
            postTranslate(x, y)
        })
        if (Build.VERSION.SDK_INT >= 33) setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
    }
}

@RequiresApi(33)
private object Lens {
    private const val source = """
        uniform shader artwork;
        uniform float2 bounds;
        uniform float corner;
        uniform float bend;
        layout(color) uniform half4 tint;

        half4 main(float2 p) {
            float2 middle = bounds * .5;
            float2 d = p - middle;
            float2 rounded = abs(d) - max(middle - corner, float2(0.0));
            float sdf = length(max(rounded, float2(0.0))) +
                min(max(rounded.x, rounded.y), 0.0) - corner;
            float edge = 1.0 - smoothstep(0.0, bend * 1.4, -sdf);
            float2 towardCenter = d / max(middle, float2(1.0));
            float2 q = p - towardCenter * (bend * .56 + edge * bend * 1.75);
            float2 spread = float2(0.50, -0.31) * bend;
            half4 sample = artwork.eval(q) * .52 +
                (artwork.eval(q - spread) + artwork.eval(q + spread)) * .24;
            half4 result = mix(sample, tint, .58);
            half shine = half(edge * edge * (.24 + .38 * clamp(-towardCenter.y, 0.0, 1.0)));
            return mix(result, half4(.77, .87, 1.0, 1.0), shine * .34);
        }
    """

    fun shader(): RuntimeShader? = try {
        RuntimeShader(source)
    } catch (_: IllegalArgumentException) {
        null
    }

    fun brush(shader: RuntimeShader, image: Bitmap, size: Size, origin: Offset, viewport: IntSize,
              radius: Float, bend: Float, colors: GlassColors): Brush {
        shader.setInputShader("artwork", artworkShader(image, viewport.width.toFloat(),
            viewport.height.toFloat(), -origin.x, -origin.y))
        shader.setFloatUniform("bounds", size.width, size.height)
        shader.setFloatUniform("corner", radius)
        shader.setFloatUniform("bend", bend)
        shader.setColorUniform("tint", colors.panel.toArgb())
        return ShaderBrush(shader)
    }
}
