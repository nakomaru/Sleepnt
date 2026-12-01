package app.sleepnt

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.sleepnt.ui.AppNav
import app.sleepnt.ui.theme.SleepntTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Cheap self-heal: make sure AlarmManager matches the database every time the app is opened.
        ServiceLocator.appScope.launch { ServiceLocator.controller.rescheduleAll() }
        setContent { SleepntTheme { AppNav() } }
    }
}
