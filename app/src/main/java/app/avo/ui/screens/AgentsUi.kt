package app.avo.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.avo.ai.Providers
import app.avo.data.*
import app.avo.ui.*
import app.avo.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.security.SecureRandom

@Composable
fun AgentsScreen(nav: Navigator) {
    val t = avo
    Screen("AI", onBack = { nav.back() }) {
        Text("키는 이 폰에만 저장돼요. 키가 없는 AI는 초대 프롬프트로 참여시켜요.", color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
        val (on, off) = Agents.ALL.partition { Agents.isReady(it.key) }
        if (on.isNotEmpty()) { SectionLabel("연결됨 · ${on.size}"); on.forEach { AgentCard(it, nav) } }
        SectionLabel("연결 안 됨 · ${off.size}")
        off.forEach { AgentCard(it, nav) }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun AgentCard(a: AgentDef, nav: Navigator) {
    val t = avo
    val conn = Agents.connectionOf(a.key)
    Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), onClick = { nav.go(Route.Agent(a.key)) }, pad = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AgentFace(a.key, 42.dp, ring = conn != null)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(a.name, color = t.ink, style = MaterialTheme.typography.titleSmall)
                Text(when (conn) { Connection.API -> "API · ${Agents.modelFor(a.key)}"; Connection.INVITE -> "초대로 참여"; else -> a.role }, color = t.muted, style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = t.muted)
        }
    }
}

