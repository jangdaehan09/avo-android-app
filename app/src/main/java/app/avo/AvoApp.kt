package app.avo

import android.app.Application
import app.avo.data.Prefs
import app.avo.data.Secrets
import app.avo.data.Supa

class AvoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        Secrets.init(this)
        Supa.init(this)
    }
}
