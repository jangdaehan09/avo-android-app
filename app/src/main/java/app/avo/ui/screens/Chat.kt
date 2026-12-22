package app.avo.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.avo.ai.ChatRun
import app.avo.ai.Demo
import app.avo.ai.josa
import app.avo.data.*
import app.avo.ui.*
import app.avo.ui.theme.*
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun NewChatScreen(nav: Navigator, demoReady: List<String>? = null) {
    val t = avo
    val scope = rememberCoroutineScope()
    // demoReady: debug demo only, so the screen can be shown with AIs connected on a signed-out phone
    val ready = remember { Agents.ALL.filter { if (demoReady != null) it.key in demoReady else Secrets.apiKey(it.key) != null } }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    GlassStage {
    Screen("누구와 대화할까요?", onBack = { nav.back() }, backdrop = { GlassBackdrop() }) {
        Text("1:1 대화는 API 키로 연결한 AI와 할 수 있어요.", color = t.ink, style = MaterialTheme.typography.bodyMedium.onPhoto(), modifier = Modifier.padding(vertical = 8.dp).rise(0))
        if (err != null) ErrorNote(err!!)
        if (ready.isEmpty()) Empty("API로 연결한 AI가 없어요", "AI 화면에서 키를 넣어 주세요.", "AI 연결하기") { nav.go(Route.Agents) }
        ready.forEachIndexed { i, a ->
            GlassCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), 1 + i, pad = 14.dp, onClick = {
                // one room per tap, even on a double tap
                if (!busy) { busy = true; err = null
                scope.launch {
                    runCatching { Supa.newConversation(Conversation(kind = "chat", title = "${josa(a.name, "과", "와")} 대화", team = listOf(a.key), rounds = 1)) }
                        .onSuccess { nav.replace(Route.Chat(it.id)) }.onFailure { err = errText(it) }
                    busy = false
                } }
            }) { Row(verticalAlignment = Alignment.CenterVertically) { AgentFace(a.key, 44.dp, ring = true); Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(a.name, color = t.ink, style = MaterialTheme.typography.titleSmall); Text(Agents.modelFor(a.key) ?: "", color = t.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1) }
                Icon(Icons.Rounded.ChatBubbleOutline, null, tint = t.muted, modifier = Modifier.size(18.dp)) } }
        }
        Spacer(Modifier.height(20.dp))
    }
    }
}

/** Chats outlive their screen: an answer you paid for is still saved when you leave while it is being written. */
private object ChatRuns {
    private val runs = mutableMapOf<String, ChatRun>()
    fun get(c: Conversation): ChatRun = Demo.chat(c, Runs.scope) ?: runs[c.id]?.takeIf { it.busy.value } ?: ChatRun(c, Runs.scope).also { runs[c.id] = it; it.load() }
}

