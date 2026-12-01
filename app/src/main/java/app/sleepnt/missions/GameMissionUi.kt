package app.sleepnt.missions

import androidx.compose.runtime.Composable
import app.sleepnt.ServiceLocator
import app.sleepnt.games.GameParams
import app.sleepnt.games.Games
import app.sleepnt.games.SurvivorsLoadout
import app.sleepnt.model.GameMission

/** A quick game used as a mission: finish it (win) and the mission is done. A loss just offers another go. */
@Composable
fun GameMissionUi(cfg: GameMission, onDone: () -> Unit) {
    GameHost(
        create = { Games.create(cfg.game, GameParams(cfg.goal, cfg.speed, cfg.variant), character = characterId()) },
        title = "${cfg.game.emoji}  ${cfg.game.title}",
        howTo = cfg.game.howTo,
    ) { game ->
        if (game.status == app.sleepnt.games.GameStatus.WON) onDone()
    }
}

/** The Survivors character to use for a run. Missions don't pick one, so they use the default. */
internal fun characterId(): String = SurvivorsLoadout().character.id
