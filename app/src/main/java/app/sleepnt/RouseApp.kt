package app.sleepnt

import android.app.Application
import app.sleepnt.ring.Notifications

class SleepntApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ServiceLocator.init(this)
        Notifications.createChannels(this)
    }
}
