package com.marrdev.gymcoachai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** Proveedores BYOK. Todas las claves se usan únicamente desde este dispositivo. */
enum class LocalAiProvider(
    val id: String,
    val label: String,
    val defaultModel: String,
    val keyHint: String,
) {
    OPENAI("openai", "OpenAI", "gpt-4o-mini", "sk-…"),
    ANTHROPIC("anthropic", "Claude (Anthropic)", "claude-3-5-haiku-latest", "sk-ant-…"),
    GEMINI("gemini", "Google Gemini", "gemini-2.0-flash", "AIza…"),
    DEEPSEEK("deepseek", "DeepSeek", "deepseek-chat", "sk-…"),
    OPENROUTER("openrouter", "OpenRouter", "openai/gpt-4o-mini", "sk-or-…"),
    GROQ("groq", "Groq", "llama-3.3-70b-versatile", "gsk_…");

    companion object { fun fromId(id: String) = entries.firstOrNull { it.id == id } ?: OPENAI }
}

class LocalAiClient(private val provider: LocalAiProvider, private val apiKey: String) {
    private val http = OkHttpClient.Builder().connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS).build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    suspend fun chat(model: String, messages: List<Pair<String, String>>): String = withContext(Dispatchers.IO) {
        when (provider) {
            LocalAiProvider.ANTHROPIC -> anthropicChat(model, messages)
            LocalAiProvider.GEMINI -> geminiChat(model, messages)
            else -> compatibleChat(model, messages)
        }
    }

    suspend fun listModels(): List<String> = withContext(Dispatchers.IO) {
        when (provider) {
            LocalAiProvider.GEMINI -> getJson("https://generativelanguage.googleapis.com/v1beta/models?key=${enc(apiKey)}")
                .optJSONArray("models")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }
                    .filter { it.optJSONArray("supportedGenerationMethods")?.toString()?.contains("generateContent") == true }
                    .map { it.optString("name").removePrefix("models/") }.filter(String::isNotBlank) } ?: emptyList()
            LocalAiProvider.ANTHROPIC -> getJson("https://api.anthropic.com/v1/models", anthropicHeaders = true)
                .optJSONArray("data")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("id") } } ?: emptyList()
            else -> {
                val base = baseUrl()
                getJson("$base/models").optJSONArray("data")?.let { a ->
                    (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("id") }
                } ?: emptyList()
            }
        }.filter { it.isNotBlank() }.distinct().sorted()
    }

    private fun compatibleChat(model: String, messages: List<Pair<String, String>>): String {
        val arr = JSONArray()
        messages.forEach { (role, content) -> arr.put(JSONObject().put("role", role).put("content", content)) }
        val body = JSONObject().put("model", model).put("messages", arr)
        val req = Request.Builder().url("${baseUrl()}/chat/completions")
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(jsonType)).build()
        val payload = execute(req)
        return JSONObject(payload).getJSONArray("choices").getJSONObject(0)
            .getJSONObject("message").optString("content", "")
    }

    private fun anthropicChat(model: String, messages: List<Pair<String, String>>): String {
        val system = messages.firstOrNull { it.first == "system" }?.second.orEmpty()
        val arr = JSONArray()
        messages.filter { it.first != "system" }.forEach { (role, content) ->
            arr.put(JSONObject().put("role", if (role == "assistant") "assistant" else "user").put("content", content))
        }
        val body = JSONObject().put("model", model).put("max_tokens", 1800).put("messages", arr)
        if (system.isNotBlank()) body.put("system", system)
        val req = Request.Builder().url("https://api.anthropic.com/v1/messages")
            .header("x-api-key", apiKey).header("anthropic-version", "2023-06-01")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(jsonType)).build()
        val content = JSONObject(execute(req)).optJSONArray("content") ?: JSONArray()
        return (0 until content.length()).mapNotNull { content.optJSONObject(it)?.takeIf { o -> o.optString("type") == "text" }?.optString("text") }
            .joinToString("\n")
    }

    private fun geminiChat(model: String, messages: List<Pair<String, String>>): String {
        val system = messages.firstOrNull { it.first == "system" }?.second
        val contents = JSONArray()
        messages.filter { it.first != "system" }.forEach { (role, content) ->
            contents.put(JSONObject().put("role", if (role == "assistant") "model" else "user")
                .put("parts", JSONArray().put(JSONObject().put("text", content))))
        }
        val body = JSONObject().put("contents", contents)
        if (!system.isNullOrBlank()) body.put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
        val url = "https://generativelanguage.googleapis.com/v1beta/models/${enc(model)}:generateContent?key=${enc(apiKey)}"
        val req = Request.Builder().url(url).header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(jsonType)).build()
        val candidates = JSONObject(execute(req)).optJSONArray("candidates") ?: JSONArray()
        val parts = candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()
        return (0 until parts.length()).mapNotNull { parts.optJSONObject(it)?.optString("text") }.joinToString("\n")
    }

    private fun baseUrl(): String = when (provider) {
        LocalAiProvider.OPENAI -> "https://api.openai.com/v1"
        LocalAiProvider.DEEPSEEK -> "https://api.deepseek.com"
        LocalAiProvider.OPENROUTER -> "https://openrouter.ai/api/v1"
        LocalAiProvider.GROQ -> "https://api.groq.com/openai/v1"
        else -> error("Proveedor no compatible con API OpenAI.")
    }

    private fun getJson(url: String, anthropicHeaders: Boolean = false): JSONObject {
        val b = Request.Builder().url(url).get()
        if (anthropicHeaders) b.header("x-api-key", apiKey).header("anthropic-version", "2023-06-01")
        else if (!url.contains("?key=")) b.header("Authorization", "Bearer $apiKey")
        return JSONObject(execute(b.build()))
    }

    private fun execute(request: Request): String = http.newCall(request).execute().use { response ->
        val body = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
            val detail = runCatching { JSONObject(body).optJSONObject("error")?.optString("message")
                ?: JSONObject(body).optString("message") }.getOrNull().orEmpty()
            throw ApiException(response.code, detail.ifBlank { "${provider.label} respondió HTTP ${response.code}." })
        }
        body
    }

    private fun enc(value: String) = URLEncoder.encode(value, Charsets.UTF_8.name())
}
