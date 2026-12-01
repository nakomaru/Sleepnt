package app.sleepnt.android

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.sleepnt.ServiceLocator
import app.sleepnt.domain.MissionInstance
import app.sleepnt.domain.Oath
import app.sleepnt.domain.Phase
import app.sleepnt.domain.SessionState
import app.sleepnt.domain.TimerKind
import app.sleepnt.games.*
import app.sleepnt.missions.*
import app.sleepnt.model.*
import app.sleepnt.ui.OathPanel
import app.sleepnt.ui.wake.WakeCheckBody
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class UiTests {
    @get:Rule val compose = createComposeRule()

    @Before fun setUp() { ServiceLocator.reset(ApplicationProvider.getApplicationContext()) }

    // ── helpers ──
    private fun textOf(node: SemanticsNodeInteraction) = node.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    /** Evaluates the arithmetic shown on screen ("12 + 7", "(4 + 9) × 3", "84 ÷ 7 + 3"). */
    private fun eval(expr: String): Int {
        val s = expr.replace('×', '*').replace('÷', '/').replace('−', '-').replace(" ", "")
        var i = 0
        fun peek() = if (i < s.length) s[i] else '\u0000'
        lateinit var addSub: () -> Int
        fun atom(): Int { if (peek() == '(') { i++; val v = addSub(); i++; return v }; val st = i; while (peek().isDigit()) i++; return s.substring(st, i).toInt() }
        fun mulDiv(): Int { var v = atom(); while (peek() == '*' || peek() == '/') { val op = s[i++]; val r = atom(); v = if (op == '*') v * r else v / r }; return v }
        addSub = { var v = mulDiv(); while (peek() == '+' || peek() == '-') { val op = s[i++]; val r = mulDiv(); v = if (op == '+') v + r else v - r }; v }
        return addSub()
    }

    private fun currentProblem(): String = textOf(compose.onNode(hasText("= ?", substring = true))).substringBefore("=").trim()
    private fun tapKey(label: String) = compose.onNode(hasText(label) and hasClickAction()).performClick()
    private fun typeNumber(n: Int) { n.toString().forEach { tapKey(it.toString()) }; tapKey("OK") }

    /** With a manual clock, state changes need a couple of frames to be drawn. */
    private fun settle() = repeat(3) { compose.mainClock.advanceTimeByFrame() }

    // ── math ──
    @Test fun `solving math correctly advances to the end`() {
        val done = AtomicInteger()
        compose.setContent { MaterialTheme { MathMissionUi(MathMission(count = 3), level = 3) { done.incrementAndGet() } } }
        repeat(3) { n ->
            compose.onNodeWithText("Problem ${n + 1} of 3").assertIsDisplayed()
            typeNumber(eval(currentProblem()))
            compose.waitForIdle()
        }
        assertEquals(1, done.get())
    }

    @Test fun `a wrong answer is rejected and the input clears`() {
        val done = AtomicInteger()
        compose.setContent { MaterialTheme { MathMissionUi(MathMission(count = 1), level = 1) { done.incrementAndGet() } } }
        typeNumber(eval(currentProblem()) + 1)
        assertEquals(0, done.get()); compose.onNodeWithText("Problem 1 of 1").assertIsDisplayed()
        typeNumber(eval(currentProblem())); assertEquals(1, done.get())
    }

    @Test fun `backspace edits what you typed`() {
        val done = AtomicInteger()
        compose.setContent { MaterialTheme { MathMissionUi(MathMission(count = 1), level = 1) { done.incrementAndGet() } } }
        val answer = eval(currentProblem())
        tapKey("9"); tapKey("9"); tapKey("⌫"); tapKey("⌫")
        typeNumber(answer); assertEquals(1, done.get())
    }

    // ── mission flow ──
    @Test fun `a chain runs every instance, reports each, then finishes`() {
        val each = AtomicInteger(); val all = AtomicInteger()
        val chain = List(3) { MissionInstance(MathMission(1), 1 + it) }
        compose.setContent { MaterialTheme { MissionFlow(chain, preview = false, fallbackAfterMs = 0, onAllDone = { all.incrementAndGet() }, onInstanceDone = { each.incrementAndGet() }) } }
        repeat(3) { n ->
            compose.onNodeWithText("Mission ${n + 1} of 3", substring = true).assertIsDisplayed()
            typeNumber(eval(currentProblem())); compose.waitForIdle()
        }
        assertEquals(3, each.get()); assertEquals(1, all.get())
    }

    @Test fun `a mission this phone cannot do is swapped for math instead of trapping you`() {
        val all = AtomicInteger()
        // no accelerometer exists in this environment, so Shake can't run
        compose.setContent { MaterialTheme { MissionFlow(listOf(MissionInstance(ShakeMission(), 3)), preview = false, fallbackAfterMs = 0, onAllDone = { all.incrementAndGet() }) } }
        compose.onNodeWithText("isn't available", substring = true).assertIsDisplayed()
        compose.onNodeWithText("math instead", substring = true).assertIsDisplayed()
        repeat(3) { typeNumber(eval(currentProblem())); compose.waitForIdle() }
        assertEquals(1, all.get())
    }

    @Test fun `a voice mission that can't run becomes a typing mission, not math`() {
        // in this environment the microphone permission isn't granted, so voice can't run
        compose.setContent { MaterialTheme { MissionFlow(listOf(MissionInstance(VoiceMission(), 3)), preview = false, fallbackAfterMs = 0, onAllDone = {}) } }
        compose.onNodeWithText("type the sentence instead", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Mission 1 of 1  ·  Typing").assertExists()
        compose.onAllNodesWithText("Solve it").assertCountEquals(0)
    }

    @Test fun `test mode shows the real mission and does not substitute`() {
        compose.setContent { MaterialTheme { MissionFlow(listOf(MissionInstance(ShakeMission(), 3)), preview = true, fallbackAfterMs = 0, onAllDone = {}) } }
        compose.onNodeWithText("Shake it!").assertIsDisplayed()
        compose.onAllNodesWithText("isn't available", substring = true).assertCountEquals(0)
    }

    @Test fun `an I-can't-do-this fallback appears after the timeout`() {
        compose.mainClock.autoAdvance = false
        compose.setContent { MaterialTheme { MissionFlow(listOf(MissionInstance(MemoryMission(), 3)), preview = false, fallbackAfterMs = 5_000, onAllDone = {}) } }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onAllNodesWithText("Can't do this one?", substring = true).assertCountEquals(0)
        compose.mainClock.advanceTimeBy(5_000)
        compose.onNodeWithText("Can't do this one?", substring = true).assertIsDisplayed()
        compose.mainClock.autoAdvance = true // let the clock run normally again for the click
        compose.onNodeWithText("Can't do this one?", substring = true).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Math", substring = true).assertExists() // header changed from "Pattern memory"
        compose.onNodeWithText("Solve it").assertExists()
        compose.onAllNodesWithText("Can't do this one?", substring = true).assertCountEquals(0)
    }

    // ── oath ──
    private fun oathOnScreen(): String = textOf(compose.onNode(hasText("“", substring = true))).trim('“', '”')
    private fun typeOath(s: String) = compose.onNode(hasSetTextAction()).performTextInput(s)

    private fun showOath(sworn: AtomicInteger, config: OathConfig = OathConfig()) {
        compose.setContent { MaterialTheme { OathPanel("Test", config, onSworn = { sworn.incrementAndGet() }, onDismiss = {}) } }
    }

    @Test fun `the oath is accepted when typed exactly, and swearing calls back`() {
        val sworn = AtomicInteger(); showOath(sworn)
        compose.onNodeWithText("I swear").assertIsNotEnabled()
        typeOath(oathOnScreen())
        compose.onNodeWithText("I swear").assertIsEnabled().performClick()
        assertEquals(1, sworn.get())
    }

    @Test fun `small typos in the oath are forgiven but a half-typed or wrong oath is not`() {
        val sworn = AtomicInteger(); showOath(sworn)
        val oath = oathOnScreen()
        typeOath(oath.take(oath.length / 2)); compose.onNodeWithText("I swear").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextClearance(); typeOath("I would like to go back to sleep now please thank you very much indeed")
        compose.onNodeWithText("I swear").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextClearance()
        typeOath(oath.replaceFirst('e', 'a').replaceFirst('o', 'u').lowercase())
        compose.onNodeWithText("I swear").assertIsEnabled()
    }

    @Test fun `every oath shown is different and as long as configured`() {
        val seen = HashSet<String>()
        repeat(5) { seed -> seen += Oath.generate(Random(seed), 24).also { assertTrue(it.split(" ").size >= 24) } }
        assertEquals(5, seen.size)
    }

    // ── wake check screen ──
    private val alarm = Alarm(id = 1, hour = 7, minute = 0, config = AlarmConfig(wakeCheck = WakeCheckConfig(enabled = true, oathBypass = true)))
    private val prompt = SessionState(1, 0, 0, Phase.WAKE_PROMPT, timer = app.sleepnt.domain.PendingTimer(TimerKind.WAKE_CHECK_EXPIRE, System.currentTimeMillis() + 60_000))

    @Test fun `the wake check is one big button and pressing it confirms`() {
        val confirmed = AtomicInteger()
        compose.setContent { MaterialTheme { WakeCheckBody(alarm, prompt, onConfirm = { confirmed.incrementAndGet() }, onBypass = {}) } }
        compose.onNodeWithText("Still awake?").assertIsDisplayed()
        compose.onNodeWithText("I'm awake").performClick()
        assertEquals(1, confirmed.get())
    }

    @Test fun `the wake check offers an oath to skip it`() {
        // (opening the oath dialog itself isn't driven here: a text field inside a dialog window hangs Robolectric's idle
        // detection. The oath logic is covered by the OathPanel tests above.)
        compose.setContent { MaterialTheme { WakeCheckBody(alarm, prompt, onConfirm = {}, onBypass = {}) } }
        compose.onNodeWithText("Skip the wake check with an oath").assertIsDisplayed().assertHasClickAction()
    }

    @Test fun `no oath option is shown when bypass is disabled`() {
        val strict = alarm.copy(config = alarm.config.copy(wakeCheck = alarm.config.wakeCheck.copy(oathBypass = false)))
        compose.setContent { MaterialTheme { WakeCheckBody(strict, prompt, onConfirm = {}, onBypass = {}) } }
        compose.onAllNodesWithText("Skip the wake check with an oath").assertCountEquals(0)
    }

    // ── game host ──
    @Test fun `a game waits for you to start, runs, and offers another go after a loss`() {
        val created = AtomicInteger(); val results = ArrayList<GameStatus>()
        var game: WhackGame? = null
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                GameHost(create = { created.incrementAndGet(); WhackGame(GameParams(10, 8, 0, Random(2))).also { game = it } }, title = "Whack", howTo = "Whack them") { results += it.status }
            }
        }
        compose.onNodeWithText("Whack them").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(3_000)
        assertTrue("nothing runs before Start", game!!.holes.all { it.kind == WhackGame.EMPTY })

        compose.onNodeWithText("Start").performClick()
        compose.mainClock.advanceTimeBy(2_000)
        assertTrue("game is running", game!!.holes.any { it.kind != WhackGame.EMPTY } || game!!.escaped > 0 || game!!.whacked > 0)

        compose.mainClock.advanceTimeBy(60_000) // never tap: zombies escape
        compose.onNodeWithText("Oops!").assertIsDisplayed()
        assertEquals(listOf(GameStatus.LOST), results)

        compose.onNodeWithText("Try again").performClick()
        compose.mainClock.advanceTimeBy(100)
        assertEquals("a fresh game instance", 2, created.get())
        compose.onNodeWithText("Start").assertIsDisplayed()
    }

    @Test fun `survivors level-up cards appear in the host, pausing the game until you pick`() {
        var g: SurvivorsGame? = null
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme { GameHost(create = { SurvivorsGame(GameParams(60, 3, 0, Random(4))).also { g = it } }, title = "Survive", howTo = "Run!") {} }
        }
        compose.onNodeWithText("Start").performClick()
        compose.mainClock.advanceTimeBy(500)
        g!!.debugGiveXp(9f)
        compose.mainClock.advanceTimeBy(200)
        compose.onNodeWithText("Level up! Pick one").assertIsDisplayed()
        val clockBefore = g!!.clock
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals("paused", clockBefore, g!!.clock, 0.001f)
        compose.onAllNodes(hasClickAction() and hasText("→", substring = true) or hasClickAction() and hasText("New:", substring = true))[0].performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onAllNodesWithText("Level up! Pick one").assertCountEquals(0)
        compose.mainClock.advanceTimeBy(1_000); assertTrue(g!!.clock > clockBefore)
    }

    /** Wins 0.2 s after it starts, no input needed. */
    private class InstantWin : BaseGame(GameParams(1, 3, 0, Random(1))) {
        override val hud get() = "instant"
        override fun step(dt: Float) { if (time > 0.2f) win() }
        override fun draw(scene: Scene) { scene.rect(0f, 0f, 10f, 10f, Pal.WHITE) }
        override fun pointerDown(x: Float, y: Float) {}
    }

    @Test fun `the host reports a win to its caller and shows a congratulation`() {
        val results = ArrayList<GameStatus>()
        compose.mainClock.autoAdvance = false
        compose.setContent { MaterialTheme { GameHost(create = { InstantWin() }, title = "T", howTo = "H") { results += it.status } } }
        compose.onNodeWithText("Start").performClick()
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(listOf(GameStatus.WON), results)
        compose.onNodeWithText("Nice!", substring = true).assertIsDisplayed()
    }

    // ── mission editors render for every mission and game ──
    @Test fun `the editor dialog opens for every mission type and every game`() {
        val all = MissionType.values().filter { it != MissionType.GAME }.map { defaultMission(it) } + GameId.values().map { GameMission(it) }
        var current by androidx.compose.runtime.mutableStateOf<MissionConfig>(all.first())
        compose.setContent { MaterialTheme { app.sleepnt.ui.edit.MissionEditorDialog(current, onDismiss = {}, onSave = {}) } }
        for (m in all) {
            current = m; compose.waitForIdle()
            compose.onNodeWithText("Done").assertIsDisplayed()
        }
    }
}
