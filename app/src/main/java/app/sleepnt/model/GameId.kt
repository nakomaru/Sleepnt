package app.sleepnt.model

/**
 * Every quick game that can be used as a wake-up mission. One enum is the single source of truth for
 * what a game is called, how to play it, and what its "goal" number means, so the editor, the
 * unlock shop and the game itself can never disagree.
 *
 * @property goalLabel what the mission's goal number counts (shown in the editor)
 */
enum class GameId(
    val title: String,
    val emoji: String,
    val howTo: String,
    val goalLabel: String,
    val goalDefault: Int,
    val goalRange: IntRange,
) {
    WHACK("Whack-a-Zombie", "🧟", "Tap the zombies as they pop up. Don't tap the sleepers!", "zombies whacked", 10, 4..30),
    ODD_ONE("Odd One Out", "🔍", "One tile is slightly different. Tap it.", "rounds", 5, 2..15),
    NUMBER_ORDER("Number Rush", "🔢", "Tap the numbers in order, 1 up to the last.", "numbers", 9, 5..25),
    NEEDLE("Stop the Needle", "🎯", "Tap when the needle is in the green zone.", "hits", 3, 1..8),
    LIGHTS_OUT("Lights Out", "💡", "Tap a tile to flip it and its neighbors. Turn every light off.", "puzzles", 1, 1..3),
    STROOP("Color Clash", "🎨", "Tap the COLOR of the ink, not what the word says.", "correct answers", 8, 3..20),
    MEMORY_MATCH("Pair Up", "🃏", "Flip cards to find the matching pairs.", "pairs", 6, 3..8),
    REFLEX("Quick Draw", "⚡", "Wait for the signal, then tap as fast as you can. Too early and you lose!", "draws", 3, 1..8),
    WIRES("Fix the Wires", "🔌", "Drag each wire end to the socket of the same color.", "wires", 4, 3..6),
    SWIPE_CARD("Swipe Card", "💳", "Swipe the card through the slot, not too fast and not too slow.", "good swipes", 2, 1..5),
    ASTEROIDS("Asteroid Blaster", "☄️", "Tap the asteroids before they hit the ship.", "asteroids", 12, 5..40),
    CATCH("Fruit Catch", "🍎", "Drag the basket to catch falling fruit. Dodge the rotten ones!", "fruit caught", 12, 5..40),
    FLAPPY("Flappy Bat", "🦇", "Tap to flap. Glide through the gaps.", "gaps passed", 6, 2..20),
    DODGE("Meteor Dodge", "🚀", "Drag your ship and dodge everything that falls.", "seconds survived", 15, 8..60),
    BREAKOUT("Brick Breaker", "🧱", "Drag the paddle to bounce the ball and smash the bricks.", "bricks smashed", 12, 6..30),
    RHYTHM("Beat Tap", "🥁", "Tap in time with the beat. Feel the groove!", "good beats", 8, 4..24),
    TILT("Tilt Maze", "🎱", "Tilt the phone to roll the ball into the hole. (Or drag.)", "holes", 2, 1..5),
    CANNON("Trench Cannon", "💣", "Tap to fire the cannon and stop the invaders before they reach your line.", "invaders stopped", 10, 4..30),
    SURVIVORS("Nightmare Survivors", "🧛", "Move to survive the horde. Your weapons fire on their own. Level up and get stronger!", "seconds survived", 60, 30..180);
}
