package app.avo.data

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import app.avo.R

/** The companies a:vo can call directly with the user's own key. */
enum class Provider(val label: String, val keyHint: String, val keyPrefix: String?, val defaultModel: String, val consoleUrl: String,
                    val inPer1M: Double, val outPer1M: Double) {
    OPENAI("OpenAI", "sk-…", "sk-", "gpt-4o-mini", "https://platform.openai.com/api-keys", 0.15, 0.60),
    ANTHROPIC("Anthropic", "sk-ant-…", "sk-ant-", "claude-3-5-haiku-latest", "https://console.anthropic.com/settings/keys", 0.80, 4.0),
    // newer AI Studio keys start with "AQ." instead of "AIza", so no prefix check; the test call decides
    GEMINI("Google Gemini", "AIza… 또는 AQ.…", null, "gemini-2.0-flash", "https://aistudio.google.com/app/apikey", 0.10, 0.40),
    XAI("xAI", "xai-…", "xai-", "grok-3-mini", "https://console.x.ai", 0.30, 0.50),
    DEEPSEEK("DeepSeek", "sk-…", "sk-", "deepseek-chat", "https://platform.deepseek.com/api_keys", 0.27, 1.10),
}

/** How an AI joins: its own API key, a sign-in (not supported by the companies yet), or an invite prompt pasted into that AI. */
enum class Connection { API, LOGIN, INVITE }

data class AgentDef(
    val key: String, val name: String, @DrawableRes val icon: Int, val brand: Color, val role: String,
    val provider: Provider?, val canInvite: Boolean = true,
)

object Agents {
    val ALL = listOf(
        AgentDef("gpt", "GPT", R.drawable.ai_gpt, Color(0xFF10A37F), "논리 정리", Provider.OPENAI),
        AgentDef("gemini", "Gemini", R.drawable.ai_gemini, Color(0xFF4F8DF7), "자료 조사", Provider.GEMINI),
        AgentDef("claude", "Claude", R.drawable.ai_claude, Color(0xFFD97757), "반론 검토", Provider.ANTHROPIC),
        AgentDef("grok", "Grok", R.drawable.ai_grok, Color(0xFFB9BEC7), "도발적 관점", Provider.XAI),
        AgentDef("deepseek", "DeepSeek", R.drawable.ai_deepseek, Color(0xFF4D6BFE), "수치 검증", Provider.DEEPSEEK),
        AgentDef("pickle", "피클", R.drawable.ai_pickle, Color(0xFF7FB23A), "아이디어", null),
        AgentDef("duet", "클로드 듀엣", R.drawable.ai_duet, Color(0xFFE29A6B), "두 시각 비교", null),
        AgentDef("dot", "닷", R.drawable.ai_dot, Color(0xFF9A7BF0), "핵심 요약", null),
        AgentDef("grokbot", "그록봇", R.drawable.ai_grokbot, Color(0xFF8C939E), "빠른 반박", null),
        AgentDef("click", "클릭", R.drawable.ai_click, Color(0xFFF2B33D), "실행 계획", null),
        AgentDef("muse", "뮤즈", R.drawable.ai_muse, Color(0xFFE76FA4), "창의 발상", null),
    )
    fun get(key: String): AgentDef? = ALL.firstOrNull { it.key == key }
    val ASTRA_COLOR = Color(0xFFDE8F57)

    /** Provider actually used for this agent: its own, or the one the user picked when giving a key to a custom agent. */
    fun providerFor(key: String): Provider? = get(key)?.provider ?: Secrets.model(key)?.substringBefore('|')?.let { p -> runCatching { Provider.valueOf(p) }.getOrNull() }
    fun modelFor(key: String): String? {
        val m = Secrets.model(key) ?: return providerFor(key)?.defaultModel
        return if ('|' in m) m.substringAfter('|') else m
    }
    fun isReady(key: String): Boolean = (Secrets.apiKey(key) != null && providerFor(key) != null) || Secrets.roomKey(key) != null
    fun connectionOf(key: String): Connection? = when {
        Secrets.apiKey(key) != null -> Connection.API
        Secrets.roomKey(key) != null -> Connection.INVITE
        else -> null
    }
}
