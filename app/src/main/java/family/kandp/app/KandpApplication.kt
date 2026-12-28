package family.kandp.app

import android.app.Application
import family.kandp.app.care.Reminders
import family.kandp.app.ha.HomeAssistant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class KandpApplication : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val ha by lazy { HomeAssistant(this, scope) }

    override fun onCreate() {
        super.onCreate()
        Reminders(this).schedule()
    }
}
