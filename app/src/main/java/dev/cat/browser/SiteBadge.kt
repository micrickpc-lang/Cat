package dev.cat.browser

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun SiteBadge(name: String, colors: GlassColors, modifier: Modifier = Modifier, branded: Boolean = true) {
    val brand = name.takeIf { branded }
    val hue = when (brand) {
        "DuckDuckGo" -> Color(0xFFCE5137)
        "Brave Search" -> Color(0xFFD04320)
        "Startpage" -> Color(0xFF434994)
        "Bing" -> Color(0xFF176B97)
        "Yahoo" -> Color(0xFF632CB8)
        "Yandex" -> Color(0xFFCF322A)
        "YouTube" -> Color(0xFFD72323)
        "GitHub" -> Color(0xFF252530)
        else -> Color.White
    }
    Box(modifier.background(hue, CircleShape), contentAlignment = Alignment.Center) {
        when (brand) {
            "Google" -> Canvas(Modifier.fillMaxSize()) {
                val side = size.minDimension * .62f
                val start = Offset((size.width - side) / 2f, (size.height - side) / 2f)
                val stroke = Stroke(side * .23f)
                val box = Size(side, side)
                drawArc(Color(0xFF4285F4), -2f, 50f, false, start, box, style = stroke)
                drawArc(Color(0xFF34A853), 48f, 93f, false, start, box, style = stroke)
                drawArc(Color(0xFFFBBC05), 141f, 55f, false, start, box, style = stroke)
                drawArc(Color(0xFFEA4335), 196f, 111f, false, start, box, style = stroke)
                drawLine(Color(0xFF4285F4), center, Offset(center.x + side * .56f, center.y), stroke.width)
            }
            "YouTube" -> Canvas(Modifier.fillMaxSize()) {
                val triangle = Path().apply {
                    moveTo(size.width * .39f, size.height * .28f)
                    lineTo(size.width * .39f, size.height * .72f)
                    lineTo(size.width * .73f, size.height * .50f)
                    close()
                }
                drawPath(triangle, Color.White)
            }
            "Startpage" -> BrowserGlyph(Glyph.Search, Color.White, Modifier.size(19.dp))
            else -> Text(
                when (brand) {
                    "Yandex" -> "Я"
                    "Yahoo" -> "Y!"
                    "GitHub" -> "GH"
                    else -> name.take(1).uppercase()
                },
                color = if (hue == Color.White) colors.ink.takeUnless { colors.dark } ?: Color(0xFF212633) else Color.White,
                fontSize = 14.sp, fontWeight = FontWeight.Bold,
                fontFamily = if (brand == "Wikipedia") FontFamily.Serif else FontFamily.SansSerif,
            )
        }
    }
}
