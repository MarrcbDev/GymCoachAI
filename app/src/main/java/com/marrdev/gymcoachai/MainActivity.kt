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

/**
 * Barra inferior Liquid Glass inspirada en el efecto de lente iridiscente:
 * cristal oscuro translúcido, contorno nacarado y reflejo de arcoíris sutil.
 */
@Composable
private fun GlassBottomBar(
    selectedTab: String,
    onTabSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val rainbow = listOf(
        androidx.compose.ui.graphics.Color(0x00FFFFFF),
        androidx.compose.ui.graphics.Color(0x55FF6AD5),
        androidx.compose.ui.graphics.Color(0x6677DFFF),
        androidx.compose.ui.graphics.Color(0x55B58CFF),
        androidx.compose.ui.graphics.Color(0x55FFE7A3),
        androidx.compose.ui.graphics.Color(0x00FFFFFF),
    )

    Surface(
        modifier = modifier
            .height(76.dp)
            // El borde nacarado queda muy fino para que predomine el cristal oscuro.
            .border(
                width = 1.dp,
                brush = Brush.sweepGradient(rainbow),
                shape = CircleShape,
            )
            .border(
                width = 0.5.dp,
                color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.20f),
                shape = CircleShape,
            ),
        shape = CircleShape,
        color = androidx.compose.ui.graphics.Color(0xD9101013),
        contentColor = androidx.compose.ui.graphics.Color.White,
        shadowElevation = 22.dp,
        tonalElevation = 0.dp,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        0f to androidx.compose.ui.graphics.Color.White.copy(alpha = 0.105f),
                        0.22f to androidx.compose.ui.graphics.Color.White.copy(alpha = 0.025f),
                        0.72f to androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.02f),
                        1f to androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.22f),
                    ),
                ),
        ) {
            // Reflejo superior, como una superficie de vidrio curvada.
            Box(
                Modifier
                    .fillMaxWidth(0.72f)
                    .height(1.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                androidx.compose.ui.graphics.Color.Transparent,
                                androidx.compose.ui.graphics.Color.White.copy(alpha = 0.42f),
                                androidx.compose.ui.graphics.Color.Transparent,
                            ),
                        ),
                    ),
            )
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 7.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                tabs.forEach { item ->
                    val selected = selectedTab == item.title
                    val icon = if (selected) item.selected else item.unselected
                    val selectedScale by androidx.compose.animation.core.animateFloatAsState(
                        targetValue = if (selected) 1f else 0.94f,
                        animationSpec = androidx.compose.animation.core.spring(
                            dampingRatio = 0.72f,
                            stiffness = 420f,
                        ),
                        label = "liquidGlassTabScale",
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .graphicsLayer {
                                scaleX = selectedScale
                                scaleY = selectedScale
                            }
                            .clip(CircleShape)
                            .background(
                                if (selected) Brush.verticalGradient(
                                    listOf(
                                        androidx.compose.ui.graphics.Color.White.copy(alpha = 0.16f),
                                        androidx.compose.ui.graphics.Color.White.copy(alpha = 0.035f),
                                    ),
                                ) else Brush.verticalGradient(
                                    listOf(
                                        androidx.compose.ui.graphics.Color.Transparent,
                                        androidx.compose.ui.graphics.Color.Transparent,
                                    ),
                                ),
                                CircleShape,
                            )
                            .clickable { onTabSelected(item.title) }
                            .padding(horizontal = 2.dp, vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = item.title,
                            modifier = Modifier.size(22.dp),
                            tint = if (selected) androidx.compose.ui.graphics.Color.White
                            else androidx.compose.ui.graphics.Color.White.copy(alpha = 0.62f),
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = item.title,
                            maxLines = 1,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) androidx.compose.ui.graphics.Color.White
                            else androidx.compose.ui.graphics.Color.White.copy(alpha = 0.66f),
                        )
                    }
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
                GlassBottomBar(
                    selectedTab = tab,
                    onTabSelected = { tab = it; showProfile = false },
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                )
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
                tab == "Coach IA" -> ChatScreen(vm)
                tab == "Rutinas" -> WorkoutsScreen(vm)
                tab == "Agenda" -> AgendaScreen(vm)
                else -> SettingsScreen(vm)
            }
        }
    }
}
