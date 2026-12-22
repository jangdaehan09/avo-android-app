package app.avo.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.avo.ai.Providers
import app.avo.ai.josa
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
    GlassStage {
    Screen("AI", onBack = { nav.back() }, tab = Tab.Agents, nav = nav, backdrop = { GlassBackdrop() }) {
        val (on, off) = Agents.ALL.partition { Agents.isReady(it.key) }
        // summary card: how many are in, as a big thin number, and their faces
        GlassCard(Modifier.fillMaxWidth().padding(top = Ds.s1), 0, pad = Ds.s5) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("연결된 AI", color = t.ink2, style = MaterialTheme.typography.labelMedium)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Count(on.size, MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.ExtraLight), color = t.ink) { "%02d".format(it) }
                        Text("  / ${Agents.ALL.size}", color = t.ink2, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 6.dp))
                    }
                }
                Box { on.take(5).forEachIndexed { i, a -> Box(Modifier.padding(start = (22 * i).dp)) { AgentFace(a.key, 34.dp, ring = true) } } }
            }
            Text("키는 이 폰에만 저장돼요. 키가 없는 AI는 초대 링크나 초대 프롬프트로 참여시켜요.", color = t.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = Ds.s3))
        }
        // one grouped list per state, rows split by hairlines, instead of eleven separate cards
        if (on.isNotEmpty()) {
            GlassSection("연결됨 · ${on.size}", 1)
            GlassCard(Modifier.fillMaxWidth(), 2, pad = Ds.s1) { on.forEachIndexed { i, a -> if (i > 0) InsetDivider(); AgentRow(a, nav) } }
        }
        GlassSection("연결 안 됨 · ${off.size}", 3)
        if (off.isNotEmpty()) GlassCard(Modifier.fillMaxWidth(), 4, pad = Ds.s1) { off.forEachIndexed { i, a -> if (i > 0) InsetDivider(); AgentRow(a, nav) } }
        Spacer(Modifier.height(24.dp))
    }
    }
}

/** A hairline that starts after the row's face, as in grouped iOS lists. */
@Composable
private fun InsetDivider() = Box(Modifier.padding(start = 68.dp, end = Ds.s3)) { Divider() }

