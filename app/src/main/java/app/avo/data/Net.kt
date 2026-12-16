package app.avo.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** One HTTP failure with the real status and body, so screens can show the actual error. */
class HttpError(val code: Int, val body: String, val where: String) : IOException("HTTP $code $where") {
    fun short(): String = when (code) {
        0 -> "연결 안 됨"
        else -> "HTTP $code"
    }
    fun detail(): String = runCatching {
        val j = Json.parseToJsonElement(body).jsonObject
        (j["error"] as? JsonObject)?.get("message")?.jsonPrimitive?.content
            ?: j["error_description"]?.jsonPrimitive?.content
            ?: j["msg"]?.jsonPrimitive?.content
            ?: j["message"]?.jsonPrimitive?.content
            ?: j["error"]?.jsonPrimitive?.content
    }.getOrNull() ?: body.take(160)
}

object Net {
    val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }
    private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun call(
        method: String, url: String, headers: Map<String, String> = emptyMap(), body: JsonElement? = null,
        timeoutSec: Long? = null,
    ): String = withContext(Dispatchers.IO) {
        val b = Request.Builder().url(url)
        headers.forEach { (k, v) -> b.header(k, v) }
        val rb = body?.toString()?.toRequestBody(JSON_TYPE)
        when (method) {
            "GET" -> b.get()
            "DELETE" -> if (rb != null) b.delete(rb) else b.delete()
            else -> b.method(method, rb ?: "{}".toRequestBody(JSON_TYPE))
        }
        val c = if (timeoutSec != null) client.newBuilder().callTimeout(timeoutSec, TimeUnit.SECONDS).build() else client
        try {
            c.newCall(b.build()).execute().use { r ->
                val text = r.body?.string().orEmpty()
                if (!r.isSuccessful) throw HttpError(r.code, text, url.substringBefore('?').takeLast(60))
                text
            }
        } catch (e: HttpError) {
            throw e
        } catch (e: java.io.InterruptedIOException) {
            throw HttpError(408, "{\"message\":\"${timeoutSec ?: 90}초 안에 응답이 없었어요\"}", "TIMEOUT")
        } catch (e: IOException) {
            throw HttpError(0, "{\"message\":\"${e.message ?: "네트워크 오류"}\"}", "NETWORK")
        }
    }

    fun obj(vararg pairs: Pair<String, Any?>): JsonObject = buildJsonObject { pairs.forEach { (k, v) -> put(k, v.toJson()) } }

    fun Any?.toJson(): JsonElement = when (this) {
        null -> JsonNull
        is JsonElement -> this
        is String -> JsonPrimitive(this)
        is Number -> JsonPrimitive(this)
        is Boolean -> JsonPrimitive(this)
        is List<*> -> JsonArray(this.map { it.toJson() })
        is Map<*, *> -> JsonObject(this.entries.associate { (k, v) -> k.toString() to v.toJson() })
        else -> JsonPrimitive(this.toString())
    }
}

fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
fun JsonObject.int(k: String): Int? = (this[k] as? JsonPrimitive)?.intOrNull
fun JsonObject.bool(k: String): Boolean? = (this[k] as? JsonPrimitive)?.booleanOrNull
