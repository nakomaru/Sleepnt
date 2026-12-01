package app.sleepnt.data

import app.sleepnt.domain.SessionState
import app.sleepnt.model.Alarm
import app.sleepnt.model.AlarmConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.DayOfWeek
import java.time.LocalDate

class AlarmRepository(private val db: SleepntDatabase) {

    // ── alarms ──
    fun observeAlarms(): Flow<List<Alarm>> = db.alarms().observeAll().map { rows -> rows.map { it.toAlarm() } }
    suspend fun getAlarms(): List<Alarm> = db.alarms().getAll().map { it.toAlarm() }
    suspend fun getAlarm(id: Long): Alarm? = db.alarms().get(id)?.toAlarm()

    /** Inserts (id == 0) or replaces; returns the stored id. */
    suspend fun save(alarm: Alarm): Long = db.alarms().upsert(alarm.toEntity())
    suspend fun delete(id: Long) { db.alarms().delete(id) }
    suspend fun setEnabled(id: Long, enabled: Boolean) = db.alarms().setEnabled(id, enabled)
    suspend fun setSkipDate(id: Long, date: LocalDate?) = db.alarms().setSkipDate(id, date?.toString())

    // ── sessions ──
    suspend fun getSession(alarmId: Long): SessionState? = db.sessions().get(alarmId)?.decode()
    fun observeSession(alarmId: Long): Flow<SessionState?> = db.sessions().observe(alarmId).map { it?.decode() }
    fun observeSessions(): Flow<List<SessionState>> = db.sessions().observeAll().map { rows -> rows.map { it.decode()!! } }
    suspend fun getSessions(): List<SessionState> = db.sessions().getAll().mapNotNull { it.decode() }
    suspend fun putSession(s: SessionState) =
        db.sessions().upsert(SessionEntity(s.alarmId, AppJson.encodeToString(SessionState.serializer(), s)))
    suspend fun deleteSession(alarmId: Long) = db.sessions().delete(alarmId)

    // ── log ──
    fun observeLog(limit: Int = 200) = db.wakeLog().observeRecent(limit)
    suspend fun log(e: WakeLogEntity) = db.wakeLog().insert(e)
    suspend fun clearLog() = db.wakeLog().clear()

    private fun SessionEntity.decode(): SessionState? =
        runCatching { AppJson.decodeFromString(SessionState.serializer(), json) }.getOrNull()
}

// ── mapping ──

internal fun daysToMask(days: Set<DayOfWeek>): Int = days.fold(0) { acc, d -> acc or (1 shl (d.value - 1)) }
internal fun maskToDays(mask: Int): Set<DayOfWeek> = DayOfWeek.values().filter { mask and (1 shl (it.value - 1)) != 0 }.toSet()

internal fun Alarm.toEntity() = AlarmEntity(
    id = id, hour = hour, minute = minute, daysMask = daysToMask(days), date = date?.toString(),
    enabled = enabled, label = label, skipDate = skipDate?.toString(),
    configJson = AppJson.encodeToString(AlarmConfig.serializer(), config),
)

internal fun AlarmEntity.toAlarm() = Alarm(
    id = id, hour = hour, minute = minute, days = maskToDays(daysMask), date = date?.let(LocalDate::parse),
    enabled = enabled, label = label, skipDate = skipDate?.let(LocalDate::parse),
    // A corrupt/unknown config must never stop an alarm from existing: fall back to defaults.
    config = runCatching { AppJson.decodeFromString(AlarmConfig.serializer(), configJson) }.getOrDefault(AlarmConfig()),
)
