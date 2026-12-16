package app.avo

import android.app.Application
import app.avo.data.Prefs
import app.avo.data.Secrets
import app.avo.data.Supa

class AvoApp : Application() {
    companion object { lateinit var app: AvoApp }
    override fun onCreate() {
        super.onCreate()
        app = this
        Prefs.init(this)
        Secrets.init(this)
        Supa.init(this)
    }
}
