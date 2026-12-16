package app.avo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.avo.data.Prefs
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import app.avo.ui.AvoRoot
import app.avo.ui.theme.AvoThemeHost

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Debug builds only: open a given screen in a given theme, so CI can screenshot every theme without signing in.
        var preview: String? = null
        if (BuildConfig.DEBUG) {
            intent?.getStringExtra("theme")?.let { Prefs.setTheme(it) }
            preview = intent?.getStringExtra("route")
        }
        handleLink(intent)
        setContent { AvoThemeHost { AvoRoot(preview) } }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    /** Sign-in email button → avo://login#access_token=… */
    private fun handleLink(i: android.content.Intent?) {
        val d = i?.data ?: return
        if (d.scheme != "avo" || d.host != "login") return
        lifecycleScope.launch { runCatching { app.avo.data.Supa.signInFromLink(d.toString()) }.onFailure { app.avo.data.Supa.linkError.value = it.message } }
    }
}
