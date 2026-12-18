package app.zsound.android.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.LruCache
import androidx.annotation.RequiresApi
import coil.Coil
import coil.request.ImageRequest
import coil.request.SuccessResult
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.zsound.android.model.AppThemeMode
import app.zsound.android.model.sizedThumb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

@Immutable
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
                surface = Color(0xFF0D0D10),
                cardFill = Color(0xFF121215),
                cardFillStrong = Color(0xFF18181D),
                accent = Color(0xFF2A5BF0),
                accentLight = Color(0xFF8FB0FF),
                violet = Color(0xFF7A5CFF),
                textPrimary = Color(0xFFF5F5F7),
                textSecondary = Color(0xFFD4D4D8),
                textMuted = Color(0xFF8E8E93),
                edge = Color.White.copy(alpha = 0.065f),
                glassBg = Color(0xFF000000).copy(alpha = 0.84f)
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
                textPrimary = Color(0xFFF5F5F7),
                textSecondary = Color(0xFFD7DEEC),
                textMuted = Color(0xFFA1A1AA),
                edge = Color.White.copy(alpha = 0.10f),
                glassBg = Color(0xFF0D152C).copy(alpha = 0.88f)
            )
        }
    }
}

private const val GLASMIO_AGSL = """
uniform shader content;
uniform float2 resolution;
uniform float cornerRadius;
uniform float4 tintColor;
uniform float maxLuma;
uniform float pressGlow;

float sdRoundedBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

half4 main(float2 fragCoord) {
    float2 safeRes = max(resolution, float2(2.0));
    float2 halfSize = safeRes * 0.5;
    float r = clamp(cornerRadius, 1.0, min(halfSize.x, halfSize.y));
    float2 p = fragCoord - halfSize;
    float d = sdRoundedBox(p, halfSize, r);

    // Optical edge normal & subtle Glasmio inward refraction near the glass rim
    float2 eps = float2(1.5, 0.0);
    float2 grad = float2(
        sdRoundedBox(p + eps.xy, halfSize, r) - sdRoundedBox(p - eps.xy, halfSize, r),
        sdRoundedBox(p + eps.yx, halfSize, r) - sdRoundedBox(p - eps.yx, halfSize, r)
    );
    float gradLen = max(length(grad), 0.001);
    float2 normal = grad / gradLen;
    float rimMask = smoothstep(-20.0, 0.0, d);
    float2 samplePos = clamp(fragCoord - normal * (rimMask * 5.5), float2(1.0), safeRes - float2(1.0));
    half4 src = content.eval(samplePos);

    // Glasmio recovered max-luma transform + chroma recovery
    half Y = dot(src.rgb, half3(0.2126, 0.7152, 0.0722));
    half gain = clamp(half(1.0) - Y * half(1.0 - maxLuma), half(0.0), half(1.0));
    half3 adjusted = mix(half3(gain * Y), gain * src.rgb, half(1.0) + half(0.3) * (half(1.0) - gain));

    half3 tinted = mix(adjusted, half3(tintColor.rgb), half(tintColor.a * 0.78));
    // Upper specular glint & press boost
    float upperLight = smoothstep(halfSize.y * 0.6, -halfSize.y, p.y);
    tinted += half3(0.08 * upperLight + 0.06 * pressGlow);
    tinted += half3(rimMask * 0.09);

    return half4(clamp(tinted, half3(0.0), half3(1.0)), src.a);
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun buildGlasmioRenderEffect(
    width: Float,
    height: Float,
    cornerRadiusPx: Float,
    tint: Color,
    maxLuma: Float,
    pressGlow: Float
): RenderEffect? = runCatching {
    val blur = RenderEffect.createBlurEffect(20f, 20f, Shader.TileMode.CLAMP)
    val shader = RuntimeShader(GLASMIO_AGSL).apply {
        setFloatUniform("resolution", width, height)
        setFloatUniform("cornerRadius", cornerRadiusPx)
        setFloatUniform("tintColor", tint.red, tint.green, tint.blue, tint.alpha)
        setFloatUniform("maxLuma", maxLuma)
        setFloatUniform("pressGlow", pressGlow)
    }
    val optical = RenderEffect.createRuntimeShaderEffect(shader, "content")
    RenderEffect.createChainEffect(optical, blur)
}.getOrNull()

@Composable
fun GlassSurface(
    palette: ZSPalette,
    cornerRadius: Dp = 26.dp,
    accentGlow: Color = palette.accent,
    pressGlow: Float = 0f,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val cornerRadiusPx = with(LocalDensity.current) { cornerRadius.toPx() }
    val isAndroid13Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val isAndroid12Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val topFill = if (palette.isAmoled) Color(0xFF16161F).copy(alpha = 0.62f) else Color(0xFF142854).copy(alpha = 0.64f)
    val bottomFill = if (palette.isAmoled) Color(0xFF0A0A10).copy(alpha = 0.70f) else Color(0xFF0B1736).copy(alpha = 0.72f)
    val borderBrush = Brush.linearGradient(
        colors = if (palette.isAmoled) {
            listOf(
                Color.White.copy(alpha = 0.28f),
                Color.White.copy(alpha = 0.06f),
                Color.White.copy(alpha = 0.16f)
            )
        } else {
            listOf(
                Color.White.copy(alpha = 0.30f),
                palette.accentLight.copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.14f)
            )
        }
    )
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(topFill, bottomFill)
                )
            )
            .border(width = 1.dp, brush = borderBrush, shape = shape)
    ) {
        if (isAndroid12Plus) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        if (size.width > 2f && size.height > 2f) {
                            renderEffect = if (isAndroid13Plus) {
                                buildGlasmioRenderEffect(
                                    width = size.width,
                                    height = size.height,
                                    cornerRadiusPx = cornerRadiusPx,
                                    tint = if (palette.isAmoled) Color(0xFF16161F).copy(alpha = 0.40f) else accentGlow.copy(alpha = 0.42f),
                                    maxLuma = if (palette.isAmoled) 0.58f else 0.72f,
                                    pressGlow = pressGlow
                                )?.asComposeRenderEffect()
                            } else {
                                runCatching {
                                    RenderEffect.createBlurEffect(
                                        20f,
                                        20f,
                                        Shader.TileMode.CLAMP
                                    ).asComposeRenderEffect()
                                }.getOrNull()
                            }
                        }
                    }
                    .background(
                        Brush.verticalGradient(
                            colors = if (palette.isAmoled) {
                                listOf(
                                    Color.White.copy(alpha = 0.14f),
                                    Color.White.copy(alpha = 0.03f),
                                    Color.Transparent
                                )
                            } else {
                                listOf(
                                    palette.accentLight.copy(alpha = 0.18f),
                                    Color.White.copy(alpha = 0.04f),
                                    Color.Transparent
                                )
                            }
                        )
                    )
            )
        }
        content()
    }
}

/**
 * Theme-adaptive translucent Liquid Glass surface tuned for 120 Hz scrolling lists & tiles:
 * smoked glass on Pure OLED Dark and sapphire glass on Zsound Blue.
 */
fun Modifier.darkLiquidGlass(
    cornerRadius: Dp = 12.dp,
    tint: Color? = null,
    tintAlpha: Float? = null,
    borderAlpha: Float = 0.16f,
    palette: ZSPalette? = null
): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    val isBlue = palette != null && !palette.isAmoled
    val topColor = when {
        tint != null -> tint.copy(alpha = tintAlpha ?: 0.50f)
        isBlue -> Color(0xFF1A3570).copy(alpha = tintAlpha ?: 0.50f)
        else -> Color(0xFF1B1B24).copy(alpha = tintAlpha ?: 0.54f)
    }
    val bottomColor = when {
        tint != null -> tint.copy(alpha = (tintAlpha ?: 0.50f) * 0.85f)
        isBlue -> Color(0xFF0E1E45).copy(alpha = (tintAlpha ?: 0.50f) * 0.88f)
        else -> Color(0xFF101017).copy(alpha = (tintAlpha ?: 0.54f) * 0.85f)
    }
    val sheenColors = if (isBlue) {
        listOf(
            palette!!.accentLight.copy(alpha = 0.18f),
            Color.White.copy(alpha = 0.04f),
            Color.Transparent
        )
    } else {
        listOf(
            Color.White.copy(alpha = 0.14f),
            Color.White.copy(alpha = 0.03f),
            Color.Transparent
        )
    }
    val borderBrush = Brush.linearGradient(
        colors = if (isBlue) {
            listOf(
                Color.White.copy(alpha = (borderAlpha + 0.10f).coerceAtMost(0.42f)),
                palette!!.accentLight.copy(alpha = 0.18f),
                Color.White.copy(alpha = 0.10f)
            )
        } else {
            listOf(
                Color.White.copy(alpha = (borderAlpha + 0.06f).coerceAtMost(0.36f)),
                Color.White.copy(alpha = 0.06f),
                Color.White.copy(alpha = 0.12f)
            )
        }
    )
    return this
        .clip(shape)
        .background(Brush.verticalGradient(colors = listOf(topColor, bottomColor)))
        .background(Brush.linearGradient(colors = sheenColors))
        .border(0.9.dp, borderBrush, shape)
}

@Composable
fun CategoryTileIcon(
    icon: ImageVector,
    size: Dp = 54.dp,
    cornerRadius: Dp = 10.dp,
    iconSize: Dp = 22.dp,
    tint: Color = Color.White,
    palette: ZSPalette? = null,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .darkLiquidGlass(cornerRadius = cornerRadius, palette = palette),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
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

object DominantColorCache {
    private val cache = LruCache<String, Int>(80)

    fun clear() {
        cache.evictAll()
    }

    suspend fun extract(context: Context, url: String): Color? {
        if (url.isBlank()) return null
        val thumb = sizedThumb(url, 64)
        cache.get(thumb)?.let { return Color(it) }
        return withContext(Dispatchers.Default) {
            val req = ImageRequest.Builder(context)
                .data(thumb)
                .size(32, 32)
                .allowHardware(false)
                .build()
            val result = runCatching { Coil.imageLoader(context).execute(req) }.getOrNull() as? SuccessResult
            val drawable = result?.drawable ?: return@withContext null
            val bmp = (drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: return@withContext null
            val sampled = sampleBitmap(bmp) ?: return@withContext null
            cache.put(thumb, sampled)
            Color(sampled)
        }
    }

    private fun sampleBitmap(bmp: Bitmap): Int? {
        val w = bmp.width
        val h = bmp.height
        if (w <= 0 || h <= 0) return null
        var weightedR = 0.0
        var weightedG = 0.0
        var weightedB = 0.0
        var totalWeight = 0.0
        val stepX = (w / 16).coerceAtLeast(1)
        val stepY = (h / 16).coerceAtLeast(1)
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val px = bmp.getPixel(x, y)
                val r = AndroidColor.red(px) / 255.0
                val g = AndroidColor.green(px) / 255.0
                val b = AndroidColor.blue(px) / 255.0
                val maxC = maxOf(r, g, b)
                val minC = minOf(r, g, b)
                val sat = if (maxC > 0) (maxC - minC) / maxC else 0.0
                val lum = 0.2126 * r + 0.7152 * g + 0.0722 * b
                if (lum in 0.07..0.93) {
                    val weight = (0.25 + sat * 2.2) * (1.15 - abs(lum - 0.5))
                    weightedR += r * weight
                    weightedG += g * weight
                    weightedB += b * weight
                    totalWeight += weight
                }
                x += stepX
            }
            y += stepY
        }
        if (totalWeight <= 0.0) return null
        val hsv = FloatArray(3)
        AndroidColor.RGBToHSV(
            ((weightedR / totalWeight) * 255).toInt().coerceIn(0, 255),
            ((weightedG / totalWeight) * 255).toInt().coerceIn(0, 255),
            ((weightedB / totalWeight) * 255).toInt().coerceIn(0, 255),
            hsv
        )
        hsv[1] = (hsv[1] * 1.15f).coerceIn(0.32f, 0.88f)
        hsv[2] = hsv[2].coerceIn(0.38f, 0.58f)
        return AndroidColor.HSVToColor(hsv)
    }
}
