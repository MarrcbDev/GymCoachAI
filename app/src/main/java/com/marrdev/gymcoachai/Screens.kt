package com.marrdev.gymcoachai

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.marrdev.gymcoachai.alarms.ReminderScheduler
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// ───────────────────────────── Piezas comunes ─────────────────────────────

/** Columna con scroll vertical para pantallas largas; sube con el teclado. */
@Composable
internal fun ScrollColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(bottom = 24.dp + LocalGlassInset.current),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

@Composable
internal fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun IconBadge(icon: ImageVector, modifier: Modifier = Modifier) {
    Surface(modifier.size(44.dp), shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

internal fun fmtClock(sec: Int): String = "%02d:%02d".format(sec / 60, sec % 60)

private val spanish = Locale("es")
internal fun fmtWhen(ms: Long): String =
    DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", spanish).format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

/** Foto de perfil redonda; si no hay foto muestra un icono. */
@Composable
internal fun ProfileAvatar(path: String, size: Dp, modifier: Modifier = Modifier) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, path) {
        value = PhotoUtils.load(path)?.asImageBitmap()
    }
    Box(
        modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        val b = bitmap
        if (b != null) {
            Image(b, contentDescription = "Foto de perfil", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(Icons.Rounded.Person, null, Modifier.size(size / 2), tint = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

// ───────────────────────────── Inicio ─────────────────────────────

@Composable
fun Dashboard(vm: GymViewModel, navigate: (String) -> Unit) {
    val u = vm.user
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    val alarms by vm.alarms.collectAsStateWithLifecycle()
    val bmi = if (u != null && u.height > 0) u.weight / (u.height * u.height) else null
    val watch = vm.lastWatchSummary()

    val weekStart = java.time.LocalDate.now().with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
        .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val week = sessions.filter { it.startMs >= weekStart }
    val minutes = week.sumOf { (it.endMs - it.startMs) / 60000 }.toInt()
    val next = alarms.filter { it.enabled }
        .mapNotNull { r -> ReminderScheduler.nextTrigger(r)?.let { r to it } }
        .minByOrNull { it.second }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(bottom = 24.dp + LocalGlassInset.current)) {
        item {
            Card(
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            ) {
                Column(Modifier.fillMaxWidth().padding(22.dp)) {
                    Text("Hola${u?.name?.let { ", $it" } ?: ""}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Hoy es un buen día para avanzar.",
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { navigate("Rutinas") }) {
                        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Iniciar entrenamiento")
                    }
                }
            }
        }
        item { SectionTitle("Esta semana") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricCard("Sesiones", "${week.size}", Icons.Rounded.FitnessCenter, Modifier.weight(1f))
                MetricCard("Minutos", "$minutes", Icons.Rounded.Timer, Modifier.weight(1f))
            }
        }
        item { SectionTitle("Tu resumen") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricCard("Peso", u?.let { "${it.weight} kg" } ?: "—", Icons.Rounded.MonitorWeight, Modifier.weight(1f))
                MetricCard("IMC", bmi?.let { "%.1f".format(it) } ?: "—", Icons.Rounded.Speed, Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricCard("Estatura", u?.let { "${it.height} m" } ?: "—", Icons.Rounded.Straighten, Modifier.weight(1f))
                MetricCard("Objetivo", u?.goals?.take(16)?.ifBlank { null } ?: "Configurar", Icons.Rounded.TrackChanges, Modifier.weight(1f))
            }
        }
        item { SectionTitle("Atajos") }
        item {
            FeatureCard(
                "Próxima alarma",
                next?.let { "${it.first.title} · ${fmtWhen(it.second)}" } ?: "Sin alarmas activas. Crea una en Agenda.",
                Icons.Rounded.Alarm,
            ) { navigate("Agenda") }
        }
        item { FeatureCard("Coach inteligente", "Pide rutinas, planes y notas a tu coach.", Icons.Rounded.AutoAwesome) { navigate("Coach IA") } }
        item {
            FeatureCard("Tu reloj", watch ?: "Sincroniza tus entrenamientos desde Wear OS.", Icons.Rounded.Watch) { navigate("Rutinas") }
        }
    }
}

@Composable
private fun MetricCard(title: String, value: String, icon: ImageVector, modifier: Modifier = Modifier) {
    Card(
        modifier,
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(10.dp))
            Text(title, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
            Text(value, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
    }
}

@Composable
private fun FeatureCard(title: String, subtitle: String, icon: ImageVector, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ───────────────────────────── Coach IA ─────────────────────────────

private val quickPrompts = listOf(
    "Crea una rutina de pierna para hoy",
    "Planifica mi semana de entrenamiento",
    "¿Cómo mejoro mi técnica de sentadilla?",
)

/** Botón / aviso para ganar mensajes viendo un anuncio recompensado. */
@Composable
private fun RewardAdBar(vm: GymViewModel) {
    val activity = LocalContext.current.findActivity()
    val noAdsLeft = vm.adsLeftToday == 0
    val label = when {
        vm.adBusy -> "Confirmando recompensa…"
        noAdsLeft -> "Ya viste el máximo de anuncios de hoy"
        !vm.adReady -> "Cargando anuncio…"
        else -> "Ver anuncio · +${vm.rewardChats} mensajes"
    }
    val enabled = activity != null && vm.adReady && !vm.adBusy && !noAdsLeft
    if (vm.quotaExhausted) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        ) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Se acabaron tus mensajes gratis de hoy", fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer)
                Text("Mira un anuncio corto y gana ${vm.rewardChats} mensajes más. También puedes volver mañana o usar tu propia API Key en Ajustes.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Button(onClick = { activity?.let { vm.watchAdForMessages(it) } }, enabled = enabled) {
                    Icon(Icons.Rounded.PlayCircle, null)
                    Spacer(Modifier.width(8.dp))
                    Text(label)
                }
            }
        }
    } else {
        TextButton(onClick = { activity?.let { vm.watchAdForMessages(it) } }, enabled = enabled) {
            Icon(Icons.Rounded.PlayCircle, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun ChatScreen(vm: GymViewModel, liquidGlassEnabled: Boolean = false) {
    var input by remember { mutableStateOf("") }
    val context = LocalContext.current
    LaunchedEffect(vm.useBackend) { vm.onChatOpened() }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runCatching {
            context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(vm.exportChatJson()) }
                ?: error("No se pudo abrir el archivo de destino.")
        }.onFailure { vm.reportChatError("No se pudo exportar el chat: ${it.message}") }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("No se pudo leer el archivo.")
            vm.importChatJson(content)
        }.onFailure { vm.reportChatError("No se pudo leer el chat: ${it.message}") }
    }
    val listState = rememberLazyListState()
    val count = vm.messages.size + if (vm.busy) 1 else 0
    LaunchedEffect(count) { if (count > 0) listState.animateScrollToItem(count - 1) }

    // Al abrir el teclado para escribir, el chat baja hasta el último mensaje y sigue la animación del teclado.
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(imeBottom) {
        if (imeBottom > 0) {
            val total = listState.layoutInfo.totalItemsCount
            if (total > 0) {
                listState.scrollToItem(total - 1)
                listState.scrollBy(100_000f)
            }
        }
    }

    val glass = liquidGlassEnabled
    // Capa propia del chat: la lista se graba aquí y el input de vidrio la desenfoca desde abajo.
    val chatBackdrop = rememberGlassBackdrop()
    val barInset = LocalGlassInset.current
    var inputHeightPx by remember { mutableIntStateOf(0) }
    val inputHeight = with(LocalDensity.current) { inputHeightPx.toDp() }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${vm.aiModel}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                if (vm.useBackend && vm.quotaText != null) {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(50)) {
                        Text(vm.quotaText ?: "", modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
            IconButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/json", "*/*")) }) {
                Icon(Icons.Rounded.FileOpen, "Importar chat")
            }
            IconButton(onClick = { exportLauncher.launch("GymCoachAI-chat.json") }, enabled = vm.messages.isNotEmpty()) {
                Icon(Icons.Rounded.FileDownload, "Exportar chat")
            }
            IconButton(onClick = { vm.clearChat() }, enabled = vm.messages.isNotEmpty()) {
                Icon(Icons.Rounded.DeleteSweep, "Borrar conversación")
            }
        }
        if (vm.useBackend) RewardAdBar(vm)
        if (!vm.canChat) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                shape = RoundedCornerShape(20.dp),
            ) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.VpnKey, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        if (vm.authAvailable && vm.account == null) "Inicia sesión para usar el servicio gratuito o configura una API Key propia en Ajustes."
                        else "Configura una API Key de ${vm.localProvider.label} en Ajustes o inicia sesión para usar el servicio gratuito.",
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        // Con Liquid Glass la lista ocupa todo el alto y el input flota encima (los mensajes pasan por debajo
        // del vidrio); sin él, el input va debajo de la lista como siempre.
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().then(if (glass) Modifier.recordBackdrop(chatBackdrop) else Modifier),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(
                    top = 8.dp,
                    bottom = if (glass) 8.dp + inputHeight + barInset else 8.dp,
                ),
            ) {
                if (vm.messages.isEmpty()) {
                    item {
                        Text(
                            "Tu coach responde sobre entrenamiento, técnica, recuperación y hábitos. También puede crear rutinas, iniciar entrenamientos y planificar notas o alarmas.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(quickPrompts) { prompt ->
                        if (glass) {
                            Box(
                                Modifier
                                    .liquidGlass(RoundedCornerShape(50), tint = Color.White.copy(alpha = 0.06f))
                                    .clickable(enabled = !vm.busy) { vm.send(prompt) }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                            ) { Text(prompt, style = MaterialTheme.typography.labelLarge) }
                        } else {
                            SuggestionChip(onClick = { vm.send(prompt) }, label = { Text(prompt) }, enabled = !vm.busy)
                        }
                    }
                }
                items(vm.messages, key = { it.id }) { msg ->
                    val mine = msg.role == "user"
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                        val bubbleShape = RoundedCornerShape(
                            topStart = 20.dp, topEnd = 20.dp,
                            bottomStart = if (mine) 20.dp else 6.dp, bottomEnd = if (mine) 6.dp else 20.dp,
                        )
                        if (glass) {
                            Box(
                                Modifier.liquidGlass(
                                    bubbleShape,
                                    tint = if (mine) MaterialTheme.colorScheme.primary.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.07f),
                                ),
                            ) {
                                Text(
                                    msg.content,
                                    Modifier.widthIn(max = 300.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        } else {
                            Surface(
                                color = if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = if (mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                shape = bubbleShape,
                            ) { Text(msg.content, Modifier.widthIn(max = 300.dp).padding(horizontal = 14.dp, vertical = 10.dp)) }
                        }
                        Text(
                            chatTime(context, msg.createdAt),
                            modifier = Modifier.padding(top = 3.dp, start = 6.dp, end = 6.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                        )
                        msg.suggestions.forEachIndexed { index, s ->
                            FilledTonalButton(
                                onClick = { vm.applySuggestion(msg.id, index) },
                                modifier = Modifier.padding(top = 6.dp),
                            ) { Text(AiAssistant.label(s), maxLines = 1) }
                        }
                    }
                }
                if (vm.busy) item { Text("El coach está pensando…", color = MaterialTheme.colorScheme.primary) }
            }

            if (glass) {
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(bottom = barInset)
                        .onSizeChanged { inputHeightPx = it.height },
                ) {
                    vm.chatError?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 4.dp)) }
                    ChatInputRow(vm, input, { input = it }, glass = true, backdrop = chatBackdrop)
                }
            }
        }

        if (!glass) {
            vm.chatError?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 4.dp)) }
            ChatInputRow(vm, input, { input = it }, glass = false, backdrop = null)
        }
    }
}

/** Hora de envío en el formato del sistema (12/24 h); si no es de hoy, antepone la fecha corta. */
private fun chatTime(context: android.content.Context, millis: Long): String {
    val time = android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(millis))
    if (android.text.format.DateUtils.isToday(millis)) return time
    val day = android.text.format.DateUtils.formatDateTime(
        context, millis,
        android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_ABBREV_ALL,
    )
    return "$day · $time"
}

/** Campo de texto + botón de enviar. En modo Liquid Glass va dentro de una cápsula de vidrio que desenfoca los mensajes. */
@Composable
private fun ChatInputRow(
    vm: GymViewModel,
    input: String,
    onInputChange: (String) -> Unit,
    glass: Boolean,
    backdrop: GlassBackdrop?,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 7.dp, bottom = 8.dp)
            .then(
                if (glass) Modifier
                    .liquidGlass(RoundedCornerShape(32.dp), backdrop, elevation = 10.dp)
                    .padding(horizontal = 8.dp, vertical = 5.dp)
                else Modifier,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = input,
            onValueChange = { value -> onInputChange(if (vm.useBackend) value.take(150) else value) },
            modifier = Modifier.weight(1f),
            placeholder = { Text("Escribe tu consulta…") },
            shape = RoundedCornerShape(26.dp), maxLines = 4,
            supportingText = if (vm.useBackend) ({ Text("${input.length}/150 · versión gratuita") }) else null,
            colors = if (glass) OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                focusedBorderColor = Color.White.copy(alpha = 0.30f),
                unfocusedBorderColor = Color.Transparent,
            ) else OutlinedTextFieldDefaults.colors(),
        )
        Spacer(Modifier.width(8.dp))
        FilledIconButton(
            onClick = { vm.send(input); onInputChange("") },
            enabled = input.isNotBlank() && !vm.busy,
            modifier = Modifier.size(52.dp),
        ) { Icon(Icons.AutoMirrored.Rounded.Send, "Enviar") }
    }
}

// ───────────────────────────── Ajustes ─────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    vm: GymViewModel,
    liquidGlassEnabled: Boolean = false,
    onLiquidGlassChange: (Boolean) -> Unit = {},
) {
    var keyInput by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    val dynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    ScrollColumn {
        AccountSection(vm)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        WearConnectionSection()

        if (vm.account != null) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SectionTitle("Sincronización en la nube")
            Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Perfil, foto, rutinas, recordatorios y entrenamientos se sincronizan solos con tu cuenta en cuanto cambian. Los chats y las API Keys permanecen en este dispositivo.", style = MaterialTheme.typography.bodyMedium)
                    val failed = vm.syncMessage != null
                    val status = when {
                        vm.syncBusy -> "Sincronizando…"
                        failed -> vm.syncMessage!!
                        vm.lastSyncAt > 0 -> "Sincronizado · ${fmtWhen(vm.lastSyncAt)}"
                        else -> "Preparando la sincronización…"
                    }
                    Text(status, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        SectionTitle("Apariencia")
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.Layers)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Navegación Liquid Glass", fontWeight = FontWeight.SemiBold)
                        Text(
                            if (liquidGlassEnabled) "Barra y chat de vidrio líquido; lupa al tocar o arrastrar una pestaña."
                            else "Diseño clásico de navegación.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = liquidGlassEnabled, onCheckedChange = onLiquidGlassChange)
                }
                Text(
                    "Puedes cambiar entre el diseño original y Liquid Glass cuando quieras.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Rounded.Palette)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Colores dinámicos", fontWeight = FontWeight.SemiBold)
                    Text(
                        if (dynamicAvailable) "Usa los colores de tu fondo de pantalla (Material You). Apagado: azul y negro."
                        else "Disponible desde Android 12. Ahora usa azul y negro.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = vm.dynamicColor && dynamicAvailable, onCheckedChange = { vm.updateDynamicColor(it) }, enabled = dynamicAvailable)
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        SectionTitle("Modelo de IA")
        ModelPicker(vm)

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        SectionTitle("API Key propia (solo en este dispositivo)")
        Text("El servicio gratuito de GymCoachAI no cambia. Si configuras una clave propia, las solicitudes se envían directamente al proveedor elegido y no consumen el límite gratuito.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        var providerExpanded by remember { mutableStateOf(false) }
        ExposedDropdownMenuBox(expanded = providerExpanded, onExpandedChange = { providerExpanded = it }) {
            OutlinedTextField(
                value = vm.localProvider.label, onValueChange = {}, readOnly = true,
                label = { Text("Proveedor de IA") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(providerExpanded) },
                modifier = Modifier.menuAnchor().fillMaxWidth(), shape = RoundedCornerShape(16.dp),
            )
            ExposedDropdownMenu(expanded = providerExpanded, onDismissRequest = { providerExpanded = false }) {
                LocalAiProvider.entries.forEach { provider ->
                    DropdownMenuItem(text = { Text(provider.label) }, onClick = {
                        vm.updateLocalProvider(provider.id); keyInput = ""; providerExpanded = false
                    })
                }
            }
        }
        OutlinedTextField(
            keyInput, { keyInput = it }, Modifier.fillMaxWidth(),
            label = { Text("API Key (${vm.localProvider.keyHint})") }, singleLine = true, shape = RoundedCornerShape(16.dp),
            leadingIcon = { Icon(Icons.Rounded.VpnKey, null) },
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showKey = !showKey }) {
                    Icon(if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, "Mostrar u ocultar clave")
                }
            },
        )
        Button(onClick = { if (vm.saveApiKey(keyInput)) keyInput = "" }, enabled = keyInput.isNotBlank()) {
            Text("Guardar clave de forma cifrada")
        }
        vm.keyMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Text(
            if (vm.hasApiKey) "API Key de ${vm.localProvider.label} guardada en este dispositivo." else "No hay una API Key de ${vm.localProvider.label} configurada.",
            color = if (vm.hasApiKey) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "Compatible con OpenAI, Claude, Gemini, DeepSeek, OpenRouter y Groq. Cada clave se cifra con Android Keystore y permanece local: no se sube a Firebase ni a Cloudflare.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelPicker(vm: GymViewModel) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = vm.aiModel,
            onValueChange = { vm.updateModel(it) },
            readOnly = vm.useBackend,
            label = { Text("Modelo que usa el coach") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor().fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            vm.models.forEach { model ->
                DropdownMenuItem(
                    text = { Text(model) },
                    onClick = { vm.updateModel(model); expanded = false },
                    leadingIcon = { if (model == vm.aiModel) Icon(Icons.Rounded.CheckCircle, null) },
                )
            }
        }
    }
    FilledTonalButton(onClick = { vm.refreshModels() }, enabled = vm.canChat && !vm.modelsLoading) {
        Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (vm.modelsLoading) "Consultando…" else "Cargar modelos disponibles")
    }
    Text(
        vm.modelsMessage ?: if (vm.useBackend) "Con el servicio incluido solo puedes elegir entre los modelos permitidos."
        else "Elige de la lista o escribe el nombre exacto de un modelo. Los modelos más grandes responden mejor pero cuestan más.",
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
    )
}

