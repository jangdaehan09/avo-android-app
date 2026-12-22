package app.avo.data

import android.content.Context
import app.avo.BuildConfig
import app.avo.data.Net.toJson
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.net.URLEncoder

@Serializable data class Profile(val id: String, val display_name: String? = null, val theme: String = "white", val onboarded: Boolean = false)
@Serializable data class Project(val id: String = "", val user_id: String = "", val name: String, val color: String = "#C98A3A", val goal: String? = null, val archived: Boolean = false, val updated_at: String? = null)
@Serializable data class AgentRow(val id: String = "", val user_id: String = "", val agent_key: String, val display_name: String, val role: String? = null, val description: String? = null, val connection: String, val model: String? = null, val default_join: Boolean = false)
@Serializable data class Conversation(
    val id: String = "", val user_id: String = "", val project_id: String? = null, val kind: String, val title: String, val topic: String? = null,
    val status: String = "running", val rounds: Int = 3, val conclusion_mode: String = "astra", val team: List<String> = emptyList(),
    val conclusion: JsonObject? = null, val favorite: Boolean = false, val created_at: String? = null, val updated_at: String? = null,
)
@Serializable data class Message(
    val id: String = "", val conversation_id: String, val user_id: String = "", val author: String, val round: Int? = null, val stance: String? = null,
    val reply_to: String? = null, val content: String = "", val status: String = "done", val error: JsonObject? = null, val created_at: String? = null,
    val attachments: JsonArray = JsonArray(emptyList()), val task: JsonObject? = null,
)
@Serializable data class Memory(val id: String = "", val user_id: String = "", val project_id: String? = null, val content: String, val source: String? = null, val kind: String = "me", val status: String = "pending", val enabled: Boolean = true)
@Serializable data class Usage(val id: String = "", val user_id: String = "", val conversation_id: String? = null, val agent_key: String, val input_tokens: Int = 0, val output_tokens: Int = 0, val cost_krw: Double = 0.0, val created_at: String? = null)
@Serializable data class Room(val id: String = "", val user_id: String = "", val conversation_id: String? = null, val agent_key: String, val code: String, val key_hash: String, val expires_at: String? = null, val revoked: Boolean = false, val joined_at: String? = null, val last_seen: String? = null)

/** Supabase over plain HTTP: GoTrue for email-code sign in, PostgREST for data. Every request carries the user's token, so RLS applies. */
object Supa {
    val URL = BuildConfig.SUPABASE_URL
    private val KEY = BuildConfig.SUPABASE_KEY
    val signedIn = MutableStateFlow(false)
    private val refreshLock = Mutex()

    fun init(c: Context) { signedIn.value = Secrets.refreshToken != null }
    val uid: String get() = Secrets.userId ?: ""

    // ---------- auth ----------
    /** Sends the sign-in email. Its button opens avo://login on this phone; a 6-digit code also works if the project's email template includes one. */
    suspend fun sendCode(email: String) {
        Net.call("POST", "$URL/auth/v1/otp?redirect_to=${java.net.URLEncoder.encode(REDIRECT, "UTF-8")}", base(), Net.obj("email" to email, "create_user" to true))
        linkError.value = null // a fresh mail replaces the old link's error
    }
    const val REDIRECT = "avo://login"
    val linkError = MutableStateFlow<String?>(null)

