package com.marrdev.gymcoachai

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Liquid Glass: todo lo que se dibuja "debajo" del vidrio se graba en una capa
 * ([GraphicsLayer]) y el vidrio vuelve a dibujar esa capa desenfocada detrás de sí mismo.
 */
internal class GlassBackdrop(val layer: GraphicsLayer) {
    /** Posición en la raíz del contenido grabado (para alinear el vidrio con lo que hay debajo). */
    var origin by mutableStateOf(Offset.Zero)
}

/** Capa de fondo de toda la app (la usa la barra inferior). Null = Liquid Glass apagado. */
internal val LocalGlassBackdrop = compositionLocalOf<GlassBackdrop?> { null }

/** Espacio que ocupa la barra flotante en la parte baja; las pantallas lo suman a su padding inferior. */
internal val LocalGlassInset = compositionLocalOf { 0.dp }

/** Alto de la barra y espacio total que reserva (barra + márgenes). */
internal val GlassBarHeight = 64.dp
internal val GlassBarReserve = 84.dp

@Composable
internal fun rememberGlassBackdrop(): GlassBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { GlassBackdrop(layer) }
}

/** Marca esta zona como "fondo": se dibuja normal y además queda grabada para que el vidrio la use. */
internal fun Modifier.recordBackdrop(backdrop: GlassBackdrop): Modifier = this
    .onGloballyPositioned { backdrop.origin = it.positionInRoot() }
    .drawWithContent {
        val w = size.width.roundToInt()
        val h = size.height.roundToInt()
        if (w > 0 && h > 0) {
            backdrop.layer.record(this, layoutDirection, IntSize(w, h)) {
                this@drawWithContent.drawContent()
            }
            drawLayer(backdrop.layer)
        } else {
            drawContent()
        }
    }

/** Dibuja detrás del elemento la capa de fondo, desenfocada (Android 12+). Sin fondo o en Android < 12 no hace nada. */
@Composable
internal fun Modifier.glassBlur(backdrop: GlassBackdrop?, radius: Dp = 38.dp): Modifier {
    val blurLayer = rememberGraphicsLayer()
    var position by remember { mutableStateOf(Offset.Zero) }
    val radiusPx = with(LocalDensity.current) { radius.toPx() }
    if (backdrop == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return this
    return this
        .onGloballyPositioned { position = it.positionInRoot() }
        .drawBehind {
            val w = size.width.roundToInt()
            val h = size.height.roundToInt()
            if (w > 0 && h > 0) {
                val delta = position - backdrop.origin
                blurLayer.renderEffect = BlurEffect(radiusPx, radiusPx, TileMode.Clamp)
                blurLayer.record(this, layoutDirection, IntSize(w, h)) {
                    translate(-delta.x, -delta.y) { drawLayer(backdrop.layer) }
                }
                drawLayer(blurLayer)
            }
        }
}

private val GlassTint = Color(0xFF0B0C10).copy(alpha = 0.76f)

private val GlassRim = listOf(
    Color.White.copy(alpha = 0.36f),
    Color.White.copy(alpha = 0.07f),
    Color.White.copy(alpha = 0.20f),
)

/**
 * Estilo completo de vidrio líquido: desenfoque del fondo (si hay [backdrop]), tinte,
 * brillo superior y borde con reflejo. Sin [backdrop] se ve igual pero sin desenfoque.
 */
@Composable
internal fun Modifier.liquidGlass(
    shape: Shape,
    backdrop: GlassBackdrop? = null,
    tint: Color = GlassTint,
    elevation: Dp = 0.dp,
): Modifier = this
    .then(
        if (elevation > 0.dp) Modifier.shadow(elevation, shape, clip = false, ambientColor = Color.Black, spotColor = Color.Black)
        else Modifier,
    )
    .clip(shape)
    .glassBlur(backdrop)
    .background(tint)
    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.11f), Color.Transparent, Color.White.copy(alpha = 0.04f))))
    .border(1.dp, Brush.verticalGradient(GlassRim), shape)

private const val LENS_AGSL = """
uniform shader content;
uniform float2 size;
uniform float strength;
half4 main(float2 coord) {
    float2 uv = coord / size * 2.0 - 1.0;
    float r2 = dot(uv, uv);
    float2 p = uv * (1.0 - strength * (1.0 - r2));
    float2 ca = uv * 0.04 * strength * r2;
    half4 base = content.eval((p + 1.0) * 0.5 * size);
    half4 c = base;
    c.r = content.eval((p + ca + 1.0) * 0.5 * size).r;
    c.b = content.eval((p - ca + 1.0) * 0.5 * size).b;
    return c;
}
"""

/** Distorsión de lente (abultamiento + leve aberración cromática) para la lupa. Android 13+. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class LensDistortion {
    private val shader = RuntimeShader(LENS_AGSL)

    fun effect(width: Float, height: Float, strength: Float): RenderEffect {
        shader.setFloatUniform("size", width, height)
        shader.setFloatUniform("strength", strength)
        return android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }
}
