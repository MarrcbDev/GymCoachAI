package com.marrdev.gymcoachai

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CardElevation
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
internal fun Modifier.glassBlur(backdrop: GlassBackdrop?, radius: Dp = 64.dp): Modifier {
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
    tint: Color = Color.Unspecified,
    elevation: Dp = 0.dp,
): Modifier = this
    .then(
        if (elevation > 0.dp) Modifier.shadow(elevation, shape, clip = false, ambientColor = Color.Black, spotColor = Color.Black)
        else Modifier,
    )
    .clip(shape)
    .glassBlur(backdrop)
    .background(if (tint == Color.Unspecified) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.82f) else tint)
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

/** Brillo superior y borde con reflejo sobre cualquier contenedor, sin tocar sus colores (Material You). */
internal fun Modifier.glassSheen(shape: Shape): Modifier = this
    .clip(shape)
    .drawWithContent {
        drawContent()
        drawRect(
            Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.10f), Color.Transparent),
                endY = size.height * 0.65f,
            ),
        )
    }
    .border(1.dp, Brush.verticalGradient(GlassRim), shape)

/**
 * Sustituye a material3.Card en toda la app: con Liquid Glass activo añade brillo y borde de vidrio
 * manteniendo los colores del tema; apagado, es exactamente la Card normal.
 */
@Composable
fun Card(
    modifier: Modifier = Modifier,
    shape: Shape = CardDefaults.shape,
    colors: CardColors = CardDefaults.cardColors(),
    elevation: CardElevation = CardDefaults.cardElevation(),
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val glass = LocalGlassBackdrop.current != null
    androidx.compose.material3.Card(
        modifier = if (glass) modifier.glassSheen(shape) else modifier,
        shape = shape,
        colors = colors,
        elevation = elevation,
        border = border,
        content = content,
    )
}

@Composable
fun Card(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = CardDefaults.shape,
    colors: CardColors = CardDefaults.cardColors(),
    elevation: CardElevation = CardDefaults.cardElevation(),
    border: BorderStroke? = null,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val glass = LocalGlassBackdrop.current != null
    androidx.compose.material3.Card(
        onClick = onClick,
        modifier = if (glass) modifier.glassSheen(shape) else modifier,
        enabled = enabled,
        shape = shape,
        colors = colors,
        elevation = elevation,
        border = border,
        interactionSource = interactionSource,
        content = content,
    )
}

/** Toque muy suave: vibración de ~7 ms con poca amplitud (si el motor no permite amplitud, el tic estándar del sistema). */
internal fun softTick(view: android.view.View, amplitude: Int) {
    val vibrator = view.context.getSystemService(android.os.Vibrator::class.java)
    if (vibrator != null && vibrator.hasAmplitudeControl()) {
        vibrator.vibrate(android.os.VibrationEffect.createOneShot(7, amplitude.coerceIn(1, 255)))
    } else {
        view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
    }
}

/** Capa de esfera de cristal: profundidad en los bordes, brillo especular y reflejo inferior. */
@Composable
internal fun GlassOrbOverlay(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Canvas(modifier) {
        val s = size.minDimension
        drawCircle(
            Brush.radialGradient(
                colors = listOf(Color.Transparent, Color.Transparent, scheme.primary.copy(alpha = 0.16f), Color.Black.copy(alpha = 0.40f)),
                center = Offset(s * 0.42f, s * 0.38f),
                radius = s * 0.80f,
            ),
        )
        rotate(-28f, pivot = Offset(s * 0.36f, s * 0.2f)) {
            drawOval(
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.78f), Color.White.copy(alpha = 0f)),
                    startY = s * 0.08f,
                    endY = s * 0.30f,
                ),
                topLeft = Offset(s * 0.20f, s * 0.08f),
                size = Size(s * 0.36f, s * 0.22f),
            )
        }
        drawArc(
            Color.White.copy(alpha = 0.30f), 25f, 65f, false,
            topLeft = Offset(s * 0.12f, s * 0.12f),
            size = Size(s * 0.76f, s * 0.76f),
            style = Stroke(s * 0.025f, cap = StrokeCap.Round),
        )
    }
}

/** Orbe pequeño de cristal teñido con el color del sistema. */
@Composable
internal fun GlassOrb(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .shadow(8.dp, CircleShape, clip = false, ambientColor = scheme.primary, spotColor = scheme.primary)
            .clip(CircleShape)
            .background(scheme.primary.copy(alpha = 0.30f)),
    ) {
        GlassOrbOverlay(Modifier.matchParentSize())
        Box(Modifier.matchParentSize().border(1.dp, Brush.verticalGradient(GlassRim), CircleShape))
    }
}

/**
 * Foto de perfil como un ojo de buey de cristal: borde exterior claro, anillo oscuro y la foto
 * (sin deformar) en el centro, con un leve reflejo de vidrio encima.
 */
@Composable
internal fun GlassSphereAvatar(path: String, diameter: Dp, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .size(diameter)
            .shadow(18.dp, CircleShape, clip = false, ambientColor = scheme.primary, spotColor = scheme.primary)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.92f))
            .border(
                1.5.dp,
                Brush.linearGradient(listOf(Color.White.copy(alpha = 0.75f), Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.45f))),
                CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // Foto centrada, tal cual (sin lupa).
        ProfileAvatar(
            path, diameter * 0.68f,
            Modifier.border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape),
        )
        // Reflejos de cristal: sobre el anillo (arco) y un velo suave sobre la foto.
        Canvas(Modifier.matchParentSize()) {
            val s = size.minDimension
            drawArc(
                Color.White.copy(alpha = 0.40f), 200f, 70f, false,
                topLeft = Offset(s * 0.05f, s * 0.05f), size = Size(s * 0.90f, s * 0.90f),
                style = Stroke(s * 0.018f, cap = StrokeCap.Round),
            )
            drawArc(
                Color.White.copy(alpha = 0.18f), 20f, 50f, false,
                topLeft = Offset(s * 0.05f, s * 0.05f), size = Size(s * 0.90f, s * 0.90f),
                style = Stroke(s * 0.014f, cap = StrokeCap.Round),
            )
            val photo = s * 0.68f
            val photoTop = (s - photo) / 2f
            drawCircle(
                Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.16f), Color.Transparent),
                    start = Offset(photoTop, photoTop),
                    end = Offset(photoTop + photo * 0.7f, photoTop + photo * 0.7f),
                ),
                radius = photo / 2f,
            )
        }
    }
}

/** AlertDialog de toda la app: con Liquid Glass activo recibe brillo y borde de vidrio (colores del sistema intactos). */
@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    shape: Shape = AlertDialogDefaults.shape,
    containerColor: Color = AlertDialogDefaults.containerColor,
    iconContentColor: Color = AlertDialogDefaults.iconContentColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor,
    tonalElevation: Dp = AlertDialogDefaults.TonalElevation,
    properties: DialogProperties = DialogProperties(),
) {
    val glass = LocalGlassBackdrop.current != null
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = if (glass) modifier.glassSheen(shape) else modifier,
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        shape = shape,
        containerColor = containerColor,
        iconContentColor = iconContentColor,
        titleContentColor = titleContentColor,
        textContentColor = textContentColor,
        tonalElevation = tonalElevation,
        properties = properties,
    )
}
