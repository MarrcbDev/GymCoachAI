package com.marrdev.gymcoachai

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WearConnectionSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var nodes by remember { mutableStateOf<List<Node>>(emptyList()) }
    var checking by remember { mutableStateOf(false) }
    var checkedAt by remember { mutableLongStateOf(0L) }
    var error by remember { mutableStateOf<String?>(null) }

    suspend fun refresh() {
        checking = true
        error = null
        runCatching { Wearable.getNodeClient(context).connectedNodes.await() }
            .onSuccess { nodes = it; checkedAt = System.currentTimeMillis() }
            .onFailure { error = "No se pudo consultar Wear OS: ${it.message ?: "inténtalo de nuevo"}" }
        checking = false
    }

    LaunchedEffect(Unit) {
        refresh()
        while (true) {
            delay(8_000)
            refresh()
        }
    }

    SectionTitle("Conexión con Wear OS")
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Rounded.Watch, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                Column(Modifier.weight(1f)) {
                    Text("Tu reloj", fontWeight = FontWeight.SemiBold)
                    Text(
                        if (nodes.isEmpty()) "No hay relojes conectados" else "${nodes.size} dispositivo(s) detectado(s)",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            if (nodes.isNotEmpty()) {
                nodes.forEach { node ->
                    ListItem(
                        headlineContent = { Text(node.displayName.ifBlank { "Reloj Wear OS" }) },
                        supportingContent = { Text(if (node.isNearby) "Conectado cerca del teléfono" else "Conectado mediante Wear OS") },
                        leadingContent = { Icon(Icons.Rounded.Watch, null, tint = MaterialTheme.colorScheme.primary) },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    )
                }
            } else {
                Text(
                    "Abre la aplicación Wear OS en tu teléfono, vincula el reloj por Bluetooth y asegúrate de que ambos dispositivos tengan conexión. GymCoachAI detectará automáticamente el reloj cuando Wear OS Data Layer esté disponible.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { scope.launch { refresh() } }, enabled = !checking) {
                    Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (checking) "Buscando…" else "Actualizar estado")
                }
                TextButton(onClick = {
                    val companion = context.packageManager.getLaunchIntentForPackage("com.google.android.wearable.app")
                    runCatching { context.startActivity(companion ?: Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
                }) { Text("Configurar reloj") }
            }
            if (checkedAt > 0L) {
                Text("Última comprobación: ${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(checkedAt))}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            }
            Text(
                "La sincronización de entrenamientos se realiza automáticamente cuando el reloj envía una sesión. En esta versión, la pantalla permite comprobar la conexión; los controles avanzados del reloj se ampliarán en una próxima actualización.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
