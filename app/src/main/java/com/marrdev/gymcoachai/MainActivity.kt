package com.marrdev.gymcoachai

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.IntSize
import androidx.core.content.ContextCompat
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    private val vm: GymViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                val ctx = applicationContext
                return GymViewModel(ctx, GymDatabase.get(ctx), ApiKeyVault(ctx)) as T
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLogger.install(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent { GymTheme(dynamic = vm.dynamicColor) { GymApp(vm) } }
    }

    override fun onStart() {
        super.onStart()
        vm.onAppForeground()
    }
}

private data class TabItem(val title: String, val selected: ImageVector, val unselected: ImageVector)

private val tabs = listOf(
    TabItem("Inicio", Icons.Rounded.Home, Icons.Outlined.Home),
    TabItem("Coach IA", Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome),
    TabItem("Rutinas", Icons.Rounded.FitnessCenter, Icons.Outlined.FitnessCenter),
    TabItem("Agenda", Icons.Rounded.CalendarMonth, Icons.Outlined.CalendarMonth),
    TabItem("Ajustes", Icons.Rounded.Settings, Icons.Outlined.Settings),
)

@Composable
fun GymApp(vm: GymViewModel) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var crash by remember { mutableStateOf(CrashLogger.pending(context)) }

    when {
        // Mientras se lee la base de datos no se muestra nada (así el registro no parpadea).
        vm.loading -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        // Sin perfil: bienvenida (Google, correo o local) y después el registro.
        vm.user == null -> Onboarding(vm)
        else -> MainShell(vm)
    }

    // Si la app se cerró por un error, se muestra el informe para poder copiarlo.
    val report = crash
    if (report != null) {
        AlertDialog(
            onDismissRequest = { CrashLogger.clear(context); crash = null },
            title = { Text("La app se cerró la última vez") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Copia este informe y envíalo al desarrollador:", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(report.take(3000), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            },
            confirmButton = { TextButton(onClick = { clipboard.setText(AnnotatedString(report)) }) { Text("Copiar") } },
            dismissButton = { TextButton(onClick = { CrashLogger.clear(context); crash = null }) { Text("Cerrar") } },
        )
    }
}

@Composable
private fun Onboarding(vm: GymViewModel) {
    var local by rememberSaveable { mutableStateOf(false) }
    when {
        // Sin Firebase configurado no hay nada que elegir: registro local directo.
        !vm.authAvailable -> RegistrationScreen(vm, onBack = null)
        vm.account != null || local -> RegistrationScreen(vm, onBack = { local = false })
        else -> WelcomeScreen(vm, onLocal = { local = true })
    }
}

/** Barra original: se conserva como alternativa clásica en Ajustes. */
@Composable
private fun ClassicBottomBar(selectedTab: String, onTabSelected: (String) -> Unit) {
    NavigationBar {
        tabs.forEach { item ->
            val selected = selectedTab == item.title
            NavigationBarItem(
                selected = selected,
                onClick = { onTabSelected(item.title) },
                icon = { Icon(if (selected) item.selected else item.unselected, contentDescription = null) },
                label = { Text(item.title, maxLines = 1) },
            )
        }
    }
}

/**
 * Barra flotante estilo iOS 26: cápsula de vidrio con el fondo desenfocado, selector que se
 * desliza con rebote y, al tocar o arrastrar, una lupa de vidrio que crece y amplía los iconos.
 */
