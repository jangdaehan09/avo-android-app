package app.avo.ai

import app.avo.data.*
import kotlinx.serialization.json.*

data class Turn(val role: String, val text: String)   // role: system | user | assistant
data class Reply(val text: String, val inTok: Int, val outTok: Int, val sources: List<Pair<String, String>> = emptyList())

/** Direct calls to each company with the user's own key. Nothing goes through a:vo's server. */
object Providers {
    /** Which companies can search the web while answering. */
    fun canSearch(p: Provider?) = p == Provider.GEMINI || p == Provider.ANTHROPIC || p == Provider.OPENAI

    suspend fun chat(p: Provider, key: String, model: String, turns: List<Turn>, maxTokens: Int = 700, timeoutSec: Long = 60, search: Boolean = false): Reply {
        val sys = turns.filter { it.role == "system" }.joinToString("\n\n") { it.text }
        val conv = turns.filter { it.role != "system" }
        if (search && p == Provider.OPENAI) return openaiSearch(key, model, sys, conv, maxTokens, timeoutSec)
        return when (p) {
            Provider.OPENAI, Provider.XAI, Provider.DEEPSEEK -> {
                val base = when (p) { Provider.OPENAI -> "https://api.openai.com/v1"; Provider.XAI -> "https://api.x.ai/v1"; else -> "https://api.deepseek.com/v1" }
                val msgs = buildJsonArray {
                    if (sys.isNotBlank()) add(buildJsonObject { put("role", "system"); put("content", sys) })
                    conv.forEach { t -> add(buildJsonObject { put("role", t.role); put("content", t.text) }) }
                }
                val body = buildJsonObject { put("model", model); put("messages", msgs); put("max_tokens", maxTokens) }
                val r = Net.json.parseToJsonElement(Net.call("POST", "$base/chat/completions", mapOf("Authorization" to "Bearer $key"), body, timeoutSec)).jsonObject
                val text = r["choices"]!!.jsonArray[0].jsonObject["message"]!!.jsonObject.str("content").orEmpty()
                val u = r["usage"] as? JsonObject
                Reply(text.trim(), u?.int("prompt_tokens") ?: 0, u?.int("completion_tokens") ?: 0)
            }
            Provider.ANTHROPIC -> {
                val msgs = buildJsonArray { merge(conv).forEach { t -> add(buildJsonObject { put("role", t.role); put("content", t.text) }) } }
                val body = buildJsonObject {
                    put("model", model); put("max_tokens", maxTokens); if (sys.isNotBlank()) put("system", sys); put("messages", msgs)
                    if (search) put("tools", buildJsonArray { add(buildJsonObject { put("type", "web_search_20250305"); put("name", "web_search"); put("max_uses", 3) }) })
                }
                val r = Net.json.parseToJsonElement(Net.call("POST", "https://api.anthropic.com/v1/messages",
                    mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01"), body, timeoutSec)).jsonObject
                val blocks = r["content"]!!.jsonArray.mapNotNull { it as? JsonObject }
                val text = blocks.filter { it.str("type") == "text" }.mapNotNull { it.str("text") }.joinToString("")
                val src = blocks.flatMap { b -> (b["citations"] as? JsonArray).orEmpty().mapNotNull { c -> (c as? JsonObject)?.let { o -> o.str("url")?.let { u -> (o.str("title") ?: u) to u } } } } +
                    blocks.filter { it.str("type") == "web_search_tool_result" }.flatMap { b -> (b["content"] as? JsonArray).orEmpty().mapNotNull { c -> (c as? JsonObject)?.let { o -> o.str("url")?.let { u -> (o.str("title") ?: u) to u } } } }
                val u = r["usage"] as? JsonObject
                Reply(text.trim(), u?.int("input_tokens") ?: 0, u?.int("output_tokens") ?: 0, src.distinctBy { it.second }.take(8))
            }
            Provider.GEMINI -> {
                val contents = buildJsonArray {
                    merge(conv).forEach { t -> add(buildJsonObject {
                        put("role", if (t.role == "assistant") "model" else "user")
                        put("parts", buildJsonArray { add(buildJsonObject { put("text", t.text) }) })
                    }) }
                }
                val body = buildJsonObject {
                    if (sys.isNotBlank()) put("systemInstruction", buildJsonObject { put("parts", buildJsonArray { add(buildJsonObject { put("text", sys) }) }) })
                    put("contents", contents)
                    put("generationConfig", buildJsonObject { put("maxOutputTokens", maxTokens) })
                    if (search) put("tools", buildJsonArray { add(buildJsonObject { put("google_search", buildJsonObject {}) }) })
                }
                val r = Net.json.parseToJsonElement(Net.call("POST",
                    "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent", mapOf("x-goog-api-key" to key), body, timeoutSec)).jsonObject
                val cand = r["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                val text = cand?.get("content")?.jsonObject?.get("parts")?.jsonArray?.mapNotNull { (it as? JsonObject)?.str("text") }?.joinToString("").orEmpty()
                if (text.isBlank()) throw HttpError(200, "{\"message\":\"Gemini가 빈 답을 보냈어요 (${cand?.str("finishReason") ?: "이유 없음"})\"}", "gemini")
                val u = r["usageMetadata"] as? JsonObject
                val src = ((cand?.get("groundingMetadata") as? JsonObject)?.get("groundingChunks") as? JsonArray).orEmpty().mapNotNull { c ->
                    ((c as? JsonObject)?.get("web") as? JsonObject)?.let { w -> w.str("uri")?.let { (w.str("title") ?: it) to it } } }
                Reply(text.trim(), u?.int("promptTokenCount") ?: 0, u?.int("candidatesTokenCount") ?: 0, src.distinctBy { it.second }.take(8))
            }
        }
    }

    /** OpenAI searches only through its Responses API. */
    private suspend fun openaiSearch(key: String, model: String, sys: String, conv: List<Turn>, maxTokens: Int, timeoutSec: Long): Reply {
        val body = buildJsonObject {
            put("model", model); if (sys.isNotBlank()) put("instructions", sys); put("max_output_tokens", maxTokens)
            put("input", buildJsonArray { conv.forEach { t -> add(buildJsonObject { put("role", if (t.role == "assistant") "assistant" else "user"); put("content", t.text) }) } })
            put("tools", buildJsonArray { add(buildJsonObject { put("type", "web_search") }) })
        }
        val r = Net.json.parseToJsonElement(Net.call("POST", "https://api.openai.com/v1/responses", mapOf("Authorization" to "Bearer $key"), body, timeoutSec)).jsonObject
        val parts = (r["output"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.filter { it.str("type") == "message" }
            .flatMap { (it["content"] as? JsonArray).orEmpty().mapNotNull { c -> c as? JsonObject } }.filter { it.str("type") == "output_text" }
        val text = parts.mapNotNull { it.str("text") }.joinToString("")
        val src = parts.flatMap { (it["annotations"] as? JsonArray).orEmpty().mapNotNull { a -> (a as? JsonObject)?.let { o -> o.str("url")?.let { u -> (o.str("title") ?: u) to u } } } }
        val u = r["usage"] as? JsonObject
        return Reply(text.trim(), u?.int("input_tokens") ?: 0, u?.int("output_tokens") ?: 0, src.distinctBy { it.second }.take(8))
    }

    /** Anthropic and Gemini need alternating user/assistant turns starting with user. */
    private fun merge(t: List<Turn>): List<Turn> {
        val out = mutableListOf<Turn>()
        for (x in t) {
            val role = if (x.role == "assistant") "assistant" else "user"
            if (out.isNotEmpty() && out.last().role == role) out[out.lastIndex] = Turn(role, out.last().text + "\n\n" + x.text)
            else out += Turn(role, x.text)
        }
        if (out.firstOrNull()?.role != "user") out.add(0, Turn("user", "(대화 시작)"))
        return out
    }

    /** Key check: lists models, which is free on every provider. Returns model ids. */
    suspend fun verify(p: Provider, key: String): List<String> {
        val (url, h) = when (p) {
            Provider.OPENAI -> "https://api.openai.com/v1/models" to mapOf("Authorization" to "Bearer $key")
            Provider.XAI -> "https://api.x.ai/v1/models" to mapOf("Authorization" to "Bearer $key")
            Provider.DEEPSEEK -> "https://api.deepseek.com/models" to mapOf("Authorization" to "Bearer $key")
            Provider.ANTHROPIC -> "https://api.anthropic.com/v1/models" to mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01")
            Provider.GEMINI -> "https://generativelanguage.googleapis.com/v1beta/models" to mapOf("x-goog-api-key" to key)
        }
        val r = Net.json.parseToJsonElement(Net.call("GET", url, h, timeoutSec = 20)).jsonObject
        val arr = (r["data"] ?: r["models"])?.jsonArray ?: JsonArray(emptyList())
        return arr.mapNotNull { (it as? JsonObject)?.let { o -> o.str("id") ?: o.str("name")?.removePrefix("models/") } }
            .filter { p != Provider.GEMINI || it.startsWith("gemini") }
            .filter { p != Provider.OPENAI || (it.startsWith("gpt") || it.startsWith("o")) && !it.contains("audio") && !it.contains("realtime") && !it.contains("tts") && !it.contains("transcribe") && !it.contains("image") }
            .sorted()
    }

    /** A sensible everyday text model from the account's own list, so we never hardcode a model that has been retired. */
    fun pickTextModel(p: Provider, models: List<String>): String? {
        fun ver(m: String) = Regex("\\d+(\\.\\d+)?").findAll(m).map { it.value.toDouble() }.firstOrNull() ?: 0.0
        val bad = listOf("image", "audio", "realtime", "tts", "transcribe", "embedding", "vision", "search", "moderation", "instruct", "preview", "exp", "lite", "guard", "nano-banana")
        val pool = models.filter { m -> bad.none { m.contains(it) } }
        val fam = when (p) {
            Provider.OPENAI -> pool.filter { it.startsWith("gpt-") }
            Provider.ANTHROPIC -> pool.filter { it.startsWith("claude") }
            Provider.GEMINI -> pool.filter { it.startsWith("gemini") }
            Provider.XAI -> pool.filter { it.startsWith("grok") }
            Provider.DEEPSEEK -> pool.filter { it.contains("chat") }.ifEmpty { pool }
        }.ifEmpty { pool }
        val light = when (p) { Provider.OPENAI -> "mini"; Provider.ANTHROPIC -> "sonnet"; Provider.GEMINI -> "flash"; Provider.XAI -> "mini"; Provider.DEEPSEEK -> "chat" }
        return (fam.filter { it.contains(light) }.ifEmpty { fam }).sortedWith(compareByDescending<String> { ver(it) }.thenBy { it.length }).firstOrNull()
    }

    /** Image models this provider offers on the user's account, best first. */
    fun pickImageModel(p: Provider, models: List<String>): String? = when (p) {
        Provider.GEMINI -> (models.filter { it.contains("nano-banana") } + models.filter { it.contains("flash") && it.contains("image") } + models.filter { it.contains("image") && !it.contains("imagen") })
            .firstOrNull()
        Provider.OPENAI -> models.filter { it.startsWith("gpt-image") }.sortedDescending().firstOrNull() ?: models.firstOrNull { it.startsWith("dall-e-3") }
        Provider.XAI -> models.firstOrNull { it.contains("image") }
        else -> null
    }

    /** Makes one image. Returns PNG/JPEG bytes and the mime type. */
    suspend fun image(p: Provider, key: String, model: String, prompt: String): Pair<ByteArray, String> {
        return when (p) {
            Provider.GEMINI -> {
                val body = buildJsonObject {
                    put("contents", buildJsonArray { add(buildJsonObject { put("role", "user"); put("parts", buildJsonArray { add(buildJsonObject { put("text", prompt) }) }) }) })
                    put("generationConfig", buildJsonObject { put("responseModalities", buildJsonArray { add("TEXT"); add("IMAGE") }) })
                }
                val r = Net.json.parseToJsonElement(Net.call("POST", "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent",
                    mapOf("x-goog-api-key" to key), body, 120)).jsonObject
                val parts = r["candidates"]?.jsonArray?.firstOrNull()?.jsonObject?.get("content")?.jsonObject?.get("parts")?.jsonArray ?: JsonArray(emptyList())
                val img = parts.mapNotNull { (it as? JsonObject)?.let { o -> (o["inlineData"] ?: o["inline_data"]) as? JsonObject } }.firstOrNull()
                    ?: throw HttpError(200, "{\"message\":\"이미지가 오지 않았어요: ${parts.mapNotNull { (it as? JsonObject)?.str("text") }.joinToString(" ").take(160).replace("\"", "'")}\"}", "gemini-image")
                android.util.Base64.decode(img.str("data"), android.util.Base64.DEFAULT) to (img.str("mimeType") ?: img.str("mime_type") ?: "image/png")
            }
            Provider.OPENAI, Provider.XAI -> {
                val base = if (p == Provider.OPENAI) "https://api.openai.com/v1" else "https://api.x.ai/v1"
                val body = buildJsonObject {
                    put("model", model); put("prompt", prompt); put("n", 1)
                    if (model.startsWith("dall-e") || p == Provider.XAI) put("response_format", "b64_json")
                    if (p == Provider.OPENAI) put("size", "1024x1024")
                }
                val r = Net.json.parseToJsonElement(Net.call("POST", "$base/images/generations", mapOf("Authorization" to "Bearer $key"), body, 180)).jsonObject
                val b64 = r["data"]!!.jsonArray[0].jsonObject.str("b64_json") ?: throw HttpError(200, "{\"message\":\"이미지 데이터가 비어 있어요\"}", "image")
                android.util.Base64.decode(b64, android.util.Base64.DEFAULT) to "image/png"
            }
            else -> throw HttpError(400, "{\"message\":\"${p.label}는 이미지를 만들 수 없어요\"}", "image")
        }
    }

    /** Estimated won for a reply, used for the cost note and the monthly cap. Prices are rough list prices in USD per 1M tokens. */
    fun costKrw(p: Provider, inTok: Int, outTok: Int): Double = (inTok * p.inPer1M + outTok * p.outPer1M) / 1_000_000.0 * 1400.0
}
