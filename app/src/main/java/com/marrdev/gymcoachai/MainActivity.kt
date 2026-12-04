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
 * Barra flotante inspirada en BitChord: cápsula translúcida, selección móvil
 * con rebote y una lente elevada mientras se mantiene pulsada una pestaña.
 */
@Composable
private fun LiquidGlassHoldBar(
    selectedTab: String,
    onTabSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var holding by remember { mutableStateOf(false) }
    var previewIndex by remember { mutableIntStateOf(tabs.indexOfFirst { it.title == selectedTab }.coerceAtLeast(0)) }
    val selectedIndex = tabs.indexOfFirst { it.title == selectedTab }.coerceAtLeast(0)
    val activeIndex = if (holding) previewIndex else selectedIndex
    val animatedIndex by animateFloatAsState(
        targetValue = activeIndex.toFloat(),
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "glassTabOffset",
    )
    val scheme = MaterialTheme.colorScheme

    BoxWithConstraints(modifier = modifier.height(76.dp), contentAlignment = Alignment.Center) {
        val itemWidth = maxWidth / tabs.size
        val capsuleShape = CircleShape
        Box(
            Modifier
                .fillMaxWidth()
                .height(62.dp)
                .shadow(16.dp, capsuleShape)
                .clip(capsuleShape)
                // Transparencia azul: deja ver el contenido que continúa por debajo.
                .background(scheme.surfaceContainerHigh.copy(alpha = 0.70f))
                .border(1.dp, scheme.primary.copy(alpha = 0.42f), capsuleShape)
                .pointerInput(maxWidth, tabs.size) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { offset ->
                            holding = true
                            previewIndex = (offset.x / size.width * tabs.size).toInt().coerceIn(tabs.indices)
                        },
                        onDrag = { change, _ ->
                            val x = change.position.x.coerceIn(0f, size.width.toFloat())
                            previewIndex = (x / size.width * tabs.size).toInt().coerceIn(tabs.indices)
                            change.consume()
                        },
                        onDragEnd = { holding = false; onTabSelected(tabs[previewIndex].title) },
                        onDragCancel = { holding = false },
                    )
                },
        ) {
            // Mini píldora azul que se desliza bajo el elemento activo.
            Box(
                Modifier
                    .offset(x = itemWidth * animatedIndex)
                    .width(itemWidth)
                    .fillMaxHeight()
                    .padding(horizontal = 4.dp, vertical = 5.dp)
                    .shadow(if (holding) 12.dp else 5.dp, CircleShape)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(scheme.primary.copy(alpha = 0.52f), scheme.secondary.copy(alpha = 0.30f), scheme.primaryContainer.copy(alpha = 0.56f)),
                        ),
                    )
                    .border(1.dp, scheme.primary.copy(alpha = if (holding) 0.78f else 0.48f), CircleShape),
            )
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                tabs.forEachIndexed { index, item ->
                    val active = index == activeIndex
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clickable { onTabSelected(item.title) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            if (active) item.selected else item.unselected,
                            contentDescription = item.title,
                            modifier = Modifier.size(22.dp),
                            tint = if (active) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.88f),
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            item.title,
                            maxLines = 1,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) scheme.onSurface else scheme.onSurfaceVariant,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
            }
        }

        // La lente de hold es solo una cápsula elevada: no repite el icono del menú.
        if (holding) {
            val lensWidth = 76.dp
            val lensX = (itemWidth * previewIndex + itemWidth / 2 - lensWidth / 2).coerceIn(0.dp, maxWidth - lensWidth)
            Box(
                Modifier
                    .offset(x = lensX, y = (-48).dp)
                    .size(lensWidth, 12.dp)
                    .shadow(12.dp, CircleShape)
                    .clip(CircleShape)
                    .background(scheme.primary.copy(alpha = 0.82f))
                    .border(1.dp, scheme.secondary.copy(alpha = 0.78f), CircleShape),
            )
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
                    ProfileAvatar(vm.user?.imagePath ?: "", 40.dp)
                }
            }

            // Cinta del entrenamiento en curso cuando se está en otra pestaña.
            if (!workoutFullscreen && vm.workout.active && tab != "Rutinas" && !showProfile) {
                Surface(
                    onClick = { tab = "Rutinas" },
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(bottom = 10.dp),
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
        if (liquidGlassEnabled && !imeVisible && !workoutFullscreen) {
            LiquidGlassHoldBar(
                selectedTab = tab,
                onTabSelected = { tab = it; showProfile = false },
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .navigationBarsPadding().padding(horizontal = 18.dp, vertical = 4.dp),
            )
        }
        }
    }
}