@Composable
private fun LiquidGlassHoldBar(
    selectedTab: String,
    onTabSelected: (String) -> Unit,
    backdrop: GlassBackdrop?,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val count = tabs.size
    val selectedIndex = tabs.indexOfFirst { it.title == selectedTab }.coerceAtLeast(0)
    var pressing by remember { mutableStateOf(false) }
    // Posiciones en "unidades de pestaña" (0..count) para no depender del ancho al animar.
    var fingerUnits by remember { mutableFloatStateOf(selectedIndex + 0.5f) }
    var barWidthPx by remember { mutableFloatStateOf(0f) }
    val currentOnSelected by rememberUpdatedState(onTabSelected)

    val centerUnits by animateFloatAsState(
        targetValue = if (pressing) fingerUnits.coerceIn(0.5f, count - 0.5f) else selectedIndex + 0.5f,
        animationSpec = if (pressing) spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium)
        else spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
        label = "glassCenter",
    )
    val lens by animateFloatAsState(
        targetValue = if (pressing) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMedium),
        label = "glassLens",
    )
    val lensAmount = lens.coerceIn(0f, 1.15f)
    val activeIndex = if (pressing) centerUnits.toInt().coerceIn(0, count - 1) else selectedIndex

    // Vibración muy suave al tocar y cada vez que la lupa cambia de pestaña.
    val view = LocalView.current
    var wasPressing by remember { mutableStateOf(false) }
    LaunchedEffect(pressing, activeIndex) {
        if (pressing) softTick(view, if (!wasPressing) 20 else 12)
        wasPressing = pressing
    }
    val scheme = MaterialTheme.colorScheme
    val distortion = remember { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) LensDistortion() else null }

    val barHeightPx = with(density) { GlassBarHeight.toPx() }
    val padPx = with(density) { 5.dp.toPx() }
    val itemPx = barWidthPx / count

    Box(modifier.fillMaxWidth().height(GlassBarHeight)) {
        // Cápsula de vidrio (desenfoca lo que pasa por debajo).
        Box(Modifier.matchParentSize().liquidGlass(CircleShape, backdrop, elevation = 14.dp))

        Box(
            Modifier
                .matchParentSize()
                .onSizeChanged { barWidthPx = it.width.toFloat() }
                .pointerInput(count) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        fingerUnits = down.position.x / size.width * count
                        // Un toque corto solo cambia de pestaña (la esfera mate se desliza). La lupa de vidrio
                        // aparece únicamente al mantener pulsado o al arrastrar.
                        val outcome = withTimeoutOrNull(170L) {
                            var result = 0
                            while (result == 0) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed) {
                                    result = 1
                                } else if (kotlin.math.abs(change.position.x - down.position.x) > viewConfiguration.touchSlop) {
                                    result = 2
                                }
                            }
                            result
                        }
                        if (outcome == 1) {
                            currentOnSelected(tabs[fingerUnits.toInt().coerceIn(0, count - 1)].title)
                            return@awaitEachGesture
                        }
                        pressing = true
                        var released = false
                        while (!released) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                released = true
                            } else {
                                fingerUnits = change.position.x / size.width * count
                                change.consume()
                            }
                        }
                        pressing = false
                        currentOnSelected(tabs[fingerUnits.toInt().coerceIn(0, count - 1)].title)
                    }
                },
        ) {
            // Misma geometría para la esfera mate (reposo) y la lupa de vidrio: nunca sale de la cápsula.
            val edge = with(density) { 2.dp.toPx() }
            // El ancho es el de una pestaña: en los extremos la esfera no puede invadir la pestaña vecina.
            val lensW = itemPx - 2 * edge
            val lensH = barHeightPx - 2 * edge
            val top = (barHeightPx - lensH) / 2
            fun leftFor(center: Float): Float =
                (center * itemPx - lensW / 2).coerceAtMost(barWidthPx - lensW - edge).coerceAtLeast(edge)
            val showLens = itemPx > 0f && lensAmount > 0.01f

            if (itemPx > 0f) {
                // Esfera mate y opaca: es la única que se mueve al cambiar de sección (sin desenfoque ni shaders).
                Box(
                    Modifier
                        .offset { IntOffset(leftFor(centerUnits).roundToInt(), top.roundToInt()) }
                        .size(with(density) { lensW.toDp() }, with(density) { lensH.toDp() })
                        .alpha((1f - lensAmount * 3f).coerceIn(0f, 1f))
                        .clip(CircleShape)
                        .background(lerp(scheme.surfaceContainerHigh, scheme.onSurface, 0.16f)),
                )
            }

            // Fila base: el icono que queda bajo la lupa desaparece; ahí solo se ve la versión distorsionada.
            GlassTabRow(
                activeIndex = activeIndex,
                interactive = true,
                onSelect = { currentOnSelected(it) },
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (showLens) Modifier.drawWithContent {
                            val holeLeft = leftFor(centerUnits)
                            val hole = Path().apply {
                                addRoundRect(RoundRect(holeLeft, top, holeLeft + lensW, top + lensH, CornerRadius(lensH / 2f)))
                            }
                            clipPath(hole, clipOp = ClipOp.Difference) { this@drawWithContent.drawContent() }
                        } else Modifier,
                    ),
            )

            // Lupa de vidrio: crece al tocar y muestra los iconos que cubre ampliados y con distorsión.
            if (showLens) {
                val left = leftFor(centerUnits)
                val leftPx = left.roundToInt()
                val topPx = top.roundToInt()
                val lensWi = lensW.roundToInt()
                val lensHi = lensH.roundToInt()
                val barWi = barWidthPx.roundToInt()
                val barHi = barHeightPx.roundToInt()
                Box(
                    Modifier
                        .offset { IntOffset(leftPx, topPx) }
                        .size(with(density) { lensW.toDp() }, with(density) { lensH.toDp() })
                        .alpha((lensAmount * 3f).coerceIn(0f, 1f))
                        .clip(CircleShape)
                        .background(scheme.surfaceContainerHighest.copy(alpha = 0.60f)),
                ) {
                    // Copia de la barra ampliada alrededor del centro de la lupa (efecto de refracción).
                    GlassTabRow(
                        activeIndex = activeIndex,
                        interactive = false,
                        onSelect = {},
                        modifier = Modifier
                            .graphicsLayer {
                                scaleX = 1.12f
                                scaleY = 1.12f
                                if (distortion != null) {
                                    renderEffect = distortion.effect(lensWi.toFloat(), lensHi.toFloat(), 0.22f * lensAmount)
                                }
                            }
                            .layout { measurable, _ ->
                                val placeable = measurable.measure(Constraints.fixed(barWi, barHi))
                                layout(lensWi, lensHi) { placeable.place(-leftPx, -topPx) }
                            },
                    )
                    // Brillo superior y borde iridiscente.
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent, Color.White.copy(alpha = 0.06f))))
                            .border(
                                1.5.dp,
                                Brush.sweepGradient(
                                    listOf(
                                        scheme.primary.copy(alpha = 0.80f), Color.White.copy(alpha = 0.40f), scheme.tertiary.copy(alpha = 0.80f),
                                        Color.White.copy(alpha = 0.40f), scheme.secondary.copy(alpha = 0.80f), Color.White.copy(alpha = 0.40f),
                                        scheme.primary.copy(alpha = 0.80f),
                                    ),
                                ),
                                CircleShape,
                            ),
                    )
                }
            }
        }
    }
}

