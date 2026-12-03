package com.marrdev.gymcoachai

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.content.ContextCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.marrdev.gymcoachai.alarms.ReminderScheduler
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class ChatLine(val id: Long, val role: String, val content: String, val suggestions: List<JSONObject> = emptyList(), val createdAt: Long = System.currentTimeMillis())

val DEFAULT_MODELS = listOf("gpt-4o-mini", "gpt-4o", "gpt-4.1-mini", "gpt-4.1")
private const val FALLBACK_MODEL = "gpt-4o-mini"
private const val SYNC_DEBOUNCE_MS = 1_200L
private const val RETRY_MIN_MS = 15_000L
private const val RETRY_MAX_MS = 10 * 60_000L

class GymViewModel(
    private val appContext: Context,
    private val db: GymDatabase,
    private val vault: ApiKeyVault,
) : ViewModel() {
    private val dao = db.dao()
    private val uiPrefs = appContext.getSharedPreferences("ui_settings", Context.MODE_PRIVATE)

    // ───────── estado general ─────────
    /** true hasta que se lee la base de datos; evita mostrar el registro un instante por error. */
    var loading by mutableStateOf(true); private set
    var user by mutableStateOf<UserEntity?>(null); private set
    var dynamicColor by mutableStateOf(uiPrefs.getBoolean("dynamic_color", true)); private set
    /** Pestaña que otra parte de la app (por ejemplo el coach) pide abrir. */
    var requestedTab by mutableStateOf<String?>(null)

    val routines = dao.routines().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val notes = dao.reminders(false).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val alarms = dao.reminders(true).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val sessions = dao.sessions().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val conditions = dao.conditions().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // ───────── chat / IA ─────────
    var messages by mutableStateOf<List<ChatLine>>(emptyList()); private set
    var hasApiKey by mutableStateOf(false); private set
    var localProvider by mutableStateOf(LocalAiProvider.fromId(uiPrefs.getString("local_ai_provider", "openai") ?: "openai")); private set
    var keyMessage by mutableStateOf<String?>(null); private set
    var busy by mutableStateOf(false); private set
    var chatError by mutableStateOf<String?>(null); private set
    var aiModel by mutableStateOf(uiPrefs.getString("ai_model", FALLBACK_MODEL) ?: FALLBACK_MODEL); private set
    var models by mutableStateOf(DEFAULT_MODELS); private set
    // Cada fuente (API Key propia / servicio incluido) tiene su propia lista y su propio modelo elegido.
    private var ownModels = listOf(localProvider.defaultModel)
    private var accountModels: List<String> = emptyList()
    var modelsLoading by mutableStateOf(false); private set
    var modelsMessage by mutableStateOf<String?>(null); private set

    // ───────── cuenta (opcional) ─────────
    private val auth = AuthManager(appContext)
    val authAvailable: Boolean get() = auth.available
    val googleAvailable: Boolean get() = auth.googleAvailable
    var account by mutableStateOf<AccountInfo?>(null); private set
    var authBusy by mutableStateOf(false); private set
    var authMessage by mutableStateOf<String?>(null)
    var syncBusy by mutableStateOf(false); private set
    var syncMessage by mutableStateOf<String?>(null); private set
    var lastSyncAt by mutableStateOf(0L); private set
    private var syncPending = false
    private var debounceJob: Job? = null
    private var retryJob: Job? = null
    private var retryDelayMs = RETRY_MIN_MS
    private var remoteListener: ListenerRegistration? = null
    private val syncManager by lazy { FirestoreSyncManager(appContext) }
    var aiSource by mutableStateOf(uiPrefs.getString("ai_source", "account") ?: "account"); private set
    var quotaText by mutableStateOf<String?>(null); private set
    val backendConfigured: Boolean get() = BuildConfig.BACKEND_URL.isNotBlank()
    /** Con sesión iniciada y el servicio configurado, el coach usa la API Key del desarrollador vía backend. */
    val useBackend: Boolean get() = account != null && aiSource == "account" && backendConfigured
    val canChat: Boolean get() = useBackend || hasApiKey

    // ───────── anuncios recompensados (+mensajes del coach) ─────────
    private val rewardedAds by lazy { RewardedAdManager(appContext) }
    /** El anuncio está cargado y puede mostrarse. */
    val adReady: Boolean get() = rewardedAds.ready
    /** Se acabaron los mensajes (los del día y los extra). */
    var quotaExhausted by mutableStateOf(false); private set
    /** Mensajes extra ganados con anuncios que todavía no se han gastado. */
    var bonusMessages by mutableStateOf(0); private set
    /** Anuncios que aún puede ver hoy (null = aún no se sabe). */
    var adsLeftToday by mutableStateOf<Int?>(null); private set
    /** Mensajes que da cada anuncio (lo define el servidor). */
    var rewardChats by mutableStateOf(5); private set
    /** Mostrando el anuncio o esperando a que AdMob confirme la recompensa al servidor. */
    var adBusy by mutableStateOf(false); private set

    private fun applyQuota(remaining: Int?, limit: Int?, bonus: Int?, adsLeft: Int? = null, reward: Int? = null) {
        bonusMessages = bonus ?: 0
        adsLeft?.let { adsLeftToday = it }
        reward?.takeIf { it > 0 }?.let { rewardChats = it }
        quotaText = remaining?.let {
            val extra = if (bonusMessages > 0) " · +$bonusMessages extra" else ""
            "Te quedan $it de ${limit ?: "?"} mensajes hoy$extra"
        }
        quotaExhausted = remaining != null && remaining <= 0 && bonusMessages <= 0
    }

    /** Al abrir el chat: prepara el anuncio y lee la cuota real del servidor. */
    fun onChatOpened() {
        if (!useBackend) return
        rewardedAds.init()
        rewardedAds.load()
        refreshQuota()
    }

    fun refreshQuota() {
        if (!useBackend) return
        viewModelScope.launch {
            val token = auth.idToken() ?: return@launch
            runCatching { BackendClient(BuildConfig.BACKEND_URL).quota(token) }
                .onSuccess { applyQuota(it.remaining, it.limit, it.bonus, it.adsLeft, it.reward) }
        }
    }

    /** Muestra el anuncio; los mensajes se suman cuando AdMob confirma la visualización al servidor. */
    fun watchAdForMessages(activity: Activity) {
        val uid = account?.uid ?: return
        if (adBusy || !useBackend) return
        if (adsLeftToday == 0) { message = "Ya viste el máximo de anuncios de hoy. Mañana podrás ver más."; return }
        if (!rewardedAds.ready) {
            rewardedAds.load()
            message = "El anuncio aún se está cargando. Inténtalo en unos segundos."
            return
        }
        adBusy = true
        var earned = false
        rewardedAds.show(
            activity, uid,
            onRewarded = { earned = true; viewModelScope.launch { claimReward() } },
            onClosed = { if (!earned) adBusy = false },
        )
    }

    /** La recompensa la acredita el servidor (AdMob → /ssv); aquí solo se consulta hasta que aparezca. */
    private suspend fun claimReward() {
        val before = bonusMessages
        val client = BackendClient(BuildConfig.BACKEND_URL)
        repeat(10) { attempt ->
            delay(if (attempt == 0) 2_000L else 3_000L)
            val status = runCatching { auth.idToken()?.let { client.quota(it) } }.getOrNull()
            if (status != null) {
                applyQuota(status.remaining, status.limit, status.bonus, status.adsLeft, status.reward)
                if (status.bonus > before) {
                    chatError = null
                    message = "¡Listo! Ganaste ${status.bonus - before} mensajes más."
                    adBusy = false
                    return
                }
            }
        }
        message = "Google aún está confirmando tu recompensa. Se reflejará en unos instantes."
        adBusy = false
    }

    // ───────── salud ─────────
    // Este ajuste controla si el coach IA recibe el contexto de salud; no es consentimiento de nube.
    var shareHealth by mutableStateOf(uiPrefs.getBoolean("share_health", true)); private set
    // El consentimiento para sincronizar datos médicos es independiente y comienza desactivado.
    var healthSyncConsent by mutableStateOf(false); private set
    private var healthSyncConsentExplicit = false
    var healthAsked by mutableStateOf(uiPrefs.getBoolean("health_asked", false)); private set
    var openHealthDialog by mutableStateOf(false)

    /** Mensaje corto para mostrar como aviso (Toast). */
    var message by mutableStateOf<String?>(null)

    // ───────── entrenamiento ─────────
    var workout by mutableStateOf(WorkoutState()); private set
    private var timerJob: Job? = null
    private var workoutStartMs = 0L

    init {
        account = auth.current()
        loadHealthConsentForAccount(account)
        loadModelForSource()
        auth.listen { changed ->
            val previousUid = account?.uid
            account = changed
            if (changed?.uid != previousUid) loadHealthConsentForAccount(changed)
            loadModelForSource()
            if (changed == null) stopAutoSync()
            else if (changed.uid != previousUid) { startAutoSync(changed.uid); syncNow() }
        }
        viewModelScope.launch {
            runCatching { LegacyUserImporter(appContext, db).importIfNeeded() }
            user = runCatching { dao.getUser() }.getOrNull()
            // Fotos guardadas por versiones anteriores (pesadas): se comprimen una sola vez.
            runCatching {
                val u = user
                if (u != null) {
                    PhotoUtils.recompressIfHeavy(appContext, u.imagePath)?.let { newPath ->
                        dao.saveUser(u.copy(imagePath = newPath))
                        PhotoUtils.deleteOld(appContext, u.imagePath)
                        account?.uid?.let { uiPrefs.edit().putLong("profile_updated_at_$it", System.currentTimeMillis()).apply() }
                        user = dao.getUser()
                    }
                }
            }
            messages = runCatching {
                dao.messages().map { ChatLine(it.id, it.role, it.content, parseSuggestions(it.suggestions), it.createdAt) }
            }.getOrDefault(emptyList())
            hasApiKey = vault.hasKey(localProvider.id)
            loading = false
            account?.let { startAutoSync(it.uid); syncNow() }
        }
    }

    private fun parseSuggestions(json: String): List<JSONObject> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        }.getOrDefault(emptyList())
    }

    // ───────── ajustes ─────────
    fun updateDynamicColor(value: Boolean) {
        dynamicColor = value
        uiPrefs.edit().putBoolean("dynamic_color", value).apply()
    }

    private val modelPrefKey: String get() = if (useBackend) "ai_model_account" else "ai_model_own"

    fun updateModel(value: String) {
        aiModel = value
        val edit = uiPrefs.edit().putString(modelPrefKey, value.trim())
        if (!useBackend) edit.putString("ai_model_${localProvider.id}", value.trim())
        edit.apply()
    }

    /**
     * Muestra la lista y el modelo de la fuente activa (servicio incluido o API Key propia).
     * Así un modelo caro elegido con tu propia clave no se queda marcado al cambiar al servicio incluido.
     */
    private fun loadModelForSource() {
        if (useBackend) {
            models = accountModels.ifEmpty { listOf(FALLBACK_MODEL) }
            val saved = uiPrefs.getString("ai_model_account", null)
            aiModel = saved?.takeIf { accountModels.isEmpty() || it in accountModels }
                ?: accountModels.firstOrNull() ?: FALLBACK_MODEL
            if (accountModels.isEmpty()) refreshModels()
        } else {
            models = ownModels
            val savedModel = uiPrefs.getString("ai_model_${localProvider.id}", null)
                ?: uiPrefs.getString("ai_model_own", null)
            aiModel = savedModel?.takeIf { it in ownModels } ?: localProvider.defaultModel
            hasApiKey = vault.hasKey(localProvider.id)
        }
    }

    fun updateLocalProvider(providerId: String) {
        localProvider = LocalAiProvider.fromId(providerId)
        uiPrefs.edit().putString("local_ai_provider", localProvider.id).apply()
        ownModels = listOf(localProvider.defaultModel)
        models = ownModels
        val savedModel = uiPrefs.getString("ai_model_${localProvider.id}", null)
        aiModel = savedModel?.takeIf { it in ownModels } ?: localProvider.defaultModel
        hasApiKey = vault.hasKey(localProvider.id)
        modelsMessage = null
        keyMessage = null
    }

    fun refreshModels() {
        val forBackend = useBackend
        viewModelScope.launch {
            modelsLoading = true
            modelsMessage = null
            try {
                val list = if (forBackend) {
                    val token = auth.idToken() ?: error("Vuelve a iniciar sesión.")
                    BackendClient(BuildConfig.BACKEND_URL).models(token)
                } else {
                    LocalAiClient(localProvider, vault.read(localProvider.id)).listModels()
                }
                if (list.isNotEmpty()) {
                    if (forBackend) accountModels = list else ownModels = list
                    // Solo se actualiza la pantalla si la fuente activa sigue siendo la misma.
                    if (forBackend == useBackend) {
                        models = list
                        // Con el servicio incluido solo valen los modelos que el backend permite.
                        if (aiModel !in list) updateModel(list.first())
                    }
                }
                modelsMessage = "${list.size} modelos disponibles."
            } catch (e: Exception) {
                modelsMessage = e.message ?: "No se pudo cargar la lista."
            }
            modelsLoading = false
        }
    }

    /** Devuelve true si la clave se guardó. Una clave inválida no cierra la app. */
    fun saveApiKey(value: String): Boolean {
        val result = runCatching { vault.save(localProvider.id, value.trim()) }
        hasApiKey = vault.hasKey(localProvider.id)
        keyMessage = result.exceptionOrNull()?.let { it.message ?: "No se pudo guardar la clave." }
        return result.isSuccess
    }

    fun saveProfile(name: String, sex: String, age: Int, height: Double, weight: Double, goals: String, imagePath: String) =
        viewModelScope.launch {
            val previous = user
            account?.uid?.let { uiPrefs.edit().putLong("profile_updated_at_${it}", System.currentTimeMillis()).apply() }
            dao.saveUser(
                UserEntity(
                    id = previous?.id ?: 0, name = name.trim(), imagePath = imagePath,
                    age = age, height = height, weight = weight, goals = goals.trim(), sex = sex,
                ),
            )
            if (previous != null && previous.imagePath != imagePath) PhotoUtils.deleteOld(appContext, previous.imagePath)
            user = dao.getUser()
            syncNow()
        }

    // ───────── notas y alarmas ─────────
    fun saveReminder(r: ReminderEntity) = viewModelScope.launch {
        try {
            persistReminder(r)
        } catch (e: Exception) {
            message = "No se pudo guardar: ${e.message ?: "error desconocido"}"
        }
    }

    private suspend fun persistReminder(r: ReminderEntity): ReminderEntity {
        val id = dao.upsertReminder(r).toInt()
        val saved = if (r.id == 0) r.copy(id = id) else r
        ReminderScheduler.schedule(appContext, saved)
        syncNow()
        return saved
    }

    fun deleteReminder(r: ReminderEntity) = viewModelScope.launch {
        ReminderScheduler.cancel(appContext, r.id)
        account?.let { runCatching { syncManager.deleteRemote(it.uid, dao, "reminders", r.id.toLong()) } }
        dao.deleteReminder(r)
        syncNow()
    }

    // ───────── rutinas ─────────
    fun saveRoutine(r: RoutineEntity) = viewModelScope.launch { dao.addRoutine(r); syncNow() }
    fun deleteRoutine(r: RoutineEntity) = viewModelScope.launch {
        account?.let { runCatching { syncManager.deleteRemote(it.uid, dao, "routines", r.id) } }
        dao.deleteRoutine(r)
        syncNow()
    }

    // ───────── entrenamiento ─────────
    fun selectMode(name: String) {
        if (workout.phase != Phase.IDLE) return
        val s = modeSpec(name)
        workout = WorkoutState(mode = s.name, rounds = s.rounds, work = s.work, rest = s.rest)
    }

    fun adjustRounds(d: Int) { if (workout.phase == Phase.IDLE) workout = workout.copy(rounds = (workout.rounds + d).coerceIn(1, 30)) }
    fun adjustWork(d: Int) {
        if (workout.phase != Phase.IDLE) return
        val step = if (workout.mode == "Cardio") 60 else 5
        workout = workout.copy(work = (workout.work + d * step).coerceIn(step, 7200))
    }
    fun adjustRest(d: Int) { if (workout.phase == Phase.IDLE) workout = workout.copy(rest = (workout.rest + d * 5).coerceIn(0, 600)) }

    fun startRoutine(r: RoutineEntity) {
        if (workout.active) return
        workout = WorkoutState(
            mode = r.mode, routineName = r.name,
            exercises = r.exercises.lines().map { it.trim() }.filter { it.isNotEmpty() },
            rounds = r.rounds, work = r.workSec, rest = r.restSec,
        )
        startWorkout()
    }

    fun startWorkout(): Boolean {
        val s = workout
        if (s.phase != Phase.IDLE) return false
        workoutStartMs = System.currentTimeMillis()
        workout = s.copy(phase = Phase.WORK, running = true, left = s.work, phaseTotal = s.work, round = 1, elapsed = 0)
        startWorkoutKeepAlive()
        buzz()
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(1000)
                tick()
            }
        }
        requestedTab = "Rutinas"
        return true
    }

    fun togglePause() {
        val s = workout
        if (!s.active) return
        val resume = !s.running
        workout = s.copy(running = resume)
        if (resume) startWorkoutKeepAlive() else stopWorkoutKeepAlive()
    }

    private fun startWorkoutKeepAlive() {
        runCatching {
            ContextCompat.startForegroundService(appContext, Intent(appContext, WorkoutForegroundService::class.java))
        }
    }

    private fun stopWorkoutKeepAlive() {
        runCatching { appContext.stopService(Intent(appContext, WorkoutForegroundService::class.java)) }
    }

    private fun announceTransition(phase: Phase, exercise: String, round: Int) {
        val isRest = phase == Phase.REST
        val title = if (isRest) "¡A descansar!" else "¡Siguiente ejercicio!"
        val detail = if (isRest) "Descansa antes de la ronda ${round + 1}" else exercise.ifBlank { "Ronda $round" }
        WorkoutNotifications.transition(appContext, title, detail)
    }

    private fun tick() {
        val s = workout
        if (!s.running || !s.active) return
        val st = s.copy(elapsed = s.elapsed + 1)
        val left = s.left - 1
        if (left > 0) {
            workout = st.copy(left = left)
            return
        }
        when (s.phase) {
            Phase.WORK -> when {
                s.round >= s.rounds -> { workout = st; finishWorkout() }
                s.rest > 0 -> { buzz(); workout = st.copy(phase = Phase.REST, left = s.rest, phaseTotal = s.rest); announceTransition(Phase.REST, s.currentExercise, s.round) }
                else -> { buzz(); workout = st.copy(round = s.round + 1, left = s.work, phaseTotal = s.work); announceTransition(Phase.WORK, workout.currentExercise, workout.round) }
            }
            Phase.REST -> { buzz(); workout = st.copy(phase = Phase.WORK, round = s.round + 1, left = s.work, phaseTotal = s.work); announceTransition(Phase.WORK, workout.currentExercise, workout.round) }
            else -> Unit
        }
    }

    fun finishWorkout() {
        timerJob?.cancel()
        stopWorkoutKeepAlive()
        val s = workout
        if (!s.active) return
        buzz()
        if (s.elapsed >= 10) {
            viewModelScope.launch {
                dao.addSession(
                    SessionEntity(
                        startMs = workoutStartMs, endMs = System.currentTimeMillis(),
                        mode = s.mode, routineName = s.routineName, source = "phone",
                    ),
                )
                syncNow()
            }
        }
        workout = s.copy(phase = Phase.DONE, running = false)
    }

    fun resetWorkout() {
        timerJob?.cancel()
        stopWorkoutKeepAlive()
        val spec = modeSpec(workout.mode)
        workout = WorkoutState(mode = spec.name, rounds = spec.rounds, work = spec.work, rest = spec.rest)
    }

    private fun buzz() {
        val v = appContext.getSystemService(Vibrator::class.java) ?: return
        v.vibrate(VibrationEffect.createOneShot(250, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    // ───────── coach IA ─────────
    fun reportChatError(text: String) { chatError = text }

    fun clearChat() = viewModelScope.launch {
        dao.clearChat()
        messages = emptyList()
        chatError = null
    }

    /** Exporta la conversación local en un JSON portable; no incluye claves ni datos de cuenta. */
    fun exportChatJson(): String {
        val root = JSONObject()
            .put("format", "gymcoachai-chat")
            .put("version", 1)
            .put("exportedAt", System.currentTimeMillis())
        val items = JSONArray()
        messages.forEach { line ->
            items.put(JSONObject()
                .put("role", line.role)
                .put("content", line.content)
                .put("createdAt", line.createdAt)
                .put("suggestions", JSONArray(line.suggestions.map { it.toString() })))
        }
        root.put("messages", items)
        return root.toString(2)
    }

    /** Importa y reemplaza la conversación visible, conservando el historial para dar continuidad al coach. */
    fun importChatJson(raw: String) = viewModelScope.launch {
        runCatching {
            val root = JSONObject(raw)
            require(root.optString("format") == "gymcoachai-chat") { "El archivo no es una exportación de GymCoachAI." }
            require(root.optInt("version") == 1) { "La versión del archivo no es compatible." }
            val array = root.optJSONArray("messages") ?: error("El archivo no contiene mensajes.")
            require(array.length() <= 5000) { "El chat supera el máximo de 5000 mensajes." }
            val imported = (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                val role = item.optString("role")
                require(role == "user" || role == "assistant") { "El archivo contiene un rol no válido." }
                val content = item.optString("content")
                require(content.isNotBlank() && content.length <= 100_000) { "El archivo contiene un mensaje vacío o demasiado largo." }
                val suggestionsArray = item.optJSONArray("suggestions") ?: JSONArray()
                val suggestions = JSONArray()
                for (i in 0 until suggestionsArray.length()) {
                    val value = suggestionsArray.opt(i)
                    if (value is JSONObject) suggestions.put(value)
                    else if (value is String) runCatching { suggestions.put(JSONObject(value)) }
                }
                ChatMessageEntity(
                    role = role,
                    content = content,
                    createdAt = item.optLong("createdAt", System.currentTimeMillis()),
                    suggestions = suggestions.toString().takeIf { suggestions.length() > 0 } ?: "",
                )
            }
            require(imported.isNotEmpty()) { "La conversación está vacía." }
            dao.clearChat()
            imported.forEach { dao.addMessage(it) }
            messages = dao.messages().map { ChatLine(it.id, it.role, it.content, parseSuggestions(it.suggestions), it.createdAt) }
            chatError = null
            message = "Chat importado. Puedes continuar la conversación con su contexto anterior."
        }.onFailure { error ->
            chatError = "No se pudo importar el chat: ${error.message ?: "archivo inválido"}"
        }
    }

    fun send(text: String) {
        viewModelScope.launch {
            val t = text.trim()
            if (t.isEmpty() || busy) return@launch
            if (useBackend && t.length > 150) {
                chatError = "La versión gratuita permite hasta 150 caracteres por mensaje (${t.length}/150). Usa tu propia API Key para mensajes más largos."
                return@launch
            }
            chatError = null
            val userId = dao.addMessage(ChatMessageEntity(role = "user", content = t))
            messages = messages + ChatLine(userId, "user", t)
            busy = true
            try {
                val history = messages.takeLast(12).map { it.role to it.content }
                val health = if (shareHealth) conditions.value else null
                val prompt = AiAssistant.systemPrompt(user, routines.value.map { it.name }, health)
                val model = aiModel.trim().ifBlank { FALLBACK_MODEL }
                val parsed = if (useBackend) {
                    val token = auth.idToken() ?: error("Vuelve a iniciar sesión.")
                    val reply = BackendClient(BuildConfig.BACKEND_URL).chat(token, model, prompt, history)
                    applyQuota(reply.remaining, reply.limit, reply.bonus)
                    AiAssistant.parse(reply.content)
                } else {
                    val key = vault.read(localProvider.id)
                    AiAssistant.parse(LocalAiClient(localProvider, key).chat(model, listOf("system" to prompt) + history))
                }

                val done = parsed.actions.mapNotNull { applyAction(it) }
                val content = (listOf(parsed.reply) + done.map { "✓ $it" }).joinToString("\n\n")
                val suggestions = parsed.suggestions.filter { isValidAction(it) }
                val json = if (suggestions.isEmpty()) "" else JSONArray(suggestions).toString()
                val id = dao.addMessage(ChatMessageEntity(role = "assistant", content = content, suggestions = json))
                messages = messages + ChatLine(id, "assistant", content, suggestions)
            } catch (e: Exception) {
                if (e is ApiException && e.code == 429) { quotaExhausted = true; bonusMessages = 0 }
                chatError = "No pude responder: ${e.message ?: "error desconocido"}"
            }
            busy = false
        }
    }

    /** Ejecuta una propuesta del coach cuando el usuario toca su botón. */
    fun applySuggestion(messageId: Long, index: Int) {
        viewModelScope.launch {
            val line = messages.firstOrNull { it.id == messageId } ?: return@launch
            val action = line.suggestions.getOrNull(index) ?: return@launch
            val result = applyAction(action) ?: "No se pudo aplicar la propuesta."
            val remaining = line.suggestions.filterIndexed { i, _ -> i != index }
            dao.setSuggestions(messageId, if (remaining.isEmpty()) "" else JSONArray(remaining).toString())
            messages = messages.map { if (it.id == messageId) it.copy(suggestions = remaining) else it }
            val text = "✓ $result"
            val id = dao.addMessage(ChatMessageEntity(role = "assistant", content = text))
            messages = messages + ChatLine(id, "assistant", text)
        }
    }

    private fun isValidAction(a: JSONObject): Boolean = when (a.optString("type")) {
        "add_routine" -> a.optString("name").isNotBlank()
        "start_workout" -> true
        "add_note" -> a.optString("title").isNotBlank()
        "add_alarm" -> parseTime(a.optString("time")) != null
        else -> false
    }

    private fun parseTime(s: String): Pair<Int, Int>? {
        val m = Regex("^\\s*(\\d{1,2}):(\\d{2})\\s*$").find(s) ?: return null
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        return if (h in 0..23 && min in 0..59) h to min else null
    }

    private fun daysMask(arr: JSONArray?): Int {
        if (arr == null) return 0
        val letters = listOf("L", "M", "X", "J", "V", "S", "D")
        var mask = 0
        for (i in 0 until arr.length()) {
            val idx = letters.indexOf(arr.optString(i).trim().uppercase())
            if (idx >= 0) mask = mask or (1 shl idx)
        }
        return mask
    }

    /** Aplica una acción del coach y devuelve un texto de confirmación, o null si no era válida. */
    private suspend fun applyAction(a: JSONObject): String? {
        if (!isValidAction(a)) return null
        return when (a.optString("type")) {
            "add_routine" -> {
                val name = a.optString("name").trim()
                val arr = a.optJSONArray("exercises")
                val exercises = if (arr == null) emptyList() else (0 until arr.length()).map { arr.optString(it).trim() }.filter { it.isNotEmpty() }
                val spec = modeSpec(a.optString("mode"))
                dao.addRoutine(
                    RoutineEntity(
                        name = name, mode = spec.name, exercises = exercises.joinToString("\n"),
                        rounds = a.optInt("rounds", spec.rounds).coerceIn(1, 30),
                        workSec = a.optInt("work_seconds", spec.work).coerceIn(5, 7200),
                        restSec = a.optInt("rest_seconds", spec.rest).coerceIn(0, 600),
                    ),
                )
                "Rutina «$name» guardada en Rutinas."
            }
            "start_workout" -> {
                if (workout.active) return "Ya hay un entrenamiento en curso."
                val routineName = a.optString("routine").trim()
                val routine = if (routineName.isEmpty()) null
                else dao.routinesOnce().firstOrNull { it.name.equals(routineName, ignoreCase = true) }
                if (routine != null) {
                    startRoutine(routine)
                    "Entrenamiento «${routine.name}» iniciado."
                } else {
                    val spec = modeSpec(a.optString("mode"))
                    workout = WorkoutState(
                        mode = spec.name,
                        rounds = a.optInt("rounds", spec.rounds).coerceIn(1, 30),
                        work = a.optInt("work_seconds", spec.work).coerceIn(5, 7200),
                        rest = a.optInt("rest_seconds", spec.rest).coerceIn(0, 600),
                    )
                    startWorkout()
                    "Entrenamiento de ${spec.name} iniciado."
                }
            }
            "add_note" -> {
                val time = parseTime(a.optString("time"))
                val date = runCatching { LocalDate.parse(a.optString("date").trim()) }.getOrNull()
                val saved = persistReminder(
                    ReminderEntity(
                        title = a.optString("title").trim(), body = a.optString("body").trim(), isAlarm = false,
                        hour = time?.first ?: -1, minute = time?.second ?: 0,
                        dateEpochDay = date?.toEpochDay(),
                    ),
                )
                val whenText = buildString {
                    date?.let { append(" para el ${it.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))}") }
                    time?.let { append(" a las %02d:%02d".format(it.first, it.second)) }
                }
                "Nota «${saved.title}» guardada$whenText."
            }
            "add_alarm" -> {
                val (h, m) = parseTime(a.optString("time"))!!
                val mask = daysMask(a.optJSONArray("days"))
                val saved = persistReminder(
                    ReminderEntity(
                        title = a.optString("title").trim().ifBlank { "Entrenamiento" },
                        isAlarm = true, hour = h, minute = m, daysMask = mask,
                    ),
                )
                "Alarma «${saved.title}» programada a las %02d:%02d.".format(h, m)
            }
            else -> null
        }
    }

    // ───────── cuenta ─────────
    fun signInGoogle(activity: Activity) = launchAuth { auth.signInWithGoogle(activity) }
    fun signInEmail(email: String, password: String) = launchAuth { auth.signInWithEmail(email, password) }
    fun signUpEmail(email: String, password: String) = launchAuth { auth.signUpWithEmail(email, password) }

    private fun launchAuth(block: suspend () -> Result<Unit>) {
        viewModelScope.launch {
            authBusy = true
            authMessage = null
            val result = block()
            result.onFailure { authMessage = it.message }
            result.onSuccess {
                account = auth.current()
                updateAiSource("account")
                syncNow()
            }
            authBusy = false
        }
    }

    fun resetPassword(email: String) {
        viewModelScope.launch {
            authBusy = true
            val result = auth.sendPasswordReset(email)
            authMessage = result.exceptionOrNull()?.message ?: "Te enviamos un correo para restablecer tu contraseña."
            authBusy = false
        }
    }

    fun resendVerification() {
        viewModelScope.launch {
            val result = auth.resendVerification()
            message = result.exceptionOrNull()?.message ?: "Te enviamos de nuevo el correo de verificación."
        }
    }

    /** Vuelve a leer la cuenta (por si ya verificó el correo) y renueva el token. */
    fun refreshAccount() {
        viewModelScope.launch {
            account = auth.reload()
            auth.idToken(forceRefresh = true)
            message = if (account?.emailVerified == true) "Correo verificado." else "Aún no aparece como verificado."
        }
    }

    /** Cierra la sesión y elimina del teléfono los datos privados de la sesión anterior. */
    fun signOut() {
        if (authBusy) return
        viewModelScope.launch {
            authBusy = true
            stopAutoSync()
            runCatching { clearLocalPersonalData() }
                .onFailure { authMessage = "No se pudieron limpiar todos los datos locales: ${it.message}" }
            // La interfaz vuelve a bienvenida incluso si algún archivo local no pudo borrarse.
            user = null
            messages = emptyList()
            auth.signOut()
            account = null
            authBusy = false
            quotaText = null
            quotaExhausted = false; bonusMessages = 0; adsLeftToday = null
            modelsMessage = null
            loadModelForSource()
        }
    }

    /** Elimina datos remotos, cuenta Firebase y datos del dispositivo. No borra si falla un paso remoto. */
    fun deleteAccount(activity: Activity?, password: String = "") {
        if (authBusy) return
        val uid = account?.uid ?: run { authMessage = "No hay una cuenta activa."; return }
        viewModelScope.launch {
            authBusy = true
            authMessage = null
            stopAutoSync()
            var cloudDeletionStarted = false
            try {
                val reauth = auth.reauthenticateForDeletion(activity, password)
                reauth.getOrThrow()
                cloudDeletionStarted = true
                syncManager.deleteAccountData(uid)
                auth.deleteCurrentUser().getOrThrow()
                clearLocalPersonalData()
                account = null
                authMessage = null
                quotaText = null
                quotaExhausted = false; bonusMessages = 0; adsLeftToday = null
                modelsMessage = null
                loadModelForSource()
            } catch (e: Exception) {
                // Si Firestore/Auth falla, no se simula una eliminación exitosa.
                authMessage = (e.message ?: "No se pudo eliminar la cuenta. Inténtalo de nuevo.") +
                    if (cloudDeletionStarted) " La sincronización quedó pausada para evitar restaurar datos borrados; puedes volver a intentar la eliminación." else ""
                // Si ya empezó el borrado remoto, no reanudar sync y recrear documentos eliminados.
                if (!cloudDeletionStarted && account != null) startAutoSync(uid)
            } finally {
                authBusy = false
            }
        }
    }

    private suspend fun clearLocalPersonalData() {
        val failures = mutableListOf<String>()
        suspend fun attempt(action: suspend () -> Unit) {
            runCatching { action() }.onFailure { failures += (it.message ?: "error local") }
        }
        var oldPhoto = ""
        attempt { oldPhoto = dao.getUser()?.imagePath.orEmpty() }
        attempt { dao.allReminders().forEach { ReminderScheduler.cancel(appContext, it.id) } }
        attempt { dao.clearChat() }
        attempt { dao.clearRoutines() }
        attempt { dao.clearReminders() }
        attempt { dao.clearSessions() }
        attempt { dao.clearConditions() }
        attempt { dao.clearAllMappings() }
        attempt { dao.clearUser() }
        runCatching { PhotoUtils.deleteOld(appContext, oldPhoto) }
        runCatching {
            appContext.filesDir.listFiles()?.filter { it.name.startsWith("profile_") }?.forEach { it.delete() }
            CrashLogger.clear(appContext)
        }
        // Evita que el importador de versiones antiguas restaure el perfil después del cierre.
        runCatching { appContext.getDatabasePath("fitness_app.db").delete() }
        runCatching { vault.clear() }
        runCatching { appContext.getSharedPreferences("wear_sync", Context.MODE_PRIVATE).edit().clear().apply() }
        val prefsEditor = uiPrefs.edit()
        uiPrefs.all.keys.filter {
            it.startsWith("health_sync_consent_") || it.startsWith("health_sync_consent_set_") ||
                it.startsWith("profile_updated_at_") || it == "sync_last_uid" ||
                it == "health_asked" || it == "share_health" || it == "ai_source"
        }.forEach { prefsEditor.remove(it) }
        prefsEditor.apply()
        user = null
        messages = emptyList()
        hasApiKey = false
        healthAsked = false
        shareHealth = true
        healthSyncConsent = false
        healthSyncConsentExplicit = false
        aiSource = "own"
        syncMessage = null
        lastSyncAt = 0L
        if (failures.isNotEmpty()) error("Algunos datos no pudieron borrarse: ${failures.joinToString()}")
    }

    fun updateAiSource(source: String) {
        aiSource = source
        uiPrefs.edit().putString("ai_source", source).apply()
        quotaText = null
        quotaExhausted = false; bonusMessages = 0; adsLeftToday = null
        modelsMessage = null
        loadModelForSource()
    }

    // ───────── salud ─────────
    fun addCondition(name: String, kind: String, notes: String) = viewModelScope.launch {
        if (name.isBlank()) return@launch
        dao.addCondition(HealthConditionEntity(name = name.trim(), kind = kind, notes = notes.trim()))
        markHealthAsked()
        if (healthSyncConsent) syncNow()
    }

    fun deleteCondition(c: HealthConditionEntity) = viewModelScope.launch {
        if (healthSyncConsent) account?.let { runCatching { syncManager.deleteRemote(it.uid, dao, "health_conditions", c.id) } }
        dao.deleteCondition(c)
        if (healthSyncConsent) syncNow()
    }

    fun markHealthAsked() {
        healthAsked = true
        uiPrefs.edit().putBoolean("health_asked", true).apply()
    }

    fun updateShareHealth(value: Boolean) {
        shareHealth = value
        uiPrefs.edit().putBoolean("share_health", value).apply()
    }

    private fun loadHealthConsentForAccount(acc: AccountInfo?) {
        if (acc == null) {
            healthSyncConsent = false
            healthSyncConsentExplicit = false
            return
        }
        healthSyncConsent = uiPrefs.getBoolean("health_sync_consent_${acc.uid}", false)
        healthSyncConsentExplicit = uiPrefs.getBoolean("health_sync_consent_set_${acc.uid}", false)
    }

    fun updateHealthSyncConsent(value: Boolean) {
        val uid = account?.uid ?: return
        healthSyncConsent = value
        healthSyncConsentExplicit = true
        uiPrefs.edit().putBoolean("health_sync_consent_${uid}", value)
            .putBoolean("health_sync_consent_set_${uid}", true).apply()
        syncNow()
    }

    // ───────── sincronización automática ─────────

    /** Escucha cambios hechos desde otros dispositivos y se sincroniza sola. */
    private fun startAutoSync(uid: String) {
        remoteListener?.remove()
        remoteListener = runCatching { syncManager.listenForRemoteChanges(uid) { syncNow() } }.getOrNull()
    }

    private fun stopAutoSync() {
        remoteListener?.remove()
        remoteListener = null
        debounceJob?.cancel()
        retryJob?.cancel()
        syncPending = false
        syncMessage = null
        lastSyncAt = 0L
    }

    /** Se llama al volver a la app: asegura que lo que cambió mientras estaba cerrada se descargue. */
    fun onAppForeground() {
        if (!loading && account != null) syncNow()
    }

    /**
     * Pide una sincronización con la cuenta. Varios cambios seguidos se agrupan en una sola
     * (espera ~1 s) y nunca corren dos a la vez. Los chats y las API Keys nunca se incluyen.
     */
    fun syncNow() {
        if (account == null) return
        if (syncBusy) {
            syncPending = true
            return
        }
        debounceJob?.cancel()
        debounceJob = viewModelScope.launch {
            delay(SYNC_DEBOUNCE_MS)
            runSync()
        }
    }

    private suspend fun runSync() {
        val uid = account?.uid ?: return
        syncBusy = true
        try {
            val result = syncManager.sync(
                uid, dao, healthSyncConsent, healthSyncConsentExplicit,
                uiPrefs.getLong("profile_updated_at_${uid}", 0L),
            )
            syncMessage = null
            lastSyncAt = System.currentTimeMillis()
            retryJob?.cancel()
            retryDelayMs = RETRY_MIN_MS
            if (!healthSyncConsentExplicit) {
                healthSyncConsent = result.healthConsent
                uiPrefs.edit().putBoolean("health_sync_consent_${uid}", result.healthConsent).apply()
            }
            uiPrefs.edit().putLong("profile_updated_at_${uid}", result.profileUpdatedAt).apply()
            user = dao.getUser()
            result.deletedReminderIds.forEach { ReminderScheduler.cancel(appContext, it) }
            dao.allReminders().forEach { ReminderScheduler.schedule(appContext, it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            syncMessage = "No se pudo sincronizar: ${e.message ?: "comprueba tu conexión"}. Se reintentará sola."
            scheduleRetry()
        } finally {
            syncBusy = false
            if (syncPending) {
                syncPending = false
                syncNow()
            }
        }
    }

    /** Reintento automático con espera creciente (15 s, 30 s, 1 min… hasta 10 min). */
    private fun scheduleRetry() {
        retryJob?.cancel()
        retryJob = viewModelScope.launch {
            delay(retryDelayMs)
            retryDelayMs = (retryDelayMs * 2).coerceAtMost(RETRY_MAX_MS)
            syncNow()
        }
    }

    /** Último entrenamiento recibido desde el reloj (lo guarda WorkoutDataListenerService). */
    fun lastWatchSummary(): String? {
        val p = appContext.getSharedPreferences("wear_sync", Context.MODE_PRIVATE)
        if (p.getLong("last_workout_received", 0L) == 0L) return null
        val type = p.getString("last_workout_type", "Entrenamiento")
        val minutes = p.getLong("last_workout_duration", 0L) / 60
        return "Último: $type · $minutes min"
    }
}
