package app.avo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.avo.data.Prefs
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
        setContent { AvoThemeHost { AvoRoot(preview) } }
    }
}
