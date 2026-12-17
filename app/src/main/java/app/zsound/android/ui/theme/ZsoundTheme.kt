package app.zsound.android.ui.theme

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.zsound.android.model.AppThemeMode

data class ZSPalette(
    val isAmoled: Boolean,
    val bg: Color,
    val surface: Color,
    val cardFill: Color,
    val cardFillStrong: Color,
    val accent: Color,
    val accentLight: Color,
    val violet: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val edge: Color,
    val glassBg: Color
) {
    companion object {
        fun forMode(mode: AppThemeMode): ZSPalette = when (mode) {
            AppThemeMode.AMOLED -> ZSPalette(
                isAmoled = true,
                bg = Color(0xFF000000),
                surface = Color(0xFF0A0A0C),
                cardFill = Color.White.copy(alpha = 0.065f),
                cardFillStrong = Color.White.copy(alpha = 0.11f),
                accent = Color(0xFF2A5BF0),
                accentLight = Color(0xFF8FB0FF),
                violet = Color(0xFF7A5CFF),
                textPrimary = Color(0xFFFFFFFF),
                textSecondary = Color(0xFFE2E6F0),
                textMuted = Color(0xFF8A909E),
                edge = Color.White.copy(alpha = 0.11f),
                glassBg = Color(0xFF0E1018).copy(alpha = 0.78f)
            )
            AppThemeMode.ZSOUND -> ZSPalette(
                isAmoled = false,
                bg = Color(0xFF060B19),
                surface = Color(0xFF0D1426),
                cardFill = Color.White.copy(alpha = 0.07f),
                cardFillStrong = Color.White.copy(alpha = 0.12f),
                accent = Color(0xFF2A5BF0),
                accentLight = Color(0xFF8FB0FF),
                violet = Color(0xFF7A5CFF),
                textPrimary = Color(0xFFF4F6FB),
                textSecondary = Color(0xFFD7DEEC),
                textMuted = Color(0xFF8089A0),
                edge = Color.White.copy(alpha = 0.10f),
                glassBg = Color(0xFF0D152C).copy(alpha = 0.76f)
            )
        }
    }
}

@Composable
fun GlassSurface(
    palette: ZSPalette,
    cornerRadius: Dp = 26.dp,
    accentGlow: Color = palette.accent,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val isAndroid12Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val glassAlpha = if (isAndroid12Plus) 0.72f else 0.90f
    val borderBrush = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.14f),
            Color.White.copy(alpha = 0.05f),
            palette.accentLight.copy(alpha = 0.12f)
        )
    )
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        palette.glassBg.copy(alpha = glassAlpha),
                        palette.surface.copy(alpha = if (isAndroid12Plus) 0.86f else 0.95f)
                    )
                )
            )
            .border(width = 1.dp, brush = borderBrush, shape = shape)
    ) {
        if (isAndroid12Plus) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        if (size.width > 0f && size.height > 0f) {
                            renderEffect = runCatching {
                                RenderEffect.createBlurEffect(
                                    18f,
                                    18f,
                                    Shader.TileMode.CLAMP
                                ).asComposeRenderEffect()
                            }.getOrNull()
                        }
                    }
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                accentGlow.copy(alpha = 0.14f),
                                Color.White.copy(alpha = 0.03f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }
        content()
    }
}

@Composable
fun ZsoundLogoMark(size: Dp = 30.dp, modifier: Modifier = Modifier) {
    val radius = size * 0.26f
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF3D7BFF), Color(0xFF2452E0), Color(0xFF142E8F))
                )
            )
            .border(0.75.dp, Color.White.copy(alpha = 0.26f), RoundedCornerShape(radius)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size * 0.52f)) {
            val w = this.size.width
            val h = this.size.height
            val path = Path().apply {
                moveTo(0f, 0f)
                lineTo(w, 0f)
                lineTo(0f, h)
                lineTo(w, h)
            }
            drawPath(
                path = path,
                color = Color.White,
                style = Stroke(width = w * 0.24f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

fun colorFromHex(hex: String): Color {
    val clean = hex.trimStart('#')
    val rgb = clean.toLongOrNull(16) ?: 0x2A5BF0L
    return Color(0xFF000000L or (rgb and 0xFFFFFFL))
}