/** Fila de iconos + etiquetas de la barra. Se dibuja dos veces: normal y ampliada dentro de la lupa. */
@Composable
private fun GlassTabRow(
    activeIndex: Int,
    interactive: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        tabs.forEachIndexed { index, item ->
            val active = index == activeIndex
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(
                        if (interactive) Modifier.semantics(mergeDescendants = true) {
                            role = Role.Tab
                            selected = active
                            onClick(label = item.title) { onSelect(item.title); true }
                        } else Modifier.clearAndSetSemantics {},
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    if (active) item.selected else item.unselected,
                    contentDescription = item.title,
                    modifier = Modifier.size(24.dp),
                    tint = if (active) scheme.onSurface else scheme.onSurfaceVariant.copy(alpha = 0.78f),
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    item.title,
                    maxLines = 1,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (active) scheme.onSurface else scheme.onSurfaceVariant.copy(alpha = 0.78f),
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun MainShell(vm: GymViewModel) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf("Inicio") }
    var showProfile by remember { mutableStateOf(false) }
    var liquidGlassEnabled by remember {
        mutableStateOf(context.getSharedPreferences("gymcoach_ui", android.content.Context.MODE_PRIVATE)
            .getBoolean("liquid_glass_navigation", false))
    }
    val imeVisible = WindowInsets.isImeVisible

    // Permiso de notificaciones (Android 13+) para que suenen las alarmas y notas.
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // El coach (o un atajo) puede pedir abrir una pestaña, por ejemplo al iniciar un entrenamiento.
    LaunchedEffect(vm.requestedTab) {
        vm.requestedTab?.let { tab = it; showProfile = false; vm.requestedTab = null }
    }

    BackHandler(enabled = showProfile) { showProfile = false }

    LaunchedEffect(vm.message) {
        vm.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            vm.message = null
        }
    }

    // Una sola vez: preguntar si tiene lesiones o condiciones médicas (si no hay ninguna anotada).
    val conditions by vm.conditions.collectAsStateWithLifecycle()
    if (!vm.healthAsked && conditions.isEmpty()) {
        HealthPromptDialog(vm) { showProfile = true; vm.openHealthDialog = true }
    }

    val workoutFullscreen = vm.workout.phase != Phase.IDLE

    // Liquid Glass: capa de fondo para el desenfoque y espacio que reserva la barra flotante.
    // La barra se oculta con animación mientras el teclado está abierto o se entrena a pantalla completa.
    val glassBackdrop = rememberGlassBackdrop()
    val glassBarVisible = liquidGlassEnabled && !imeVisible && !workoutFullscreen
    val glassInset by animateDpAsState(if (glassBarVisible) GlassBarReserve else 0.dp, label = "glassInset")
    val glassBarHide by animateFloatAsState(if (glassBarVisible) 0f else 1f, label = "glassBarHide")

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (!imeVisible && !workoutFullscreen && !liquidGlassEnabled) {
                ClassicBottomBar(
                    selectedTab = tab,
                    onTabSelected = { tab = it; showProfile = false },
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .then(if (liquidGlassEnabled) Modifier.recordBackdrop(glassBackdrop) else Modifier)
                .background(MaterialTheme.colorScheme.background),
        ) {
        CompositionLocalProvider(
            LocalGlassBackdrop provides (if (liquidGlassEnabled) glassBackdrop else null),
            LocalGlassInset provides glassInset,
        ) {
        Column(
            Modifier.fillMaxSize().then(
                if (workoutFullscreen) Modifier else Modifier.padding(padding).consumeWindowInsets(padding).padding(horizontal = 18.dp),
            ),
        ) {
            if (!workoutFullscreen) Row(
                Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (showProfile) "Tu perfil" else tab,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                IconButton(onClick = { showProfile = !showProfile }) {
                    ProfileAvatar(
                        vm.user?.imagePath ?: "", 40.dp,
                        if (liquidGlassEnabled) Modifier.border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.10f))), CircleShape) else Modifier,
                    )
                }
            }

            // Cinta del entrenamiento en curso cuando se está en otra pestaña.
            if (!workoutFullscreen && vm.workout.active && tab != "Rutinas" && !showProfile) {
                Surface(
                    onClick = { tab = "Rutinas" },
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(bottom = 10.dp)
                        .then(if (liquidGlassEnabled) Modifier.glassSheen(RoundedCornerShape(50)) else Modifier),
                ) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Timer, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Entrenando · ${vm.workout.routineName.ifBlank { vm.workout.mode }} · ${fmtClock(vm.workout.left)}")
                    }
                }
            }

            when {
                showProfile -> ProfileScreen(vm) { showProfile = false }
                tab == "Inicio" -> Dashboard(vm) { tab = it }
                tab == "Coach IA" -> ChatScreen(vm, liquidGlassEnabled = liquidGlassEnabled)
                tab == "Rutinas" -> WorkoutsScreen(vm)
                tab == "Agenda" -> AgendaScreen(vm)
                else -> SettingsScreen(
                    vm,
                    liquidGlassEnabled = liquidGlassEnabled,
                    onLiquidGlassChange = {
                        liquidGlassEnabled = it
                        context.getSharedPreferences("gymcoach_ui", android.content.Context.MODE_PRIVATE)
                            .edit().putBoolean("liquid_glass_navigation", it).apply()
                    },
                )
            }
        }
        }
        }
        if (liquidGlassEnabled && glassBarHide < 0.999f) {
            LiquidGlassHoldBar(
                selectedTab = tab,
                onTabSelected = { tab = it; showProfile = false },
                backdrop = glassBackdrop,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 10.dp)
                    .graphicsLayer {
                        translationY = glassBarHide * 140.dp.toPx()
                        alpha = 1f - glassBarHide
                    },
            )
        }
        }
    }
}
