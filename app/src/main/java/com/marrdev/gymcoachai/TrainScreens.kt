package com.marrdev.gymcoachai

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.lerp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalView
import android.app.Activity
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun WorkoutsScreen(vm: GymViewModel) {
    val w = vm.workout
    if (w.phase == Phase.IDLE) WorkoutHome(vm, w) else RunningWorkout(vm, w)
}

@Composable
private fun WorkoutHome(vm: GymViewModel, w: WorkoutState) {
    val routines by vm.routines.collectAsStateWithLifecycle()
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    var showDialog by remember { mutableStateOf(false) }

    ScrollColumn {
        SectionTitle("Modos de entrenamiento")
        MODE_SPECS.forEach { spec ->
            val on = spec.name == w.mode
            Card(
                onClick = { vm.selectMode(spec.name) },
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(spec.icon)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(spec.name, fontWeight = FontWeight.SemiBold)
                            Text(spec.description, style = MaterialTheme.typography.bodyMedium, color = LocalContentColor.current.copy(alpha = 0.75f))
                        }
                        if (on) Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                    }
                    if (on) {
                        Spacer(Modifier.height(12.dp))
                        if (spec.name != "Cardio") Stepper("Rondas", "${w.rounds}", { vm.adjustRounds(-1) }, { vm.adjustRounds(1) })
                        Stepper(
                            if (spec.name == "Cardio") "Duración" else "Trabajo",
                            if (spec.name == "Cardio") "${w.work / 60} min" else "${w.work} s",
                            { vm.adjustWork(-1) }, { vm.adjustWork(1) },
                        )
                        if (spec.name != "Cardio") Stepper("Descanso", "${w.rest} s", { vm.adjustRest(-1) }, { vm.adjustRest(1) })
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { vm.startWorkout() }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Empezar")
                        }
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SectionTitle("Mis rutinas") }
            FilledTonalButton(onClick = { showDialog = true }) {
                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Nueva")
            }
        }
        if (routines.isEmpty()) {
            Text(
                "Aún no tienes rutinas. Crea una aquí o pídesela al coach en la pestaña Coach IA.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        routines.forEach { r ->
            val exercises = r.exercises.lines().filter { it.isNotBlank() }
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            ) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.name, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${r.mode} · ${exercises.size} ejercicios · ${r.rounds} rondas",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (exercises.isNotEmpty()) {
                            Text(
                                exercises.joinToString(" · "), maxLines = 2,
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    IconButton(onClick = { vm.startRoutine(r) }) { Icon(Icons.Rounded.PlayArrow, "Iniciar rutina", tint = MaterialTheme.colorScheme.primary) }
                    IconButton(onClick = { vm.deleteRoutine(r) }) { Icon(Icons.Rounded.Delete, "Eliminar rutina") }
                }
            }
        }

        if (sessions.isNotEmpty()) {
            SectionTitle("Historial")
            sessions.take(8).forEach { s ->
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                ) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.routineName.ifBlank { s.mode }, fontWeight = FontWeight.SemiBold)
                            Text(
                                fmtWhen(s.startMs) + if (s.source == "watch") " · reloj" else "",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(fmtClock(((s.endMs - s.startMs) / 1000).toInt()), color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }

    if (showDialog) {
        RoutineDialog(onDismiss = { showDialog = false }) { vm.saveRoutine(it); showDialog = false }
    }
}

@Composable
private fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = LocalContentColor.current.copy(alpha = 0.75f))
        IconButton(onClick = onMinus) { Icon(Icons.Rounded.Remove, "Menos") }
        Text(value, Modifier.widthIn(min = 64.dp), textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
        IconButton(onClick = onPlus) { Icon(Icons.Rounded.Add, "Más") }
    }
}