@Composable
fun ChatScreen(nav: Navigator, id: String) {
    var run by remember { mutableStateOf<ChatRun?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var menuFor by remember { mutableStateOf<Message?>(null) }
    LaunchedEffect(id, reload) {
        runCatching { Demo.conv(id) ?: Supa.conversation(id) ?: error("대화를 찾지 못했어요. 지워졌거나 다른 계정의 대화예요.") }
            .onSuccess { run = ChatRuns.get(it) }.onFailure { err = errText(it) }
    }
    val r = run
    val msgs = r?.messages?.collectAsStateWithLifecycle()?.value ?: emptyList()
    val busy = r?.busy?.collectAsStateWithLifecycle()?.value ?: false
    val cerr = r?.error?.collectAsStateWithLifecycle()?.value
    ChatRoom(who = r?.conv?.team?.firstOrNull(), msgs = msgs, busy = busy, ready = r != null, chatErr = cerr, err = err,
        onRetry = { err = null; reload++ }, onBack = { nav.back() }, onSend = { r?.send(it) }, onStop = { r?.stop() }, onMenu = { menuFor = it }, unsent = r?.unsent)
    menuFor?.let { m -> MessageMenu(m) { menuFor = null } }
}

/** The 1:1 chat itself, with no data loading: the real screen and the debug demo both draw it. */
@Composable
internal fun ChatRoom(
    who: String?, msgs: List<Message>, busy: Boolean, ready: Boolean, chatErr: String?, err: String?,
    onRetry: () -> Unit, onBack: () -> Unit, onSend: (String) -> Unit, onStop: () -> Unit, onMenu: (Message) -> Unit,
    unsent: kotlinx.coroutines.flow.MutableStateFlow<String?>? = null,
) {
    val t = avo
    var text by rememberDraft()
    // collected directly: the same line failing twice in a row (a double tap) must come back both times
    LaunchedEffect(unsent) { unsent?.collect { u -> if (u != null) { if (text.isBlank()) text = u; unsent.value = null } } }
    var sentAt by remember { mutableLongStateOf(0L) }
    val days = remember(msgs) { msgs.map { dayOf(it.created_at) } }
    val dayAt = days.mapIndexed { i, d -> d != null && d != days.take(i).lastOrNull { it != null } }
    val tail = msgs.size + dayAt.count { it }
    val last = if (msgs.isEmpty()) -1 else if (chatErr != null) tail else tail - 1
    val list = rememberRoomList(last, busy to (chatErr != null), mine = msgs.lastOrNull()?.author == "user")
    GlassStage {
    Screen(who?.let { Agents.get(it)?.name } ?: "대화", onBack = onBack, scroll = false, backdrop = { GlassBackdrop() },
        actions = { who?.let { Box(Modifier.rise(1)) { AgentFace(it, 34.dp, ring = busy) } } }, bottom = {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp).rise(2), verticalAlignment = Alignment.CenterVertically) {
            GlassField(text, { text = it }, "메시지", Modifier.weight(1f), singleLine = false)
            Spacer(Modifier.width(8.dp))
            if (busy) GlassKey(Icons.Rounded.Stop, "멈춤", { if (android.os.SystemClock.elapsedRealtime() - sentAt > 700) onStop() }, tint = t.err)
            else GlassKey(Icons.AutoMirrored.Rounded.Send, "보내기", { if (text.isNotBlank()) { val q = text.trim(); text = ""; sentAt = android.os.SystemClock.elapsedRealtime(); onSend(q) } }, solid = text.isNotBlank(), enabled = ready)
        }
    }) {
        if (err != null) ErrorNote(err) { onRetry() }
        Box(Modifier.fillMaxSize()) { LazyColumn(Modifier.fillMaxSize().scrollFade(top = 8.dp, bottom = 16.dp), state = list, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            msgs.forEachIndexed { i, m ->
                if (dayAt[i]) item(key = "day${m.id}") { DayDivider(days[i]!!) }
                item(key = m.id) { Bubble(m) { onMenu(m) } }
            }
            item {
                if (busy) who?.let { TypingBubble(it, "${Agents.get(it)?.name ?: it} · 답을 쓰는 중") }
                if (chatErr != null) ErrorNote(chatErr)
                if (msgs.isEmpty() && !busy) Box(Modifier.rise(1)) { Empty("무엇이든 물어보세요", "대화는 기록에 저장돼요.") }
                Spacer(Modifier.height(16.dp))
            }
        }
        JumpToLatest(list, last) }
    }
    }
}

