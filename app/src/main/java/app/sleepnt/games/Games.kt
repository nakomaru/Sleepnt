package app.sleepnt.games

import app.sleepnt.model.GameId

/** Builds the right simulation for a [GameId]. */
object Games {
    fun create(id: GameId, params: GameParams, character: String = "nora"): MiniGame = when (id) {
        GameId.WHACK -> WhackGame(params)
        GameId.FLAPPY -> FlappyGame(params)
        GameId.BREAKOUT -> BreakoutGame(params)
        GameId.CANNON -> CannonGame(params)
        GameId.CATCH -> CatchGame(params)
        GameId.DODGE -> DodgeGame(params)
        GameId.RHYTHM -> RhythmGame(params)
        GameId.WIRES -> WiresGame(params)
        GameId.SWIPE_CARD -> SwipeCardGame(params)
        GameId.ASTEROIDS -> AsteroidsGame(params)
        GameId.LIGHTS_OUT -> LightsOutGame(params)
        GameId.ODD_ONE -> OddOneGame(params)
        GameId.STROOP -> StroopGame(params)
        GameId.NUMBER_ORDER -> NumberOrderGame(params)
        GameId.MEMORY_MATCH -> MemoryMatchGame(params)
        GameId.TILT -> TiltGame(params)
        GameId.REFLEX -> ReflexGame(params)
        GameId.NEEDLE -> NeedleGame(params)
        GameId.SURVIVORS -> SurvivorsGame(params, SurvivorsLoadout(Characters.byId(character)))
    }
}
