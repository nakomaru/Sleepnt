package app.sleepnt.android

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.sleepnt.ServiceLocator
import app.sleepnt.games.*
import app.sleepnt.missions.GameHost
import app.sleepnt.missions.MathMissionUi
import app.sleepnt.model.*
import app.sleepnt.ui.OathPanel
import app.sleepnt.ui.arcade.GamesScreen
import app.sleepnt.ui.edit.AlarmEditScreen
import app.sleepnt.ui.list.AlarmListScreen
import app.sleepnt.ui.theme.SleepntTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import kotlin.random.Random

/**
 * Renders real screens to PNG for the store listing (and as a visual smoke test: if a screen
 * throws while composing, this fails). Output: build/screenshots, copy to fastlane/ when happy.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotTests {
    @get:Rule val compose = createComposeRule()

    private val outDir = File(System.getProperty("sleepnt.screenshots", "build/screenshots")).apply { mkdirs() }

    private fun shot(name: String) {
        compose.waitForIdle()
        val bmp = compose.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(outDir, "$name.png")).use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun init() { ServiceLocator.reset(ApplicationProvider.getApplicationContext()) }

    @Test fun mathMission() {
        init()
        compose.setContent { SleepntTheme { MathMissionUi(MathMission(count = 3), 3) {} } }
        shot("math")
    }

    @Test fun oath() {
        init()
        compose.setContent { SleepntTheme { OathPanel("This alarm is guarded", OathConfig(), {}, {}) } }
        shot("oath")
    }

    @Test fun gamesTab() {
        init()
        compose.setContent { SleepntTheme { GamesScreen({}, {}) } }
        shot("games")
    }

    @Test fun alarmList() {
        init()
        runBlocking {
            val c = ServiceLocator.controller
            c.save(Alarm(hour = 6, minute = 30, days = java.time.DayOfWeek.values().take(5).toSet(), label = "Work", config = AlarmConfig(
                missions = MissionPlan(listOf(MissionStep(ShakeMission(), 1, 2), MissionStep(GameMission(GameId.WHACK), 2, 3), MissionStep(MathMission(), 3, 1, 4))),
                wakeCheck = WakeCheckConfig(enabled = true, delayMinutes = 5), guard = GuardConfig(30),
            )))
            c.save(Alarm(hour = 9, minute = 0, days = setOf(java.time.DayOfWeek.SATURDAY, java.time.DayOfWeek.SUNDAY), label = "Weekend",
                config = AlarmConfig(missions = MissionPlan(listOf(MissionStep(GameMission(GameId.SURVIVORS, goal = 45))))), ))
            c.save(Alarm(hour = 7, minute = 15, label = "Flight", enabled = false, config = AlarmConfig(snooze = SnoozeConfig(enabled = false))))
        }
        compose.setContent { SleepntTheme { AlarmListScreen({ _, _ -> }, {}) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Weekend", substring = true).fetchSemanticsNodes().isNotEmpty() } // Room answers off the main thread
        shot("alarms")
    }

    @Test fun missionsTab() {
        init()
        compose.setContent { SleepntTheme { app.sleepnt.ui.missions.MissionsScreen() } }
        shot("missions")
    }

    @Test fun settingsMenu() {
        init()
        compose.setContent { SleepntTheme { app.sleepnt.ui.settings.SettingsScreen({}, {}, {}, {}) } }
        shot("settings")
    }

    @Test fun appearancePage() {
        init()
        compose.setContent { SleepntTheme { app.sleepnt.ui.settings.AppearanceScreen({}) } }
        shot("appearance")
    }

    @Test fun survivorsMidRun() {
        init()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            SleepntTheme {
                GameHost(
                    create = {
                        val g = SurvivorsGame(GameParams(60, 3, 0, Random(11)))
                        var t = 0f
                        while (t < 24f) {
                            g.offers?.let { g.choose(0) }
                            var fx = 0f; var fy = 0f
                            for (e in g.enemies) { val dx = g.playerX - e.x; val dy = g.playerY - e.y; val d = kotlin.math.hypot(dx, dy).coerceAtLeast(.5f); if (d < 45f) { fx += dx * (45f - d) / (d * d); fy += dy * (45f - d) / (d * d) } }
                            g.steer(if (fx == 0f && fy == 0f) 1f else fx, if (fx == 0f && fy == 0f) .3f else fy)
                            g.update(1f / 60); t += 1f / 60
                        }
                        g
                    },
                    title = "Nightmare Survivors", howTo = "Move to survive.",
                ) {}
            }
        }
        compose.onNodeWithText("Start").performClick()
        compose.mainClock.advanceTimeBy(400)
        shot("survivors")
    }
}

/** The mission-chain editor is long; render it in a very tall viewport so the whole chain shows. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp-xxhdpi")
class EditorScreenshotTest {
    @get:Rule val compose = createComposeRule()
    private val outDir = File(System.getProperty("sleepnt.screenshots", "build/screenshots")).apply { mkdirs() }

    @Test fun missionChainEditor() {
        ServiceLocator.reset(ApplicationProvider.getApplicationContext())
        ServiceLocator.settings.defaultConfig = AlarmConfig(
            missions = MissionPlan(listOf(MissionStep(ShakeMission(), 1, 2), MissionStep(GameMission(GameId.WHACK), 3, 1, 4), MissionStep(MathMission(), 2, 3))),
            wakeCheck = WakeCheckConfig(enabled = true),
            guard = GuardConfig(30),
        )
        compose.setContent { SleepntTheme { AlarmEditScreen(onClose = {}) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Wake-up missions").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        val bmp = compose.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(outDir, "editor_full.png")).use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
