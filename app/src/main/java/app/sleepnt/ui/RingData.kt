package app.sleepnt.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.sleepnt.ServiceLocator
import app.sleepnt.domain.Phase
import app.sleepnt.domain.SessionState
import app.sleepnt.model.Alarm

/** What an alarm-time screen knows about the alarm it is showing. */
sealed interface RingData {
    data object Loading : RingData
    /** The session is over (or the alarm was deleted): the screen should close itself. */
    data object Gone : RingData
    data class Ready(val alarm: Alarm, val session: SessionState) : RingData
}

/** The alarm plus its *live* session, straight from the database, so the UI always reflects the state machine. */
@Composable
fun rememberRingData(alarmId: Long): RingData {
    var alarm by remember(alarmId) { mutableStateOf<Alarm?>(null) }
    var alarmLoaded by remember(alarmId) { mutableStateOf(false) }
    var session by remember(alarmId) { mutableStateOf<SessionState?>(null) }
    var sessionLoaded by remember(alarmId) { mutableStateOf(false) }

    LaunchedEffect(alarmId) {
        alarm = ServiceLocator.repo.getAlarm(alarmId)
        alarmLoaded = true
    }
    LaunchedEffect(alarmId) {
        ServiceLocator.repo.observeSession(alarmId).collect { session = it; sessionLoaded = true }
    }

    val a = alarm
    val s = session
    return when {
        sessionLoaded && (s == null || s.phase == Phase.DONE) -> RingData.Gone
        alarmLoaded && a == null -> RingData.Gone
        a == null || s == null -> RingData.Loading
        else -> RingData.Ready(a, s)
    }
}