/** Speak a question, the chosen AI answers, and the phone reads it aloud. Uses the phone's own speech engines. */
@Composable
fun VoiceScreen(nav: Navigator) {
    val t = avo
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val agents = remember { Agents.ALL.filter { Secrets.apiKey(it.key) != null } }
    var agent by remember { mutableStateOf(agents.firstOrNull()?.key) }
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    // after "don't ask again" the system answers no at once, so the mic button would do nothing: send the user to the app's settings instead
    var refused by remember { mutableIntStateOf(0) }
    val permAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; if (!it) refused++ }
    fun openAppSettings() = runCatching {
        ctx.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", ctx.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    var listening by remember { mutableStateOf(false) }
    var heard by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("") }
    var thinking by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var level by remember { mutableFloatStateOf(0f) }
    val available = remember { SpeechRecognizer.isRecognitionAvailable(ctx) }
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(Unit) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(ctx) { s -> if (s == TextToSpeech.SUCCESS) { engine?.language = Locale.KOREAN; tts = engine } }
        onDispose { engine?.stop(); engine?.shutdown() }
    }
    val rec = remember { if (available) SpeechRecognizer.createSpeechRecognizer(ctx) else null }
    DisposableEffect(rec) { onDispose { rec?.destroy() } }

    fun ask(q: String) {
        val a = agent ?: return
        thinking = true; err = null
        scope.launch {
            try {
                val p = Agents.providerFor(a)!!
                val rep = app.avo.ai.Providers.chat(p, Secrets.apiKey(a)!!, Agents.modelFor(a)!!,
                    listOf(app.avo.ai.Turn("system", "음성으로 읽어 줄 답이야. 한국어로 3~4문장, 목록이나 기호 없이."), app.avo.ai.Turn("user", q)), maxTokens = 400)
                answer = rep.text
                Supa.logUsage(Usage(agent_key = a, input_tokens = rep.inTok, output_tokens = rep.outTok, cost_krw = app.avo.ai.Providers.costKrw(p, rep.inTok, rep.outTok, Agents.modelFor(a))))
                tts?.speak(rep.text, TextToSpeech.QUEUE_FLUSH, null, "avo")
            } catch (e: Exception) { err = errText(e) }
            thinking = false
        }
    }
    fun listen() {
        val r = rec ?: return
        heard = ""; answer = ""; err = null; tts?.stop()
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(p: Bundle?) { listening = true }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) { level = ((v + 2f) / 12f).coerceIn(0f, 1f) }
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() { listening = false }
            override fun onError(code: Int) {
                listening = false
                err = when (code) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "말소리를 못 들었어요. 다시 눌러 말해 주세요."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "음성 인식이 네트워크에 연결하지 못했어요."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "마이크 권한이 없어요."
                    else -> "음성 인식 오류 (코드 $code)"
                }
            }
            override fun onResults(b: Bundle?) {
                listening = false
                val s = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                heard = s; if (s.isNotBlank()) ask(s)
            }
            override fun onPartialResults(b: Bundle?) { b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { heard = it } }
            override fun onEvent(t: Int, b: Bundle?) {}
        })
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR").putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true))
    }

    GlassStage {
    Screen("음성", onBack = { nav.back() }, backdrop = { GlassBackdrop() }) {
        if (agents.isEmpty()) { Empty("API로 연결한 AI가 없어요", "음성 대화는 API 키로 연결한 AI와 해요.", "AI 연결하기") { nav.go(Route.Agents) }; return@Screen }
        FlowRow(Modifier.padding(top = 8.dp).rise(0), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            agents.forEach { a -> GlassChip(a.name, agent == a.key, { agent = a.key }, leading = { AgentFace(a.key, 20.dp) }) }
        }
        val inf = rememberInfiniteTransition(label = "v")
        val pulse by inf.animateFloat(1f, 1.12f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "p")
        val glassy = t.isGlass
        val ring = if (glassy) Silver.hi else t.accent
        Box(Modifier.fillMaxWidth().padding(vertical = 36.dp).rise(1), contentAlignment = Alignment.Center) {
            Box(Modifier.size(220.dp).scale(if (listening) 1f + level * 0.25f else 1f).clip(CircleShape).background(ring.copy(alpha = if (listening) 0.16f else 0.05f)))
            if (glassy) Box(Modifier.size(176.dp).glass(CircleShape, 2))
            Box(Modifier.size(132.dp).scale(if (listening) pulse else 1f).clip(CircleShape)
                .background(if (glassy) Brush.radialGradient(listOf(Silver.hi, Silver.mid, Silver.lo)) else SolidColor(if (listening) t.accent else t.pri))
                .clickable(enabled = available && !thinking) { granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED; if (!granted) { if (refused >= 2) openAppSettings() else permAsk.launch(Manifest.permission.RECORD_AUDIO) } else if (listening) rec?.stopListening() else listen() },
                contentAlignment = Alignment.Center) {
                if (thinking) CircularProgressIndicator(color = if (glassy) Silver.ink else t.priInk) else Icon(if (listening) Icons.Rounded.GraphicEq else Icons.Rounded.Mic, "말하기",
                    tint = if (glassy) Silver.ink else if (listening) t.accentInk else t.priInk, modifier = Modifier.size(48.dp))
            }
        }
        Wave(listening || thinking, Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 40.dp).rise(2), bars = 24)
        Text(when { !available -> "이 폰에는 음성 인식 엔진이 없어요. Google 앱을 설치하거나 켜 주세요."; !granted && refused >= 2 -> "마이크 권한이 꺼져 있어요. 눌러서 설정에서 허용해 주세요."; !granted -> "눌러서 마이크 권한을 허용해 주세요."; listening -> "듣고 있어요…"; thinking -> "생각하는 중…"; else -> "눌러서 말하세요" },
            color = t.ink2, modifier = Modifier.fillMaxWidth().padding(top = 10.dp).rise(3), style = MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (heard.isNotBlank()) GlassCard(Modifier.fillMaxWidth().padding(top = 18.dp).popIn("heard"), 4) { Text("나", color = t.muted, style = MaterialTheme.typography.labelSmall); Text(heard, color = t.ink) }
        if (answer.isNotBlank()) GlassCard(Modifier.fillMaxWidth().padding(top = 10.dp).popIn(answer.hashCode()), 5) {
            Row(verticalAlignment = Alignment.CenterVertically) { AgentFace(agent!!, 22.dp); Text("  ${Agents.get(agent!!)?.name ?: ""}", color = if (glassy) t.ink2 else t.accent, style = MaterialTheme.typography.labelMedium) }
            Text(answer, color = t.ink, modifier = Modifier.padding(top = 6.dp))
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassChip("다시 듣기", false, { tts?.speak(answer, TextToSpeech.QUEUE_FLUSH, null, "avo") }, leading = { Icon(Icons.Rounded.Replay, null, tint = t.ink2, modifier = Modifier.size(14.dp)) })
                GlassChip("멈춤", false, { tts?.stop() })
            }
        }
        if (tts == null) Text("음성 읽기 엔진을 준비하는 중이거나 없어요.", color = t.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 10.dp))
        if (err != null) Box(Modifier.padding(top = 12.dp)) { ErrorNote(err!!) }
        Spacer(Modifier.height(20.dp))
    }
    }
}
