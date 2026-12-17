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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.avo.ai.ChatRun
import app.avo.data.*
import app.avo.ui.*
import app.avo.ui.theme.*
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun NewChatScreen(nav: Navigator) {
    val t = avo
    val scope = rememberCoroutineScope()
    val ready = remember { Agents.ALL.filter { Secrets.apiKey(it.key) != null } }
    var err by remember { mutableStateOf<String?>(null) }
    Screen("누구와 대화할까요?", onBack = { nav.back() }) {
        Text("1:1 대화는 API 키로 연결한 AI와 할 수 있어요.", color = t.ink2, modifier = Modifier.padding(vertical = 8.dp))
        if (err != null) ErrorNote(err!!)
        if (ready.isEmpty()) Empty("API로 연결한 AI가 없어요", "AI 화면에서 키를 넣어 주세요.", "AI 연결하기") { nav.go(Route.Agents) }
        ready.forEach { a ->
            GlassCard(Modifier.fillMaxWidth().padding(bottom = 8.dp), onClick = {
                scope.launch {
                    runCatching { Supa.newConversation(Conversation(kind = "chat", title = "${a.name}와 대화", team = listOf(a.key), rounds = 1)) }
                        .onSuccess { nav.replace(Route.Chat(it.id)) }.onFailure { err = errText(it) }
                }
            }) { Row(verticalAlignment = Alignment.CenterVertically) { AgentFace(a.key, 40.dp); Column(Modifier.padding(start = 12.dp)) {
                Text(a.name, color = t.ink, style = MaterialTheme.typography.titleSmall); Text(Agents.modelFor(a.key) ?: "", color = t.muted, style = MaterialTheme.typography.bodySmall) } } }
        }
    }
}

@Composable
fun ChatScreen(nav: Navigator, id: String) {
    val t = avo
    val scope = rememberCoroutineScope()
    var run by remember { mutableStateOf<ChatRun?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var text by remember { mutableStateOf("") }
    LaunchedEffect(id) { runCatching { Supa.conversation(id)!! }.onSuccess { run = ChatRun(it, scope).also { r -> r.load() } }.onFailure { err = errText(it) } }
    val r = run
    val msgs = r?.messages?.collectAsStateWithLifecycle()?.value ?: emptyList()
    val busy = r?.busy?.collectAsStateWithLifecycle()?.value ?: false
    val cerr = r?.error?.collectAsStateWithLifecycle()?.value
    val list = rememberLazyListState()
    LaunchedEffect(msgs.size, busy) { if (msgs.isNotEmpty()) list.animateScrollToItem(msgs.size) }
    val who = r?.conv?.team?.firstOrNull()
    Screen(who?.let { Agents.get(it)?.name } ?: "대화", onBack = { nav.back() }, scroll = false, bottom = {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassField(text, { text = it }, "메시지", Modifier.weight(1f), singleLine = false)
            if (busy) IconButton({ r?.stop() }) { Icon(Icons.Rounded.Stop, "멈춤", tint = t.err) }
            else IconButton({ if (text.isNotBlank()) { r?.send(text.trim()); text = "" } }, enabled = r != null) { Icon(Icons.AutoMirrored.Rounded.Send, "보내기", tint = t.accent) }
        }
    }) {
        if (err != null) ErrorNote(err!!)
        LazyColumn(Modifier.fillMaxSize(), state = list, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(msgs, key = { it.id }) { m -> Bubble(m) }
            item {
                if (busy) Row(verticalAlignment = Alignment.CenterVertically) { who?.let { AgentFace(it, 28.dp) }; Text("  답을 쓰는 중…", color = t.muted, style = MaterialTheme.typography.bodySmall) }
                if (cerr != null) ErrorNote(cerr)
                if (msgs.isEmpty() && !busy) Empty("무엇이든 물어보세요", "대화는 기록에 저장돼요.")
            }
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
    val permAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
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

    Screen("음성", onBack = { nav.back() }) {
        if (agents.isEmpty()) { Empty("API로 연결한 AI가 없어요", "음성 대화는 API 키로 연결한 AI와 해요.", "AI 연결하기") { nav.go(Route.Agents) }; return@Screen }
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            agents.forEach { a -> GlassChip(a.name, agent == a.key, { agent = a.key }, leading = { AgentFace(a.key, 20.dp) }) }
        }
        val inf = rememberInfiniteTransition(label = "v")
        val pulse by inf.animateFloat(1f, 1.12f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "p")
        Box(Modifier.fillMaxWidth().padding(vertical = 36.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(220.dp).scale(if (listening) 1f + level * 0.25f else 1f).clip(CircleShape).background(t.accent.copy(alpha = if (listening) 0.18f else 0.06f)))
            Box(Modifier.size(132.dp).scale(if (listening) pulse else 1f).clip(CircleShape).background(if (listening) t.accent else t.pri)
                .clickable(enabled = available && !thinking) { if (!granted) permAsk.launch(Manifest.permission.RECORD_AUDIO) else if (listening) rec?.stopListening() else listen() },
                contentAlignment = Alignment.Center) {
                if (thinking) CircularProgressIndicator(color = t.priInk) else Icon(if (listening) Icons.Rounded.GraphicEq else Icons.Rounded.Mic, "말하기", tint = if (listening) t.accentInk else t.priInk, modifier = Modifier.size(48.dp))
            }
        }
        Text(when { !available -> "이 폰에는 음성 인식 엔진이 없어요. Google 앱을 설치하거나 켜 주세요."; !granted -> "눌러서 마이크 권한을 허용해 주세요."; listening -> "듣고 있어요…"; thinking -> "생각하는 중…"; else -> "눌러서 말하세요" },
            color = t.ink2, modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium)
        if (heard.isNotBlank()) GlassCard(Modifier.fillMaxWidth().padding(top = 18.dp)) { Text("나", color = t.muted, style = MaterialTheme.typography.labelSmall); Text(heard, color = t.ink) }
        if (answer.isNotBlank()) GlassCard(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            Text(Agents.get(agent!!)?.name ?: "", color = t.accent, style = MaterialTheme.typography.labelSmall); Text(answer, color = t.ink)
            Row { TextButton({ tts?.speak(answer, TextToSpeech.QUEUE_FLUSH, null, "avo") }) { Text("다시 듣기", color = t.accent) }; TextButton({ tts?.stop() }) { Text("멈춤", color = t.ink2) } }
        }
        if (tts == null) Text("음성 읽기 엔진을 준비하는 중이거나 없어요.", color = t.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 10.dp))
        if (err != null) Box(Modifier.padding(top = 12.dp)) { ErrorNote(err!!) }
    }
}