// ───────────────────────────── Perfil y registro ─────────────────────────────

@Composable
fun ProfileScreen(vm: GymViewModel, close: () -> Unit) {
    ScrollColumn {
        ProfileFormFields(
            initial = vm.user, initialName = "", submitLabel = "Guardar perfil", showBack = true, onBack = close,
            extra = {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                HealthSection(vm)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            },
        ) { name, sex, age, h, w, goals, photo ->
            vm.saveProfile(name, sex, age, h, w, goals, photo)
            close()
        }
    }
}

/** Primer perfil local. Si hay sesión iniciada, el nombre llega precargado desde la cuenta. */
@Composable
fun RegistrationScreen(vm: GymViewModel, onBack: (() -> Unit)?) {
    Column(
        Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.ime))
            .padding(horizontal = 22.dp),
    ) {
        Spacer(Modifier.height(20.dp))
        IconBadge(Icons.Rounded.FitnessCenter, Modifier.size(56.dp))
        Spacer(Modifier.height(14.dp))
        Text("Te damos la bienvenida", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "Cuéntanos sobre ti para personalizar tu coach.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(12.dp))
        ScrollColumn {
            ProfileFormFields(
                initial = null, initialName = vm.account?.name.orEmpty(), submitLabel = "Empezar", showBack = false, onBack = {},
            ) { name, sex, age, h, w, goals, photo ->
                vm.saveProfile(name, sex, age, h, w, goals, photo)
            }
            val acc = vm.account
            if (acc != null) {
                TextButton(onClick = { vm.signOut() }, modifier = Modifier.fillMaxWidth()) { Text("Usar otra cuenta (cerrar sesión)") }
            } else if (onBack != null) {
                TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Volver") }
            }
        }
    }
}

