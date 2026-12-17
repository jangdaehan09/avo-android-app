package app.avo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.avo.data.Prefs
import app.avo.data.Supa
import app.avo.ui.screens.*
import app.avo.ui.theme.transition

sealed interface Route {
    data object Onboarding : Route
    data object Login : Route
    data class Otp(val email: String) : Route
    data object Home : Route
    data class NewDebate(val projectId: String? = null, val topic: String = "") : Route
    data class Debate(val id: String) : Route
    data class Result(val id: String) : Route
    data object NewChat : Route
    data class Chat(val id: String) : Route
    data object History : Route
    data object Agents : Route
    data class Agent(val key: String) : Route
    data object Projects : Route
    data class Project(val id: String) : Route
    data object Memory : Route
    data object Voice : Route
    data object Settings : Route
    data object Themes : Route
    data object Studio : Route
    data object Usage : Route
    data object FullScale : Route
    data object Inbox : Route
    data object NewWork : Route
    data object Tools : Route
    data class Work(val id: String, val draft: String = "") : Route
}

class Navigator(start: Route) {
    val stack = mutableStateListOf(start)
    val top: Route get() = stack.last()
    fun go(r: Route) { stack += r }
    fun back(): Boolean = if (stack.size > 1) { stack.removeAt(stack.lastIndex); true } else false
    fun reset(r: Route) { stack.clear(); stack += r }
    fun replace(r: Route) { stack[stack.lastIndex] = r }
}

@Composable
fun AvoRoot(preview: String? = null) {
    val signed by Supa.signedIn.collectAsStateWithLifecycle()
    val nav = remember { Navigator(previewRoute(preview) ?: if (!Prefs.onboarded) Route.Onboarding else if (signed) Route.Home else Route.Login) }
    // signed in from the email's button: leave the login screens
    LaunchedEffect(signed) { if (signed && (nav.top is Route.Login || nav.top is Route.Otp)) { runCatching { if (Supa.profile()?.onboarded == true) Supa.pullSettings() else Supa.pushSettings() }; nav.reset(Route.Home) } }
    LaunchedEffect(signed) { if (preview == null && !signed && nav.top !is Route.Onboarding && nav.top !is Route.Login && nav.top !is Route.Otp) nav.reset(Route.Login) }
    BackHandler(enabled = nav.stack.size > 1) { nav.back() }
    var depth by rememberSaveable { mutableIntStateOf(1) }
    val forward = nav.stack.size >= depth
    SideEffect { depth = nav.stack.size }
    val theme = app.avo.ui.theme.LocalAvo.current
    val reduce by Prefs.reduceMotion.collectAsStateWithLifecycle()
    // an opaque floor under the screens, so a fading screen never shows the phone's wallpaper through it
    AnimatedContent(nav.top, androidx.compose.ui.Modifier.fillMaxSize().background(theme.paper), transitionSpec = { theme.transition(forward, reduce) }, label = "nav") { r ->
        when (r) {
            Route.Onboarding -> OnboardingScreen(nav)
            Route.Login -> LoginScreen(nav)
            is Route.Otp -> OtpScreen(nav, r.email)
            Route.Home -> HomeScreen(nav)
            is Route.NewDebate -> NewDebateScreen(nav, r.projectId, r.topic)
            is Route.Debate -> DebateScreen(nav, r.id)
            is Route.Result -> ResultScreen(nav, r.id)
            Route.NewChat -> NewChatScreen(nav)
            is Route.Chat -> ChatScreen(nav, r.id)
            Route.History -> HistoryScreen(nav)
            Route.Agents -> AgentsScreen(nav)
            is Route.Agent -> AgentScreen(nav, r.key)
            Route.Projects -> ProjectsScreen(nav)
            is Route.Project -> ProjectScreen(nav, r.id)
            Route.Memory -> MemoryScreen(nav)
            Route.Voice -> VoiceScreen(nav)
            Route.Settings -> SettingsScreen(nav)
            Route.Themes -> ThemesScreen(nav)
            Route.Studio -> StudioScreen(nav)
            Route.Usage -> UsageScreen(nav)
            Route.FullScale -> FullScaleScreen(nav)
            Route.Inbox -> InboxScreen(nav)
            Route.NewWork -> NewWorkScreen(nav)
            Route.Tools -> ToolsScreen(nav)
            is Route.Work -> WorkScreen(nav, r.id, r.draft)
        }
    }
}

private fun previewRoute(name: String?): Route? = when (name) {
    null -> null
    "onboarding" -> Route.Onboarding; "login" -> Route.Login; "otp" -> Route.Otp("you@example.com"); "home" -> Route.Home
    "new" -> Route.NewDebate(); "agents" -> Route.Agents; "agent" -> Route.Agent("claude"); "history" -> Route.History
    "projects" -> Route.Projects; "memory" -> Route.Memory; "voice" -> Route.Voice; "settings" -> Route.Settings
    "themes" -> Route.Themes; "studio" -> Route.Studio; "usage" -> Route.Usage; "fullscale" -> Route.FullScale; "newchat" -> Route.NewChat; "inbox" -> Route.Inbox; "newwork" -> Route.NewWork; "tools" -> Route.Tools
    else -> null
}
