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
 * Navegación Liquid Glass: la barra permanece integrada en la pantalla y la lente
 * aparece únicamente al mantener pulsado y deslizar sobre las pestañas.
 */
@Composable
private fun LiquidGlassHoldBar(
    selectedTab: String,
    onTabSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var holding by remember { mutableStateOf(false) }
    var pointerX by remember { mutableStateOf(0f) }
    var previewIndex by remember { mutableIntStateOf(tabs.indexOfFirst { it.title == selectedTab }.coerceAtLeast(0)) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val lensWidth = 94.dp
    val lensHeight = 86.dp

    BoxWithConstraints(
        modifier = modifier
            .height(76.dp)
            .pointerInput(tabs.size) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { offset ->
                        holding = true
                        pointerX = offset.x
                        previewIndex = ((offset.x / size.width) * tabs.size).toInt().coerceIn(tabs.indices)
                    },
                    onDrag = { change, _ ->
                        pointerX = change.position.x.coerceIn(0f, size.width.toFloat())
                        previewIndex = ((pointerX / size.width) * tabs.size).toInt().coerceIn(tabs.indices)
                        change.consume()
                    },
                    onDragEnd = {
                        holding = false
                        onTabSelected(tabs[previewIndex].title)
                    },
                    onDragCancel = { holding = false },
                )
            },
        contentAlignment = Alignment.TopStart,
    ) {
        // Solo esta cápsula tiene fondo: el resto del ancho es transparente.
        Surface(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(68.dp)
                .padding(horizontal = 2.dp)
                .shadow(16.dp, CircleShape),
            shape = CircleShape,
            color = androidx.compose.ui.graphics.Color(0xB91A1A20),
            contentColor = androidx.compose.ui.graphics.Color.White,
            tonalElevation = 0.dp,
        ) {
            Box(Modifier.fillMaxSize().border(0.8.dp, androidx.compose.ui.graphics.Brush.sweepGradient(
                listOf(
                    androidx.compose.ui.graphics.Color.White.copy(alpha = .42f),
                    androidx.compose.ui.graphics.Color(0x8879DFFF),
                    androidx.compose.ui.graphics.Color(0x88FF75D8),
                    androidx.compose.ui.graphics.Color(0x88FFE7A3),
                    androidx.compose.ui.graphics.Color.White.copy(alpha = .28f),
                ),
            ), CircleShape)) {
                Row(Modifier.fillMaxSize().padding(horizontal = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    tabs.forEach { item ->
                        val selected = selectedTab == item.title
                        Column(
                            Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                                .clickable { onTabSelected(item.title) }
                                .padding(vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(if (selected) item.selected else item.unselected, item.title,
                                Modifier.size(22.dp), tint = androidx.compose.ui.graphics.Color.White.copy(alpha = if (selected) 1f else .68f))
                            Spacer(Modifier.height(3.dp))
                            Text(item.title, maxLines = 1, style = MaterialTheme.typography.labelSmall,
                                color = androidx.compose.ui.graphics.Color.White.copy(alpha = if (selected) 1f else .68f),
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                        }
                    }
                }
            }
        }

        if (holding) {
            val xDp = with(density) { (pointerX - lensWidth.toPx() / 2f).toDp() }
            val clampedX = xDp.coerceIn(0.dp, maxWidth - lensWidth)
            val item = tabs[previewIndex]
            Box(
                Modifier
                    .offset { IntOffset(with(density) { clampedX.roundToPx() }, with(density) { (-40.dp).roundToPx() }) }
                    .size(width = lensWidth, height = lensHeight)
                    .shadow(20.dp, RoundedCornerShape(34.dp))
                    .clip(RoundedCornerShape(34.dp))
                    .background(
                        androidx.compose.ui.graphics.Brush.linearGradient(
                            listOf(
                                androidx.compose.ui.graphics.Color(0xE63A3A43),
                                androidx.compose.ui.graphics.Color(0xD91A1A22),
                                androidx.compose.ui.graphics.Color(0xE6333444),
                            ),
                        ),
                    )
                    .border(1.4.dp, androidx.compose.ui.graphics.Brush.sweepGradient(
                        listOf(
                            androidx.compose.ui.graphics.Color(0xFFFF83D8),
                            androidx.compose.ui.graphics.Color(0xFF75E4FF),
                            androidx.compose.ui.graphics.Color(0xFFD7A0FF),
                            androidx.compose.ui.graphics.Color(0xFFFFE5A1),
                            androidx.compose.ui.graphics.Color(0xFFFF83D8),
                        ),
                    ), RoundedCornerShape(34.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(item.selected, null, Modifier.size(34.dp), tint = androidx.compose.ui.graphics.Color.White)
                    Spacer(Modifier.height(2.dp))
                    Text(item.title, color = androidx.compose.ui.graphics.Color.White,
                        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                }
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
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (!imeVisible && !workoutFullscreen) {
                if (liquidGlassEnabled) {
                    LiquidGlassHoldBar(
                        selectedTab = tab,
                        onTabSelected = { tab = it; showProfile = false },
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 8.dp),
                    )
                } else {
                    ClassicBottomBar(
                        selectedTab = tab,
                        onTabSelected = { tab = it; showProfile = false },
                    )
                }
            }
        },
    ) { padding ->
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
    }
}