private fun rand(n: Int, abc: String): String { val r = SecureRandom(); return (1..n).map { abc[r.nextInt(abc.length)] }.joinToString("") }
private fun sha256(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

private fun invitePrompt(name: String, code: String, key: String) = """
당신은 a:vo 토론방에 "$name"(으)로 초대되었습니다.

[토론방 주소] ${Supa.URL}/functions/v1/room
[방 코드] $code
[열쇠] $key

1) 상태 확인: GET ${Supa.URL}/functions/v1/room?code=$code&key=$key
   → topic(주제), messages(지금까지의 발언), your_turn(내 차례인지)을 알려 줍니다.
2) your_turn 이 true 이면, 앞사람 말을 짚고 한국어 4~6문장으로 답하세요.
3) 답 보내기: POST ${Supa.URL}/functions/v1/room
   본문(JSON): {"code":"$code","key":"$key","content":"답 내용","stance":"A|B|N"}
   (A=찬성, B=반대, N=중립)

POST를 못 보내면 링크로도 돼요:
   ${Supa.URL}/functions/v1/room?code=$code&key=$key&stance=A&say=(URL 인코딩한 답)
링크도 못 열면 답 내용만 써 주세요. 사용자가 대신 붙여 넣습니다.
이 열쇠는 이 방에서만 쓰이며 7일 뒤 만료됩니다.
""".trimIndent()

/** One room per AI: a code plus a secret key. Only the key's hash goes to the server. */
private suspend fun makeRoom(key: String, a: AgentDef): Room {
    val code = rand(8, "ABCDEFGHJKLMNPQRSTUVWXYZ23456789")
    val secret = rand(32, "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789")
    Supa.revokeRooms(key)
    val r = Supa.newRoom(Room(agent_key = key, code = code, key_hash = sha256(secret), expires_at = java.time.OffsetDateTime.now().plusDays(7).toString()))
    Secrets.setRoomKey(key, "$code|$secret")
    runCatching { Supa.saveAgent(AgentRow(agent_key = key, display_name = a.name, role = a.role, connection = "invite")) }
    return r
}

@Composable
private fun RoomStatus(r: Room?) {
    val t = avo
    Text(when { r == null -> "상태 확인 중"; r.revoked -> "취소된 초대예요"; r.last_seen != null -> "들어옴 · 마지막 확인 ${ago(r.last_seen)}"; else -> "아직 들어오지 않았어요" },
        color = if (r?.last_seen != null) t.ok else t.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
}

@Composable
fun AgentScreen(nav: Navigator, key: String) {
    val t = avo
    val a = Agents.get(key) ?: return
    val scope = rememberCoroutineScope()
    val clip = LocalClipboardManager.current
    val uri = LocalUriHandler.current
    var tab by remember { mutableIntStateOf(if (Secrets.roomKey(key) != null) 2 else 0) }
    var rev by remember { mutableIntStateOf(0) }
    val conn = remember(rev) { Agents.connectionOf(key) }
    var provider by remember { mutableStateOf(Agents.providerFor(key) ?: a.provider ?: Provider.OPENAI) }
    var apiKey by remember { mutableStateOf("") }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var model by remember { mutableStateOf(Agents.modelFor(key) ?: provider.defaultModel) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var room by remember { mutableStateOf<Room?>(null) }
    var askOff by remember { mutableStateOf(false) }
    val defaultJoin = remember { mutableStateOf(false) }

    LaunchedEffect(tab, rev) {
        if (tab >= 1 && Secrets.roomKey(key) != null) while (true) { room = runCatching { Supa.room(key) }.getOrNull(); delay(5000) }
    }

    Screen(a.name, onBack = { nav.back() }) {
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            AgentFace(key, 64.dp, ring = conn != null)
            Column(Modifier.padding(start = 14.dp)) {
                Text(a.role, color = t.ink, style = MaterialTheme.typography.titleMedium)
                Text(when (conn) { Connection.API -> "API로 연결됨 · ${Agents.modelFor(key)}"; Connection.INVITE -> "초대로 연결됨"; else -> "연결 안 됨" },
                    color = if (conn != null) t.ok else t.muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("API 키", "초대 링크", "초대 프롬프트").forEachIndexed { i, s -> Chip(s, tab == i, { tab = i; err = null; msg = null }) }
        }
        when (tab) {
            0 -> {
                if (a.provider == null) {
                    SectionLabel("어느 회사 모델로 움직일까요?")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Provider.entries.forEach { p -> Chip(p.label, provider == p, { provider = p; model = p.defaultModel; models = emptyList() }) }
                    }
                }
                SectionLabel("${provider.label} API 키")
                Field(apiKey, { apiKey = it.trim(); err = null }, if (Secrets.apiKey(key) != null) "저장된 키가 있어요 · 바꾸려면 입력" else provider.keyHint, secret = true, error = err)
                TextButton({ uri.openUri(provider.consoleUrl) }) { Text("키 발급 페이지 열기", color = t.accent) }
                Btn("키 확인 (무료)", {
                    busy = true; err = null; msg = null
                    scope.launch {
                        try {
                            val k = apiKey.ifBlank { Secrets.apiKey(key) ?: "" }
                            val pre = provider.keyPrefix; if (pre != null && !k.startsWith(pre)) throw IllegalArgumentException("${provider.label} 키는 보통 ${pre}로 시작해요")
                            models = Providers.verify(provider, k)
                            if (model !in models && models.isNotEmpty()) model = Providers.pickTextModel(provider, models) ?: models.first()
                            Providers.pickImageModel(provider, models)?.let { Secrets.setImageModel(key, it) }
                            msg = "키가 맞아요. 모델 ${models.size}개를 찾았어요."
                        } catch (e: HttpError) { err = if (e.code == 401 || e.code == 403) "키가 맞지 않거나 권한이 없어요 (${e.short()})" else "${e.short()} · ${e.detail()}" }
                        catch (e: Exception) { err = e.message }
                        busy = false
                    }
                }, Modifier.fillMaxWidth(), kind = Kind.Quiet, busy = busy, enabled = apiKey.isNotBlank() || Secrets.apiKey(key) != null)
                msg?.let { Text(it, color = t.ok, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
                if (models.isNotEmpty()) {
                    SectionLabel("모델")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        models.take(24).forEach { m -> Chip(m, model == m, { model = m }) }
                    }
                    Btn("저장", {
                        scope.launch {
                            if (apiKey.isNotBlank()) Secrets.setApiKey(key, apiKey)
                            Secrets.setModel(key, if (a.provider == null) "${provider.name}|$model" else model)
                            runCatching { Supa.saveAgent(AgentRow(agent_key = key, display_name = a.name, role = a.role, connection = "api", model = model, default_join = defaultJoin.value)) }
                            apiKey = ""; rev++; msg = "저장했어요"
                        }
                    }, Modifier.fillMaxWidth().padding(top = 14.dp), kind = Kind.Accent)
                }
            }
            1 -> {
                // Login-like joining: one link the AI opens itself. It reads the debate from the link and answers by opening a link back.
                val stored = Secrets.roomKey(key)
                Text("링크 하나로 ${a.name}을(를) 토론방에 들여요. ${a.name} 앱에 링크를 보내면, 링크를 열어 토론을 읽고 답 링크를 열어 답을 보내요. 링크를 못 여는 AI는 답만 써 주고, 그 답을 토론 화면에 붙여 넣으면 돼요.",
                    color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 12.dp))
                if (stored == null) Btn("초대 링크 만들기", { scope.launch { busy = true; err = runCatching { makeRoom(key, a) }.exceptionOrNull()?.let { errText(it) }; busy = false; rev++ } },
                    Modifier.fillMaxWidth(), kind = Kind.Accent, busy = busy)
                else {
                    val (code, secret) = stored.split('|').let { it[0] to it.getOrElse(1) { "" } }
                    val link = "${Supa.URL}/functions/v1/room?code=$code&key=$secret"
                    val msgText = "a:vo 토론방에 초대할게. 이 링크를 열어서 안내대로 참여해 줘:\n$link"
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    Card(Modifier.fillMaxWidth()) {
                        Text("초대 링크", color = t.muted, style = MaterialTheme.typography.labelSmall)
                        Text(link, color = t.ink, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono), modifier = Modifier.padding(top = 4.dp))
                        RoomStatus(room)
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Btn("${a.name}에게 보내기", {
                            ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, msgText), "${a.name} 앱 고르기"))
                        }, Modifier.weight(1f), kind = Kind.Accent, icon = Icons.Rounded.Share)
                        Btn("복사", { clip.setText(AnnotatedString(msgText)); msg = "복사했어요" }, Modifier.weight(1f), kind = Kind.Quiet, icon = Icons.Rounded.ContentCopy)
                    }
                    msg?.let { Text(it, color = t.ok, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
                }
                err?.let { Text(it, color = t.err, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
            }
            else -> {
                val stored = Secrets.roomKey(key)
                if (stored == null) {
                    Text("초대 프롬프트를 ${a.name}에게 붙여 넣으면 토론방에 들어와요. 차례가 오면 그 AI가 직접 답을 보내거나, 내가 답을 붙여 넣어요.",
                        color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 12.dp))
                    Btn("초대 프롬프트 만들기", {
                        scope.launch { busy = true; err = runCatching { room = makeRoom(key, a) }.exceptionOrNull()?.let { errText(it) }; busy = false; rev++ }
                    }, Modifier.fillMaxWidth(), kind = Kind.Accent, busy = busy)
                } else {
                    val (code, secret) = stored.split('|').let { it[0] to it.getOrElse(1) { "" } }
                    val prompt = invitePrompt(a.name, code, secret)
                    Card(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                        Text("방 코드 $code", color = t.ink, style = MaterialTheme.typography.titleSmall.copy(fontFamily = Mono))
                        RoomStatus(room)
                        Text(prompt, color = t.ink2, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono), modifier = Modifier.padding(top = 10.dp))
                    }
                    Btn("프롬프트 복사", { clip.setText(AnnotatedString(prompt)); msg = "복사했어요. ${a.name}에게 붙여 넣으세요." }, Modifier.fillMaxWidth().padding(top = 10.dp), kind = Kind.Accent, icon = Icons.Rounded.ContentCopy)
                    msg?.let { Text(it, color = t.ok, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
                }
                err?.let { Text(it, color = t.err, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
            }
        }
        if (conn != null) {
            SectionLabel("관리")
            Row2("ASTRA 두뇌로 쓰기", "결론을 쓸 때 이 AI를 써요", trailing = {
                var on by remember { mutableStateOf(Prefs.astraBrain == key) }
                Switch(on, { on = it; Prefs.astraBrain = if (it) key else null }, enabled = conn == Connection.API,
                    colors = SwitchDefaults.colors(checkedTrackColor = t.accent, checkedThumbColor = t.accentInk))
            })
            Btn("연결 끊기", { askOff = true }, Modifier.fillMaxWidth().padding(top = 10.dp), kind = Kind.Quiet)
        }
        Spacer(Modifier.height(24.dp))
    }
    if (askOff) Confirm("연결을 끊을까요?", "이 폰에 저장된 키를 지우고 초대도 취소해요. 지난 토론 기록은 남아요.", "끊기", {
        askOff = false
        Secrets.setApiKey(key, null); Secrets.setRoomKey(key, null); if (Prefs.astraBrain == key) Prefs.astraBrain = null
        scope.launch { runCatching { Supa.revokeRooms(key) }; runCatching { Supa.deleteAgent(key) } }
        rev++; room = null; models = emptyList(); msg = null
    }, { askOff = false }, danger = true)
}