    /** The email's sign-in button lands here with the session in the link's #fragment. */
    suspend fun signInFromLink(link: String): Boolean {
        val frag = link.substringAfter('#', "").ifBlank { link.substringAfter('?', "") }
        val q = frag.split('&').mapNotNull { kv -> kv.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to java.net.URLDecoder.decode(it[1], "UTF-8") } }.toMap()
        q["error_description"]?.let { linkError.value = if (it.contains("expired", true)) "로그인 링크가 만료됐어요. 새로 받아 주세요." else it; return false }
        val at = q["access_token"] ?: run { linkError.value = "로그인 링크에 정보가 없어요. 새로 받아 주세요."; return false }
        Secrets.accessToken = at
        Secrets.refreshToken = q["refresh_token"]
        Secrets.expiresAt = System.currentTimeMillis() / 1000 + (q["expires_in"]?.toIntOrNull() ?: 3600)
        // The token itself carries the user id and email, so a flaky network can't leave a half-signed-in state (refresh token saved, no user id)
        val claims = jwtClaims(at)
        val u = if (claims?.str("sub") != null) claims
            else runCatching { Net.json.parseToJsonElement(Net.call("GET", "$URL/auth/v1/user", base() + ("Authorization" to "Bearer $at"))).jsonObject }.getOrNull()
        val id = u?.str("sub") ?: u?.str("id")
        if (id == null) { Secrets.clearSession(); linkError.value = "로그인 정보를 읽지 못했어요. 링크를 다시 열거나 새로 받아 주세요."; return false }
        Secrets.userId = id; Secrets.email = u?.str("email")
        linkError.value = null
        signedIn.value = Secrets.refreshToken != null
        return signedIn.value
    }
    suspend fun verifyCode(email: String, code: String) {
        val r = Net.json.parseToJsonElement(Net.call("POST", "$URL/auth/v1/verify", base(), Net.obj("type" to "email", "email" to email, "token" to code))).jsonObject
        saveSession(r)
    }
    /** Payload of a JWT (no signature check: only used to read our own user id from a token the server just gave us). */
    fun jwtClaims(jwt: String): JsonObject? = runCatching {
        val part = jwt.split('.')[1]
        Net.json.parseToJsonElement(String(java.util.Base64.getUrlDecoder().decode(part.trimEnd('=')), Charsets.UTF_8)).jsonObject
    }.getOrNull()

    private fun saveSession(r: JsonObject) {
        Secrets.accessToken = r.str("access_token")
        Secrets.refreshToken = r.str("refresh_token")
        Secrets.expiresAt = System.currentTimeMillis() / 1000 + (r.int("expires_in") ?: 3600)
        (r["user"] as? JsonObject)?.let { u -> Secrets.userId = u.str("id"); Secrets.email = u.str("email") }
            ?: r.str("access_token")?.let { jwtClaims(it) }?.str("sub")?.let { Secrets.userId = it }
        signedIn.value = Secrets.refreshToken != null
    }
    private suspend fun token(): String = refreshLock.withLock {
        val now = System.currentTimeMillis() / 1000
        if (Secrets.accessToken == null || now > Secrets.expiresAt - 60) {
            val rt = Secrets.refreshToken ?: throw HttpError(401, "{\"message\":\"다시 로그인해 주세요\"}", "auth")
            try {
                val r = Net.json.parseToJsonElement(Net.call("POST", "$URL/auth/v1/token?grant_type=refresh_token", base(), Net.obj("refresh_token" to rt))).jsonObject
                saveSession(r)
            } catch (e: HttpError) {
                if (e.code in 400..499) { Secrets.clearSession(); signedIn.value = false }
                throw e
            }
        }
        Secrets.accessToken!!
    }
    suspend fun signOut() {
        runCatching { Net.call("POST", "$URL/auth/v1/logout", authed()) }
        Secrets.clearSession(); signedIn.value = false
    }
    /** Deletes the account and all rows through the account function, which checks the caller's own token. */
    suspend fun deleteAccount() {
        Net.call("POST", "$URL/functions/v1/account", authed(), Net.obj("action" to "delete"))
        Secrets.clearAll()
        // what the account left on this phone outside the key store: notices, searches, made files, the brain pick
        Prefs.clearInbox(); Prefs.recentSearches = emptyList(); Prefs.astraBrain = null
        runCatching { java.io.File(app.avo.AvoApp.app.filesDir, "work").deleteRecursively() }
        signedIn.value = false
    }

    private fun base() = mapOf("apikey" to KEY, "Content-Type" to "application/json")
    private suspend fun authed() = base() + ("Authorization" to "Bearer ${token()}")

    // ---------- rest ----------
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    suspend fun select(table: String, query: String): JsonArray =
        Net.json.parseToJsonElement(Net.call("GET", "$URL/rest/v1/$table?$query", authed())).jsonArray
    suspend fun insert(table: String, row: JsonObject): JsonObject =
        Net.json.parseToJsonElement(Net.call("POST", "$URL/rest/v1/$table", authed() + ("Prefer" to "return=representation"), row)).jsonArray.first().jsonObject
    suspend fun upsert(table: String, row: JsonObject, onConflict: String): JsonObject =
        Net.json.parseToJsonElement(Net.call("POST", "$URL/rest/v1/$table?on_conflict=$onConflict", authed() + ("Prefer" to "return=representation,resolution=merge-duplicates"), row)).jsonArray.first().jsonObject
    suspend fun update(table: String, filter: String, patch: JsonObject) {
        Net.call("PATCH", "$URL/rest/v1/$table?$filter", authed() + ("Prefer" to "return=minimal"), patch)
    }
    suspend fun delete(table: String, filter: String) { Net.call("DELETE", "$URL/rest/v1/$table?$filter", authed()) }

    inline fun <reified T> JsonArray.decode(): List<T> = map { Net.json.decodeFromJsonElement<T>(it) }
    /** Row to send: server-made fields dropped, empty ids dropped, user_id always the signed-in user. */
    inline fun <reified T> T.encode(): JsonObject {
        val m = Net.json.encodeToJsonElement(this).jsonObject.filterKeys { it != "created_at" && it != "updated_at" }.toMutableMap()
        if ((m["id"] as? JsonPrimitive)?.content.isNullOrEmpty()) m.remove("id")
        if ("user_id" in m) m["user_id"] = JsonPrimitive(uid)
        return JsonObject(m)
    }

    // ---------- settings sync ----------
    suspend fun pullSettings() {
        val row = select("profiles", "id=eq.$uid&select=settings").firstOrNull() as? JsonObject ?: return
        (row["settings"] as? JsonObject)?.takeIf { it.isNotEmpty() }?.let { Prefs.restore(it) }
    }
    suspend fun pushSettings() = saveProfile(mapOf("theme" to Prefs.theme.value, "settings" to Prefs.snapshot(), "onboarded" to true))

    // ---------- typed helpers ----------
    suspend fun profile(): Profile? = select("profiles", "id=eq.$uid&select=*").decode<Profile>().firstOrNull()
    suspend fun saveProfile(patch: Map<String, Any?>) = update("profiles", "id=eq.$uid", JsonObject(patch.mapValues { it.value.toJson() }))

    suspend fun conversations(kind: String? = null, projectId: String? = null, q: String? = null, limit: Int = 100): List<Conversation> {
        val f = buildList {
            add("select=*"); add("order=updated_at.desc"); add("limit=$limit")
            kind?.let { add("kind=eq.$it") }; projectId?.let { add("project_id=eq.$it") }
            q?.takeIf { it.isNotBlank() }?.let {
                // quoted, so a comma or bracket in the search words does not break the filter list
                val v = enc("\"*" + it.replace("\\", "\\\\").replace("\"", "\\\"") + "*\"")
                add("or=(title.ilike.$v,topic.ilike.$v)")
            }
        }
        return select("conversations", f.joinToString("&")).decode()
    }
    suspend fun conversation(id: String) = select("conversations", "id=eq.$id&select=*").decode<Conversation>().firstOrNull()
    suspend fun newConversation(c: Conversation): Conversation = Net.json.decodeFromJsonElement(insert("conversations", c.encode()))
    suspend fun patchConversation(id: String, patch: Map<String, Any?>) = update("conversations", "id=eq.$id", JsonObject(patch.mapValues { it.value.toJson() }))
    suspend fun deleteConversation(id: String) = delete("conversations", "id=eq.$id")

    suspend fun messages(convId: String) = select("messages", "conversation_id=eq.$convId&select=*&order=created_at.asc").decode<Message>()
    suspend fun addMessage(m: Message): Message = Net.json.decodeFromJsonElement(insert("messages", m.encode()))
    suspend fun message(id: String) = select("messages", "id=eq.$id&select=*").decode<Message>().firstOrNull()
    suspend fun patchMessage(id: String, patch: Map<String, Any?>) = update("messages", "id=eq.$id", JsonObject(patch.mapValues { it.value.toJson() }))
    suspend fun deleteMessage(id: String) = delete("messages", "id=eq.$id")
    suspend fun searchMessages(q: String) = select("messages", "select=*&content=ilike.*${enc(q)}*&order=created_at.desc&limit=30").decode<Message>()

    suspend fun projects() = select("projects", "select=*&archived=eq.false&order=updated_at.desc").decode<Project>()
    suspend fun newProject(p: Project): Project = Net.json.decodeFromJsonElement(insert("projects", p.encode()))
    suspend fun patchProject(id: String, patch: Map<String, Any?>) = update("projects", "id=eq.$id", JsonObject(patch.mapValues { it.value.toJson() }))
    suspend fun deleteProject(id: String) = delete("projects", "id=eq.$id")

    suspend fun memories() = select("memories", "select=*&order=created_at.desc").decode<Memory>()
    suspend fun addMemory(m: Memory): Memory = Net.json.decodeFromJsonElement(insert("memories", m.encode()))
    suspend fun patchMemory(id: String, patch: Map<String, Any?>) = update("memories", "id=eq.$id", JsonObject(patch.mapValues { it.value.toJson() }))
    suspend fun deleteMemory(id: String) = delete("memories", "id=eq.$id")
    suspend fun deleteAllMemories() = delete("memories", "user_id=eq.$uid")

    suspend fun agents() = select("agents", "select=*&order=created_at.asc").decode<AgentRow>()
    suspend fun saveAgent(a: AgentRow): AgentRow = Net.json.decodeFromJsonElement(upsert("agents", a.encode(), "user_id,agent_key"))
    suspend fun deleteAgent(key: String) = delete("agents", "agent_key=eq.$key")

    suspend fun logUsage(u: Usage) { runCatching { insert("usage_log", u.encode()) } }
    suspend fun usageThisMonth(): List<Usage> {
        val c = java.util.Calendar.getInstance(); c.set(java.util.Calendar.DAY_OF_MONTH, 1)
        val since = String.format("%04d-%02d-01", c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1)
        return select("usage_log", "select=*&created_at=gte.$since").decode()
    }

    suspend fun newRoom(r: Room): Room = Net.json.decodeFromJsonElement(insert("rooms", r.encode()))
    suspend fun room(agent: String) = select("rooms", "agent_key=eq.$agent&revoked=eq.false&select=*&order=created_at.desc&limit=1").decode<Room>().firstOrNull()
    suspend fun patchRoom(id: String, patch: Map<String, Any?>) = update("rooms", "id=eq.$id", JsonObject(patch.mapValues { it.value.toJson() }))
    suspend fun revokeRooms(agent: String) = update("rooms", "agent_key=eq.$agent", Net.obj("revoked" to true))
}
