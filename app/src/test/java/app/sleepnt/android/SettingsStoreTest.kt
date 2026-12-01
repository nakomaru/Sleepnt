package app.sleepnt.android

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.sleepnt.data.SettingsStore
import app.sleepnt.model.GameId
import app.sleepnt.model.MissionType
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class SettingsStoreTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Test fun `everything is enabled until switched off`() {
        ctx.getSharedPreferences("settings", 0).edit().clear().commit()
        val s = SettingsStore(ctx)
        assertEquals(MissionType.values().toSet(), s.enabledMissions.value)
        assertEquals(GameId.values().toSet(), s.enabledGames.value)
    }

    @Test fun `switching a mission or game off persists across launches`() {
        ctx.getSharedPreferences("settings", 0).edit().clear().commit()
        val s = SettingsStore(ctx)
        s.setMissionEnabled(MissionType.SHAKE, false)
        s.setGameEnabled(GameId.FLAPPY, false)
        assertFalse(MissionType.SHAKE in s.enabledMissions.value)
        assertFalse(GameId.FLAPPY in s.enabledGames.value)

        val again = SettingsStore(ctx)
        assertFalse(MissionType.SHAKE in again.enabledMissions.value)
        assertTrue(MissionType.MATH in again.enabledMissions.value)
        assertFalse(GameId.FLAPPY in again.enabledGames.value)

        again.setMissionEnabled(MissionType.SHAKE, true)
        assertTrue(MissionType.SHAKE in again.enabledMissions.value)
    }

    @Test fun `the clock format defaults to 24 hours and can change`() {
        ctx.getSharedPreferences("settings", 0).edit().clear().commit()
        val s = SettingsStore(ctx)
        assertTrue(s.use24h.value)
        s.setUse24h(false)
        assertFalse(SettingsStore(ctx).use24h.value)
    }
}