private fun parseNumber(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColumnScope.ProfileFormFields(
    initial: UserEntity?,
    initialName: String,
    submitLabel: String,
    showBack: Boolean,
    onBack: () -> Unit,
    extra: @Composable ColumnScope.() -> Unit = {},
    onSubmit: (name: String, sex: String, age: Int, height: Double, weight: Double, goals: String, photo: String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(initial?.name ?: initialName) }
    var sex by remember { mutableStateOf(initial?.sex ?: "") }
    var age by remember { mutableStateOf(initial?.age?.toString() ?: "") }
    var height by remember { mutableStateOf(initial?.height?.toString() ?: "") }
    var weight by remember { mutableStateOf(initial?.weight?.toString() ?: "") }
    var goals by remember { mutableStateOf(initial?.goals ?: "") }
    var photo by remember { mutableStateOf(initial?.imagePath ?: "") }
    var photoError by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val saved = PhotoUtils.saveProfilePhoto(context, uri)
            if (saved != null) {
                // Si la foto actual era una elegida en esta misma pantalla, no se deja huérfana.
                if (photo != (initial?.imagePath ?: "")) PhotoUtils.deleteOld(context, photo)
                photo = saved
                photoError = null
            } else {
                photoError = "No se pudo leer esa imagen."
            }
        }
    }
    val pickPhoto = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    val ageV = age.toIntOrNull()
    val heightV = parseNumber(height)
    val weightV = parseNumber(weight)
    val ageOk = ageV != null && ageV in 10..100
    val heightOk = heightV != null && heightV in 0.8..2.5
    val weightOk = weightV != null && weightV in 25.0..350.0
    val valid = name.isNotBlank() && sex.isNotBlank() && ageOk && heightOk && weightOk

    val sexOptions = listOf("Hombre", "Mujer", "Otro")

    run {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box {
                if (LocalGlassBackdrop.current != null) {
                    GlassSphereAvatar(photo, 128.dp)
                    GlassOrb(Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-4).dp).size(26.dp))
                    GlassOrb(Modifier.align(Alignment.TopStart).offset(x = (-6).dp, y = 10.dp).size(14.dp))
                } else {
                    ProfileAvatar(photo, 112.dp)
                }
                FilledIconButton(
                    onClick = { pickPhoto() },
                    modifier = Modifier.align(Alignment.BottomEnd).size(36.dp),
                ) { Icon(Icons.Rounded.PhotoCamera, "Cambiar foto", Modifier.size(18.dp)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { pickPhoto() }) { Text(if (photo.isBlank()) "Elegir foto" else "Cambiar foto") }
                if (photo.isNotBlank()) {
                    TextButton(onClick = {
                        if (photo != (initial?.imagePath ?: "")) PhotoUtils.deleteOld(context, photo)
                        photo = ""
                    }) { Text("Quitar") }
                }
            }
            photoError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
        OutlinedTextField(
            name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Nombre") }, singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        )
        Text("Sexo", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            sexOptions.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = sex == option,
                    onClick = { sex = option },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = sexOptions.size),
                ) { Text(option) }
            }
        }
        NumberField("Edad", age, { age = it }, KeyboardType.Number, error = "Entre 10 y 100", invalid = age.isNotEmpty() && !ageOk)
        NumberField("Estatura (m)", height, { height = it }, KeyboardType.Decimal, error = "Usa metros, por ejemplo 1.75", invalid = height.isNotEmpty() && !heightOk)
        NumberField("Peso (kg)", weight, { weight = it }, KeyboardType.Decimal, error = "Entre 25 y 350 kg", invalid = weight.isNotEmpty() && !weightOk)
        OutlinedTextField(
            goals, { goals = it }, Modifier.fillMaxWidth(), label = { Text("Objetivos") },
            shape = RoundedCornerShape(16.dp), minLines = 2,
        )
        extra()
        Button(
            onClick = { onSubmit(name, sex, ageV!!, heightV!!, weightV!!, goals, photo) },
            enabled = valid,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(submitLabel) }
        if (showBack) TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Volver") }
    }
}

@Composable
private fun NumberField(
    label: String, value: String, onChange: (String) -> Unit, type: KeyboardType, error: String, invalid: Boolean,
) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(),
        label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(16.dp),
        isError = invalid,
        supportingText = { if (invalid) Text(error) },
        keyboardOptions = KeyboardOptions(keyboardType = type, imeAction = ImeAction.Next),
    )
}
