# Sleepn't: design

Kotlin · Jetpack Compose · Room · CameraX + ZXing · min SDK 26 · target SDK 36 · Gradle 9.9 / AGP 9.5 / Kotlin 2.4

## 1. Principles

1. **Ringing beats everything.** A missed alarm is the one unforgivable bug.
2. **Fail open, never fail silent.** A mission that can't run (no sensor, permission revoked, reference photo gone) is replaced by math. An unplayable music file falls back to the system alarm tone.
3. **Inconvenient, not impossible.** Android won't let an app block the power button or uninstalls. We raise the cost of going back to sleep; we don't pretend to be a lock.
4. **State survives death.** A ringing alarm lives in the database, not in memory, so a process kill or reboot resumes it.
5. **Pure core, thin shell.** Decisions (when it rings, what snooze does, is this answer right, how a game plays) are plain Kotlin with no Android imports and are unit-tested on a laptop.
6. **No network, ever.** Enforced by the manifest (`tools:node="remove"`), a unit test and `scripts/verify-fdroid.sh`.

## 2. Architecture

```
 UI (Compose, bottom tabs): Alarms · Missions · Games · History · Settings. Editor, ring, wake check and game screens open above the tabs.
        │ intents (snooze, missions done, "I'm awake", oath)
        ▼
 AlarmManager ─▶ AlarmReceiver ─▶ SessionCoordinator ──effects──▶ AlarmService (foreground)
 (setAlarmClock + exact timers)    (mutex, persists first)           sound · vibration · volume · wake lock
                                         │ pure
                                   SessionMachine (state, event) → (state′, effects)
 Room: alarms · sessions · wake_log        SharedPreferences: settings, progress (JSON)
```

* `domain/`: `NextTrigger` (DST-safe), `SnoozePolicy`, `Guard`, `VolumeMath`, `SessionMachine`, `MissionQueue`, `Oath`, `TextSimilarity`, `ImageSignature`, `CodeDecoder` (ZXing), mission trackers.
* `games/`: every game is a pure simulation that draws into a `Scene` (rects, circles, lines, emoji text). One Compose canvas (`GameHost`) renders any of them, so games are unit-tested headless with bots.
* * `SessionCoordinator` is the only place events become actions. One mutex serializes UI taps and timer broadcasts.

### Alarm session state machine

```
 FIRE ▶ RINGING ──snooze──▶ SNOOZED ──timer──▶ RINGING
          │ ╲──ring timeout──▶ PAUSED ──timer──▶ RINGING   (retries exhausted ⇒ DONE: missed)
          └─ missions done ─▶ WAKE_WAIT ─delay─▶ WAKE_PROMPT ─button─▶ next check … ▶ DONE ✔
              (no wake check ⇒ DONE ✔)                 └─ window expires ─▶ RINGING (no snooze, +1 difficulty)
   WAKE_WAIT / WAKE_PROMPT ──oath──▶ DONE ✔
```

## 3. Missions

A **step** is a mission + repeats + difficulty (1–5) + optional ramp. `MissionQueue` expands steps into instances, adds escalation (snoozes + missed wake checks), orders them (**in order / easy-to-hard with random ties / shuffled / one random step**), then `atDifficulty` tunes each (shakes ×0.5…×3.5, harder math levels, longer phrases, game speed and goal…). Pass/fail missions (scan *the* code) don't scale.

Core missions: math, typing, shake, steps, light, QR/barcode (ZXing), voice (on-device `SpeechRecognizer`), photo match (luma-grid correlation + color histogram), pattern memory. Safety nets: unavailable ⇒ math fallback; an "I can't do this" button after N minutes; permissions requested when adding a mission, never at ring time; a test button for every step.

## 4. Games

19 games (`GameId`): Whack-a-Zombie, Odd One Out, Number Rush, Stop the Needle, Lights Out, Color Clash, Pair Up, Quick Draw, Fix the Wires, Swipe Card, Asteroid Blaster, Fruit Catch, Flappy Bat, Meteor Dodge, Brick Breaker, Beat Tap, Tilt Maze, Trench Cannon, **Nightmare Survivors**.

Every game has a loss condition, so a sleepy tap can't skip it; each is tested with a bot that wins and one that loses.

**Nightmare Survivors** is a survivor-roguelite: virtual stick, auto-firing weapons (7), passives (8), XP gems, level-up choices (3 cards, slot limits, max levels), pickups (heal, magnet, bomb), swarms, 3 stages with their own monsters and a boss at 55% of the run, revival. No permanent progression: every character, weapon, stage and game is available from the start. The only choices are the ones you make in the Survivors options.

## 5. Guard and oath

`GuardConfig(minutes, oathBypass)`: within N minutes of ringing, an alarm can't be edited, disabled, deleted or skipped. `Oath.generate` builds a fresh sentence of at least N words from clauses; `Oath.accepts` forgives typos (character similarity ≥ threshold *and* at most ~15% of words wrong). It's a plain text field, so keyboard dictation works. The same oath skips pending wake checks.

## 6. Battery and reliability

* **Idle cost is zero:** no service, no polling, no periodic work. Only `AlarmManager` entries (`setAlarmClock` for real alarms, exact-while-idle timers for internal events).
* The foreground service exists only while ringing or running a wake check; wake locks are bounded; the volume enforcer polls (1×/0.5 s) only while ringing, and a ContentObserver handles the common case.
* Sensors and the camera are active only while their mission is on screen; camera analysis is throttled (~6 fps); game loops run only while the screen is resumed.
* Reboot / time / zone / app update re-arm everything; an alarm missed while powered off rings late if within 30 minutes.
* Known gaps: no Direct Boot (an alarm due between reboot and first unlock rings after unlock); aggressive OEM task killers can still kill the app (the checklist links the fix); a dead phone can't ring.

## 7. Verification status

| | |
|---|---|
| `./gradlew testDebugUnitTest` | ✅ 228 tests: pure logic (scheduling incl. DST, state machine, queue, oath, every game with bots, Survivors balance and rules, economy); **Robolectric** against real Android framework code (Room, AlarmManager, coordinator end-to-end, service start intents, notifications, reboot/restore); **Compose UI tests** (mission screens, oath panel, game host, editors); F-Droid guardrails (no network permission, no Google classes, icons) |
| Mutation check | ✅ injecting two bugs into the coordinator/state machine made 3 tests fail |
| `lintDebug` | ✅ 0 errors |
| `assembleBeta`, `assembleRelease` (R8) | ✅ build; `scripts/verify-fdroid.sh` passes on both |
| **On a real device or emulator** | ❌ **not done** (no KVM in the build environment). Not exercised: actual audio playback and fade, vibration, the full-screen alarm over a lock screen, camera and speech recognition, real sensors, OEM battery killers, the R8 build at runtime |

Known test-environment limit: Robolectric doesn't run the service, so a stop-then-start ordering race fixed in the coordinator is reasoned, not tested.

## 8. Not built yet

Direct Boot; NFC-tag and GPS-geofence missions; a stronger photo-match anti-spoof signal (pointing the camera at the reference photo on another screen currently passes); widgets/tiles; alarm export/import; localization (strings are inline); an accessibility audit of the games; Gradle dependency verification metadata.
