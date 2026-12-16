package app.avo.ai

import app.avo.data.*
import kotlinx.serialization.json.*

data class Turn(val role: String, val text: String)   // role: system | user | assistant
data class Reply(val text: String, val inTok: Int, val outTok: Int)

/** Direct calls to each company with the user's own key. Nothing goes through a:vo's server. */
object Providers {
    suspend fun chat(p: Provider, key: String, model: String, turns: List<Turn>, maxTokens: Int = 700, timeoutSec: Long = 60): Reply {
        val sys = turns.filter { it.role == "system" }.joinToString("\n\n") { it.text }
        val conv = turns.filter { it.role != "system" }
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
                val body = buildJsonObject { put("model", model); put("max_tokens", maxTokens); if (sys.isNotBlank()) put("system", sys); put("messages", msgs) }
                val r = Net.json.parseToJsonElement(Net.call("POST", "https://api.anthropic.com/v1/messages",
                    mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01"), body, timeoutSec)).jsonObject
                val text = r["content"]!!.jsonArray.mapNotNull { (it as? JsonObject)?.str("text") }.joinToString("")
                val u = r["usage"] as? JsonObject
                Reply(text.trim(), u?.int("input_tokens") ?: 0, u?.int("output_tokens") ?: 0)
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
                }
                val r = Net.json.parseToJsonElement(Net.call("POST",
                    "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent", mapOf("x-goog-api-key" to key), body, timeoutSec)).jsonObject
                val cand = r["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                val text = cand?.get("content")?.jsonObject?.get("parts")?.jsonArray?.mapNotNull { (it as? JsonObject)?.str("text") }?.joinToString("").orEmpty()
                if (text.isBlank()) throw HttpError(200, "{\"message\":\"Gemini가 빈 답을 보냈어요 (${cand?.str("finishReason") ?: "이유 없음"})\"}", "gemini")
                val u = r["usageMetadata"] as? JsonObject
                Reply(text.trim(), u?.int("promptTokenCount") ?: 0, u?.int("candidatesTokenCount") ?: 0)
            }
        }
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

    /** Estimated won for a reply, used for the cost note and the monthly cap. Prices are rough list prices in USD per 1M tokens. */
    fun costKrw(p: Provider, inTok: Int, outTok: Int): Double = (inTok * p.inPer1M + outTok * p.outPer1M) / 1_000_000.0 * 1400.0
}
