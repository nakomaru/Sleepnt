package app.sleepnt.data

import android.content.Context
import app.sleepnt.model.AlarmConfig
import app.sleepnt.model.GameId
import app.sleepnt.model.MissionType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * App-wide preferences: the template new alarms start from, the clock format, and which missions and
 * games appear when you build an alarm. Everything is on until you switch it off.
 */
class SettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _use24h = MutableStateFlow(prefs.getBoolean(KEY_24H, true))
    val use24h: StateFlow<Boolean> = _use24h
    fun setUse24h(v: Boolean) {
        prefs.edit().putBoolean(KEY_24H, v).apply()
        _use24h.value = v
    }

    /** Settings a new alarm starts with (sound, volume, snooze, wake check …). */
    var defaultConfig: AlarmConfig
        get() = prefs.getString(KEY_DEFAULT, null)
            ?.let { runCatching { AppJson.decodeFromString(AlarmConfig.serializer(), it) }.getOrNull() }
            ?: AlarmConfig()
        set(v) { prefs.edit().putString(KEY_DEFAULT, AppJson.encodeToString(AlarmConfig.serializer(), v)).apply() }

    private val _missions = MutableStateFlow(readNames(KEY_MISSIONS) { MissionType.valueOf(it) } ?: MissionType.values().toSet())
    /** Mission types offered when adding a mission to an alarm. Quick games are switched per game. */
    val enabledMissions: StateFlow<Set<MissionType>> = _missions

    private val _games = MutableStateFlow(readNames(KEY_GAMES) { GameId.valueOf(it) } ?: GameId.values().toSet())
    val enabledGames: StateFlow<Set<GameId>> = _games

    fun setMissionEnabled(type: MissionType, on: Boolean) {
        val next = if (on) _missions.value + type else _missions.value - type
        writeNames(KEY_MISSIONS, next.map { it.name })
        _missions.value = next
    }

    fun setGameEnabled(game: GameId, on: Boolean) {
        val next = if (on) _games.value + game else _games.value - game
        writeNames(KEY_GAMES, next.map { it.name })
        _games.value = next
    }

    private fun <T> readNames(key: String, parse: (String) -> T): Set<T>? =
        prefs.getStringSet(key, null)?.mapNotNull { runCatching { parse(it) }.getOrNull() }?.toSet()

    private fun writeNames(key: String, names: List<String>) = prefs.edit().putStringSet(key, names.toSet()).apply()

    private companion object {
        const val KEY_24H = "use24h"
        const val KEY_DEFAULT = "defaultConfig"
        const val KEY_MISSIONS = "enabledMissions"
        const val KEY_GAMES = "enabledGames"
    }
}