@Composable
private fun RoutineDialog(onDismiss: () -> Unit, onSave: (RoutineEntity) -> Unit) {
    var name by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(MODE_SPECS.first().name) }
    var exercises by remember { mutableStateOf("") }
    var rounds by remember { mutableIntStateOf(MODE_SPECS.first().rounds) }
    var work by remember { mutableIntStateOf(MODE_SPECS.first().work) }
    var rest by remember { mutableIntStateOf(MODE_SPECS.first().rest) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nueva rutina") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Nombre (ej. Pierna)") },
                    singleLine = true, shape = RoundedCornerShape(16.dp),
                )
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MODE_SPECS.forEach { spec ->
                        FilterChip(
                            selected = mode == spec.name,
                            onClick = { mode = spec.name; rounds = spec.rounds; work = spec.work; rest = spec.rest },
                            label = { Text(spec.name) },
                        )
                    }
                }
                OutlinedTextField(
                    exercises, { exercises = it }, Modifier.fillMaxWidth(),
                    label = { Text("Ejercicios (uno por línea)") }, minLines = 3, shape = RoundedCornerShape(16.dp),
                )
                if (mode != "Cardio") Stepper("Rondas", "$rounds", { rounds = (rounds - 1).coerceAtLeast(1) }, { rounds = (rounds + 1).coerceAtMost(30) })
                Stepper(
                    if (mode == "Cardio") "Duración" else "Trabajo",
                    if (mode == "Cardio") "${work / 60} min" else "$work s",
                    { work = (work - (if (mode == "Cardio") 60 else 5)).coerceAtLeast(if (mode == "Cardio") 60 else 5) },
                    { work = (work + (if (mode == "Cardio") 60 else 5)).coerceAtMost(7200) },
                )
                if (mode != "Cardio") Stepper("Descanso", "$rest s", { rest = (rest - 5).coerceAtLeast(0) }, { rest = (rest + 5).coerceAtMost(600) })
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    onSave(
                        RoutineEntity(
                            name = name.trim(), mode = mode,
                            exercises = exercises.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n"),
                            rounds = rounds, workSec = work, restSec = rest,
                        ),
                    )
                },
            ) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun RunningWorkout(vm: GymViewModel, w: WorkoutState) {
    val view = LocalView.current
    val activity = view.context as? Activity
    DisposableEffect(w.running, w.phase) {
        view.keepScreenOn = w.running
        val controller = activity?.window?.let { WindowInsetsControllerCompat(it, view) }
        if (w.phase != Phase.IDLE) {
            controller?.hide(WindowInsetsCompat.Type.systemBars())
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        onDispose {
            view.keepScreenOn = false
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    val scheme = MaterialTheme.colorScheme
    val glassOn = LocalGlassBackdrop.current != null
    val workoutBackdrop = rememberGlassBackdrop()

    val progress = if (w.phase == Phase.DONE) 1f else (w.left.toFloat() / w.phaseTotal.coerceAtLeast(1)).coerceIn(0f, 1f)
    val anim by animateFloatAsState(progress, tween(850, easing = LinearEasing), label = "story-progress")

    // La barra superior CRECE de 0 a 1 durante cada fase; al empezar una fase nueva vuelve a 0 sin animación hacia atrás.
    val elapsedTarget = if (w.phase == Phase.DONE) 1f else (1f - progress).coerceIn(0f, 1f)
    var previousElapsed by remember { mutableFloatStateOf(0f) }
    val grown by animateFloatAsState(
        targetValue = elapsedTarget,
        animationSpec = if (elapsedTarget + 0.2f < previousElapsed) snap<Float>() else tween<Float>(850, easing = LinearEasing),
        label = "story-grow",
    )
    SideEffect { previousElapsed = elapsedTarget }

    val isRest = w.phase == Phase.REST
    val isDone = w.phase == Phase.DONE
    // Colores del sistema (Material You): trabajo = primario, descanso = terciario.
    val accent = if (isRest) scheme.tertiary else scheme.primary
    val onAccent = if (isRest) scheme.onTertiary else scheme.onPrimary
    val ink = scheme.onBackground
    val title = when (w.phase) {
        Phase.WORK -> "A ENTRENAR"
        Phase.REST -> "RECUPERA"
        Phase.DONE -> "ENTRENAMIENTO COMPLETADO"
        else -> ""
    }
    val nextExercise = if (w.exercises.isNotEmpty() && w.round < w.rounds) w.exercises[w.round % w.exercises.size] else ""

    Box(Modifier.fillMaxSize()) {
        // Fondo (también es lo que el vidrio desenfoca): degradado y destellos con los colores del sistema.
        Box(
            Modifier
                .fillMaxSize()
                .recordBackdrop(workoutBackdrop)
                .background(
                    Brush.linearGradient(
                        listOf(lerp(scheme.background, accent, 0.22f), scheme.background, lerp(scheme.background, scheme.secondary, 0.16f)),
                    ),
                )
                .drawBehind {
                    val c1 = Offset(size.width * 0.85f, size.height * 0.22f)
                    drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.45f), Color.Transparent), center = c1, radius = size.width * 0.7f), radius = size.width * 0.7f, center = c1)
                    val c2 = Offset(size.width * 0.10f, size.height * 0.78f)
                    drawCircle(Brush.radialGradient(listOf(scheme.secondary.copy(alpha = 0.35f), Color.Transparent), center = c2, radius = size.width * 0.8f), radius = size.width * 0.8f, center = c2)
                },
        )
        Column(
            Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Segmentos superiores al estilo de historias: uno por ronda; el actual crece con la fase.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(w.rounds.coerceIn(1, 30)) { index ->
                    val segmentProgress = when {
                        isDone || index < w.round - 1 -> 1f
                        index > w.round - 1 -> 0f
                        else -> grown
                    }
                    Box(Modifier.weight(1f).height(6.dp).background(ink.copy(alpha = 0.18f), RoundedCornerShape(8.dp))) {
                        Box(Modifier.fillMaxWidth(segmentProgress).fillMaxHeight().background(accent, RoundedCornerShape(8.dp)))
                    }
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp)
                    .then(if (glassOn) Modifier.liquidGlass(RoundedCornerShape(28.dp), workoutBackdrop).padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp) else Modifier),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(w.routineName.ifBlank { w.mode }.uppercase(), color = ink.copy(alpha = .78f), style = MaterialTheme.typography.labelLarge, letterSpacing = 1.4.sp)
                    Text("RONDA ${w.round} / ${w.rounds}", color = ink.copy(alpha = .60f), style = MaterialTheme.typography.labelMedium)
                }
                IconButton(onClick = { vm.finishWorkout() }) {
                    Icon(Icons.Rounded.Close, "Terminar entrenamiento", tint = ink)
                }
            }

            Spacer(Modifier.weight(1f))
            Text(title, color = accent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp)
            Spacer(Modifier.height(14.dp))
            Text(
                when {
                    isDone -> "¡Buen trabajo!"
                    isRest -> "Tómate un respiro"
                    else -> w.currentExercise.ifBlank { w.mode }
                },
                color = ink, style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
            )
            if (isRest && nextExercise.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text("SIGUIENTE: $nextExercise", color = ink.copy(alpha = .68f), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(30.dp))

            Box(
                Modifier
                    .size(270.dp)
                    .then(if (glassOn) Modifier.liquidGlass(CircleShape, workoutBackdrop, elevation = 14.dp) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.fillMaxSize().padding(if (glassOn) 12.dp else 0.dp)) {
                    val stroke = 13.dp.toPx()
                    val topLeft = Offset(stroke / 2, stroke / 2)
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    drawArc(ink.copy(alpha = .13f), 0f, 360f, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                    rotate(-90f) {
                        drawArc(brush = Brush.sweepGradient(listOf(accent, ink, accent)), startAngle = 0f,
                            sweepAngle = 360f * anim, useCenter = false, topLeft = topLeft, size = arcSize,
                            style = Stroke(stroke, cap = StrokeCap.Round))
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(fmtClock(if (isDone) w.elapsed else w.left), color = ink, fontSize = 62.sp, fontWeight = FontWeight.Black)
                    Text(if (isDone) "TIEMPO TOTAL" else if (isRest) "DESCANSO" else "TIEMPO RESTANTE", color = ink.copy(alpha = .62f), style = MaterialTheme.typography.labelMedium, letterSpacing = 1.5.sp)
                }
            }
            Spacer(Modifier.weight(1f))

            Box(
                Modifier
                    .fillMaxWidth()
                    .then(if (glassOn) Modifier.liquidGlass(RoundedCornerShape(36.dp), workoutBackdrop, elevation = 10.dp).padding(10.dp) else Modifier),
            ) {
                if (isDone) {
                    Button(onClick = { vm.resetWorkout() }, modifier = Modifier.fillMaxWidth().height(58.dp), colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent)) {
                        Text("FINALIZAR", fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = { vm.finishWorkout() }, modifier = Modifier.weight(1f).height(58.dp), border = androidx.compose.foundation.BorderStroke(1.dp, ink.copy(alpha = .35f)), colors = ButtonDefaults.outlinedButtonColors(contentColor = ink)) {
                            Icon(Icons.Rounded.Stop, null); Spacer(Modifier.width(6.dp)); Text("Terminar")
                        }
                        Button(onClick = { vm.togglePause() }, modifier = Modifier.weight(1.35f).height(58.dp), colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent)) {
                            Icon(if (w.running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null)
                            Spacer(Modifier.width(7.dp)); Text(if (w.running) "PAUSAR" else "CONTINUAR", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