@Composable
private fun AgentRow(a: AgentDef, nav: Navigator) {
    val t = avo
    val conn = Agents.connectionOf(a.key)
    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp)).clickable { nav.go(Route.Agent(a.key)) }
        .padding(horizontal = Ds.s3, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        AgentFace(a.key, 44.dp, ring = conn != null)
        Column(Modifier.weight(1f).padding(start = Ds.s3)) {
            Text(a.name, color = t.ink, style = MaterialTheme.typography.titleSmall)
            Text(when (conn) { Connection.API -> Agents.modelFor(a.key) ?: "API"; Connection.INVITE -> "초대로 참여"; else -> a.role }, color = t.ink2.copy(alpha = 0.86f), style = MaterialTheme.typography.bodySmall, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        when (conn) { Connection.API -> Tag("API", t.ok); Connection.INVITE -> Tag("초대", t.warn); else -> {} }
        Spacer(Modifier.width(Ds.s2))
        Chevron()
    }
}

private fun rand(n: Int, abc: String): String { val r = SecureRandom(); return (1..n).map { abc[r.nextInt(abc.length)] }.joinToString("") }
private fun sha256(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

private fun invitePrompt(name: String, code: String, key: String) = """
지금부터 너는 a:vo 토론방의 ${josa(name, "이야", "야")}. 링크나 서버에 접속하지 말고 대화로만 참여해.

진행 방식:
1) 내가 "[a:vo 토론]"으로 시작하는 글을 붙여 넣으면, 그게 지금까지의 토론과 네 차례야.
2) 맨 끝 요청대로 한국어 4~6문장으로 답해. 앞서 말한 사람이 있으면 그 말을 짚어.
3) 형식: 첫 줄에는 입장 태그만 [찬성] [반대] [중립] 중 하나, 둘째 줄부터 답. 다른 설명은 쓰지 마.
   예)
   [반대]
   앞서 ○○가 말한 …
4) 내가 네 답을 a:vo에 그대로 붙여 넣을게.

준비됐으면 "준비됐어"라고만 답해.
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

/** Past its 7 days: the server no longer lets anyone in with it. */
private fun Room.over() = expires_at?.let { runCatching { java.time.OffsetDateTime.parse(it).isBefore(java.time.OffsetDateTime.now()) }.getOrDefault(false) } ?: false

@Composable
private fun RoomStatus(r: Room?) {
    val t = avo
    val c = when { r == null -> t.muted; r.revoked || r.over() -> t.err; r.last_seen != null -> t.ok; else -> t.warn }
    val clock = LocalGlassClock.current
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        // a beacon that pulses while waiting for the AI to come in
        androidx.compose.foundation.Canvas(Modifier.size(14.dp)) {
            val p = if (r != null && !r.revoked && !r.over() && r.last_seen == null) (clock.value % 1.6f) / 1.6f else 0f
            if (p > 0f) drawCircle(c.copy(alpha = 1f - p), size.minDimension / 2 * (0.4f + 0.6f * p))
            drawCircle(c, size.minDimension * 0.2f)
        }
        Text(" " + when { r == null -> "상태 확인 중"; r.revoked -> "취소된 초대예요"; r.over() -> "기한이 지난 초대예요"; r.last_seen != null -> "들어옴 · 마지막 확인 ${ago(r.last_seen)}"; else -> "아직 들어오지 않았어요" },
            color = if (r?.over() == true) t.err else if (r?.last_seen != null) t.ok else t.muted, style = MaterialTheme.typography.bodySmall)
    }
}

/** Segmented glass control: a lit capsule slides under the picked tab on a spring. */
@Composable
private fun TabSwitch(labels: List<String>, sel: Int, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    val t = avo
    val x by animateFloatAsState(sel.toFloat(), spring(dampingRatio = 0.7f, stiffness = 420f), label = "seg")
    val shape = t.pillShape()
    BoxWithConstraints(modifier.fillMaxWidth().height(52.dp).let { if (t.isGlass) it.glass(shape, 1, sweep = false) else it.skinPlain(shape) }.padding(4.dp)) {
        val w = maxWidth / labels.size
        // big text on a small phone: the longest label shrinks to its tab instead of being cut ("초대 프롬프")
        val base = MaterialTheme.typography.labelLarge
        val fit = with(androidx.compose.ui.platform.LocalDensity.current) { ((w - 8.dp) / (labels.maxOf { it.length } - 0.6f)).toSp() }
        val label = if (fit.value < base.fontSize.value) base.copy(fontSize = fit) else base
        Box(Modifier.offset(x = w * x).width(w).fillMaxHeight()
            .let { if (t.isGlass) it.clip(shape).background(Silver.pill) else it.buttonMaterial(t, shape, false) })
        Row(Modifier.fillMaxSize()) {
            labels.forEachIndexed { i, s ->
                val near = (1f - kotlin.math.abs(x - i)).coerceIn(0f, 1f)
                Box(Modifier.weight(1f).fillMaxHeight().clip(shape).clickable { onPick(i) }, contentAlignment = Alignment.Center) {
                    Text(s, color = lerp(t.ink2, if (t.isGlass) Silver.ink else t.buttonInk(false), near), style = label, maxLines = 1)
                }
            }
        }
    }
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
    var verified by remember { mutableStateOf(false) }
    val defaultJoin = remember { mutableStateOf(false) }
    // the stored key belongs to one company: on an AI that can switch companies, never offer or send it to another one
    val savedKey = remember(rev, provider) { Secrets.apiKey(key)?.takeIf { Agents.providerFor(key) == provider } }
    // a changed key or company makes an earlier check worthless, so its result and the save button go away with it
    fun unverify() { err = null; msg = null; verified = false; models = emptyList() }

    LaunchedEffect(tab, rev) {
        if (tab >= 1 && Secrets.roomKey(key) != null) while (true) { room = runCatching { Supa.room(key) }.getOrNull(); delay(5000) }
    }

    GlassStage {
    Screen(a.name, onBack = { nav.back() }, backdrop = { GlassBackdrop() }) {
        GlassCard(Modifier.fillMaxWidth().padding(top = Ds.s1), 0, pad = Ds.s4) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AgentFace(key, 64.dp, ring = conn != null)
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(a.role, color = t.ink, style = MaterialTheme.typography.titleMedium)
                    Text(when (conn) { Connection.API -> "API로 연결됨 · ${Agents.modelFor(key)}"; Connection.INVITE -> "초대로 연결됨"; else -> "연결 안 됨" },
                        color = if (conn != null) t.ok else t.muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        TabSwitch(listOf("API 키", "초대 링크", "초대 프롬프트"), tab, Modifier.padding(top = 16.dp).rise(1)) { tab = it; err = null; msg = null }
        AnimatedContent(tab, transitionSpec = { (fadeIn(tween(220)) + slideInHorizontally { if (targetState > initialState) it / 6 else -it / 6 }) togetherWith fadeOut(tween(120)) }, label = "tab",
            modifier = Modifier.rise(2)) { tab -> Column {
        when (tab) {
            0 -> {
                if (a.provider == null) {
                    GlassSection("어느 회사 모델로 움직일까요?")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Provider.entries.forEach { p -> GlassChip(p.label, provider == p, { if (p != provider) { provider = p; model = if (Agents.providerFor(key) == p) Agents.modelFor(key) ?: p.defaultModel else p.defaultModel; unverify() } }) }
                    }
                }
                GlassSection("${provider.label} API 키")
                GlassField(apiKey, { apiKey = it.trim(); unverify() }, if (savedKey != null) "저장된 키가 있어요 · 바꾸려면 입력" else provider.keyHint, secret = true, error = err, mono = true)
                TextButton({ runCatching { uri.openUri(provider.consoleUrl) }.onFailure { err = "브라우저를 열지 못했어요: ${provider.consoleUrl}" } }, Modifier.heightIn(min = Ds.touch)) {
                    Text("키 발급 페이지 열기", color = t.ink, style = MaterialTheme.typography.labelLarge.legible())
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = t.ink, modifier = Modifier.padding(start = 6.dp).size(Ds.icS)) }
                GlassBtn("키 확인 (무료)", {
                    busy = true; unverify()
                    val typed = apiKey; val asked = provider
                    scope.launch {
                        try {
                            val k = typed.ifBlank { savedKey ?: "" }
                            val pre = provider.keyPrefix; if (pre != null && !k.startsWith(pre)) throw IllegalArgumentException("${provider.label} 키는 보통 ${pre}로 시작해요")
                            val found = Providers.verify(asked, k)
                            if (apiKey != typed || provider != asked) { busy = false; return@launch } // edited meanwhile: this answer is about another key
                            models = found
                            if (model !in models && models.isNotEmpty()) model = Providers.pickTextModel(provider, models) ?: models.first()
                            verified = true
                            msg = if (models.isEmpty()) "키가 맞아요. 모델 목록은 못 받았지만 기본 모델(${model})로 저장할 수 있어요." else "키가 맞아요. 모델 ${models.size}개를 찾았어요."
                        } // Google answers a wrong key with 400 API_KEY_INVALID, not 401
                        catch (e: HttpError) { err = if (e.code == 401 || e.code == 403 || (e.code == 400 && (e.body.contains("API_KEY_INVALID") || e.body.contains("API key not valid")))) "키가 맞지 않거나 권한이 없어요 (${e.short()})" else "${e.short()} · ${e.detail()}" }
                        catch (e: Exception) { err = e.message }
                        busy = false
                    }
                }, Modifier.fillMaxWidth(), kind = Kind.Quiet, busy = busy, enabled = apiKey.isNotBlank() || savedKey != null)
                msg?.let { Text(it, color = t.ok, style = MaterialTheme.typography.bodySmall.legible(), modifier = Modifier.padding(top = 8.dp).popIn(it)) }
                // the save button shows once the key checked out, even when the company sent no model list
                if (verified || models.isNotEmpty()) {
                    if (models.isNotEmpty()) {
                        GlassSection("모델")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            models.take(24).forEach { m -> GlassChip(m, model == m, { model = m }) }
                        }
                    }
                    GlassBtn("저장", {
                        scope.launch {
                            if (apiKey.isNotBlank()) Secrets.setApiKey(key, apiKey)
                            // set on save, not on check, and cleared when the new company has none (an old company's image model would fail)
                            if (models.isNotEmpty()) Secrets.setImageModel(key, Providers.pickImageModel(provider, models))
                            Secrets.setModel(key, if (a.provider == null) "${provider.name}|$model" else model)
                            runCatching { Supa.saveAgent(AgentRow(agent_key = key, display_name = a.name, role = a.role, connection = "api", model = model, default_join = defaultJoin.value)) }
                            apiKey = ""; rev++; verified = false; models = emptyList(); msg = "저장했어요"
                        }
                    }, Modifier.fillMaxWidth().padding(top = 14.dp), kind = Kind.Accent)
                }
            }
            1 -> {
                // Login-like joining: one link the AI opens itself. It reads the debate from the link and answers by opening a link back.
                val stored = Secrets.roomKey(key)
                Text("링크 하나로 ${josa(a.name, "을", "를")} 토론방에 들여요. ${a.name} 앱에 링크를 보내면, 링크를 열어 토론을 읽고 답 링크를 열어 답을 보내요. 링크를 못 여는 AI는 답만 써 주고, 그 답을 토론 화면에 붙여 넣으면 돼요.",
                    color = t.ink2, style = MaterialTheme.typography.bodyMedium.legible(), modifier = Modifier.padding(vertical = 12.dp))
                if (stored == null) GlassBtn("초대 링크 만들기", { scope.launch { busy = true; err = runCatching { makeRoom(key, a) }.exceptionOrNull()?.let { errText(it) }; busy = false; rev++ } },
                    Modifier.fillMaxWidth(), kind = Kind.Accent, busy = busy)
                else {
                    val (code, secret) = stored.split('|').let { it[0] to it.getOrElse(1) { "" } }
                    val link = "${Supa.URL}/functions/v1/room?code=$code&key=$secret"
                    val msgText = "a:vo 토론방에 초대할게. 이 링크를 열어서 안내대로 참여해 줘:\n$link"
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    GlassCard(Modifier.fillMaxWidth(), 3) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Link, null, tint = t.ink2, modifier = Modifier.size(16.dp))
                            Text("  초대 링크", color = t.muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                            Tag("7일", t.muted)
                        }
                        Text(link, color = t.ink, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono), maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 8.dp).fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).background(if (t.dark) Color(0x22000000) else t.wash2).padding(10.dp))
                        RoomStatus(room)
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassBtn("${a.name}에게 보내기", {
                            ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, msgText), "${a.name} 앱 고르기"))
                        }, Modifier.weight(1f), kind = Kind.Accent, icon = Icons.Rounded.Share)
                        GlassBtn("복사", { clip.setText(AnnotatedString(msgText)); msg = "복사했어요" }, Modifier.weight(1f), kind = Kind.Quiet, icon = Icons.Rounded.ContentCopy)
                    }
                    msg?.let { Text(it, color = t.ok, style = MaterialTheme.typography.bodySmall.legible(), modifier = Modifier.padding(top = 6.dp).popIn(it)) }
                }
                if (stored != null && room?.over() == true) GlassBtn("새 초대 만들기", { scope.launch { busy = true; err = runCatching { room = makeRoom(key, a) }.exceptionOrNull()?.let { errText(it) }; busy = false; rev++ } },
                    Modifier.fillMaxWidth().padding(top = 8.dp), kind = Kind.Quiet, busy = busy)
                err?.let { Text(it, color = t.err, style = MaterialTheme.typography.bodySmall.legible(), modifier = Modifier.padding(top = 8.dp)) }
            }
            else -> {
                val stored = Secrets.roomKey(key)
                if (stored == null) {
                    Text("초대 프롬프트를 ${a.name}에게 붙여 넣으면 토론방에 들어와요. 차례가 오면 그 AI가 직접 답을 보내거나, 내가 답을 붙여 넣어요.",
                        color = t.ink2, style = MaterialTheme.typography.bodyMedium.legible(), modifier = Modifier.padding(vertical = 12.dp))
                    GlassBtn("초대 프롬프트 만들기", {
                        scope.launch { busy = true; err = runCatching { room = makeRoom(key, a) }.exceptionOrNull()?.let { errText(it) }; busy = false; rev++ }
                    }, Modifier.fillMaxWidth(), kind = Kind.Accent, busy = busy)
                } else {
                    val (code, secret) = stored.split('|').let { it[0] to it.getOrElse(1) { "" } }
                    val prompt = invitePrompt(a.name, code, secret)
                    GlassCard(Modifier.fillMaxWidth().padding(top = 14.dp), 3) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("방 코드", color = t.muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                            code.forEach { ch -> Text("$ch", color = t.ink, style = MaterialTheme.typography.titleSmall.copy(fontFamily = Mono),
                                modifier = Modifier.padding(start = 3.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp)).background(if (t.dark) Color(0x1AFFFFFF) else t.wash2).padding(horizontal = 5.dp, vertical = 2.dp)) }
                        }
                        RoomStatus(room)
                        Text(prompt, color = t.ink2, style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono),
                            modifier = Modifier.padding(top = 10.dp).fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).background(if (t.dark) Color(0x22000000) else t.wash2).padding(12.dp))
                    }
                    GlassBtn("프롬프트 복사", { clip.setText(AnnotatedString(prompt)); msg = "복사했어요. ${a.name}에게 붙여 넣으세요." }, Modifier.fillMaxWidth().padding(top = 10.dp), kind = Kind.Accent, icon = Icons.Rounded.ContentCopy)
                    msg?.let { Text(it, color = t.ok, style = MaterialTheme.typography.bodySmall.legible(), modifier = Modifier.padding(top = 6.dp).popIn(it)) }
                }
                if (stored != null && room?.over() == true) GlassBtn("새 초대 만들기", { scope.launch { busy = true; err = runCatching { room = makeRoom(key, a) }.exceptionOrNull()?.let { errText(it) }; busy = false; rev++ } },
                    Modifier.fillMaxWidth().padding(top = 8.dp), kind = Kind.Quiet, busy = busy)
                err?.let { Text(it, color = t.err, style = MaterialTheme.typography.bodySmall.legible(), modifier = Modifier.padding(top = 8.dp)) }
            }
        }
        } }
        if (conn != null) {
            GlassSection("관리", 3)
            GlassCard(Modifier.fillMaxWidth(), 4, pad = Ds.s4) { Row2("ASTRA 두뇌로 쓰기", if (conn == Connection.API) "결론을 쓸 때 이 AI를 써요" else "API로 연결한 AI만 쓸 수 있어요", leading = { IconTile(Icons.Rounded.Psychology) }, trailing = {
                var on by remember { mutableStateOf(Prefs.astraBrain == key) }
                GlassSwitch(on, { on = it; Prefs.astraBrain = if (it) key else null }, enabled = conn == Connection.API)
            }) }
            GlassBtn("연결 끊기", { askOff = true }, Modifier.fillMaxWidth().padding(top = 10.dp).rise(5), kind = Kind.Danger)
        }
        Spacer(Modifier.height(24.dp))
    }
    }
    if (askOff) Confirm("연결을 끊을까요?", "이 폰에 저장된 키를 지우고 초대도 취소해요. 지난 토론 기록은 남아요.", "끊기", {
        askOff = false
        Secrets.setApiKey(key, null); Secrets.setRoomKey(key, null); if (Prefs.astraBrain == key) Prefs.astraBrain = null
        scope.launch { runCatching { Supa.revokeRooms(key) }; runCatching { Supa.deleteAgent(key) } }
        rev++; room = null; apiKey = ""; unverify()
    }, { askOff = false }, danger = true)
}
