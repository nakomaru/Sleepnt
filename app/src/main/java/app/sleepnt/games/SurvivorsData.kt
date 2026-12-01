package app.sleepnt.games

import kotlinx.serialization.Serializable

/** Auto-firing weapons. Each can be upgraded to level 5 during a run. */
enum class WeaponId(val title: String, val emoji: String, val blurb: String) {
    MISSILE("Dream Bolt", "✨", "Fires glowing bolts at the nearest nightmares."),
    WHIP("Pillow Whip", "🪢", "Slashes everything in front of you."),
    GARLIC("Garlic Aura", "🧄", "A stinky aura hurts everything close to you."),
    AXE("Lucky Axe", "🪓", "Lobs axes in a high arc. They go through everything."),
    LIGHTNING("Night Lightning", "⚡", "Strikes random enemies from above."),
    BOOKS("Bedtime Stories", "📖", "Heavy books orbit around you."),
    HOLY_WATER("Holy Water", "💧", "Splashes puddles that burn what stands in them."),
}

/** Passive boosts, also upgradable to level 5 during a run. */
enum class PassiveId(val title: String, val emoji: String, val blurb: String) {
    MIGHT("Spinach", "💪", "+12% damage per level"),
    SWIFT("Slippers", "🥿", "+8% move speed per level"),
    VITALITY("Hearty Soup", "🍲", "+20 max health per level"),
    REGEN("Warm Milk", "🥛", "Recover health over time"),
    MAGNET("Magnet", "🧲", "+30% pickup range per level"),
    HASTE("Espresso", "☕", "-8% weapon cooldowns per level"),
    AREA("Stretching", "🤸", "+10% weapon size per level"),
    ARMOR("Thick Blanket", "🛏️", "Take 1 less damage per level"),
}

enum class EnemyKind(
    val emoji: String,
    val hp: Float,
    val speed: Float,
    val damage: Float,
    val xp: Int,
    val radius: Float,
    val ranged: Boolean = false,
    val boss: Boolean = false,
) {
    ZOMBIE("🧟", 12f, 9f, 7f, 1, 3.6f),
    BAT("🦇", 5f, 20f, 4f, 1, 2.6f),
    SKELETON("💀", 9f, 13f, 6f, 1, 3.2f),
    BRUTE("🧌", 55f, 7f, 14f, 4, 5.5f),
    VAMPIRE("🧛", 18f, 11f, 6f, 3, 3.6f, ranged = true),
    GHOST("👻", 14f, 12f, 7f, 2, 3.4f),
    WOLF("🐺", 10f, 24f, 6f, 2, 3.2f),
    NIGHTMARE("👹", 320f, 8f, 16f, 40, 8f, boss = true),
    COUNT("🧛", 280f, 10f, 14f, 40, 8f, ranged = true, boss = true),
    GRIM("☠️", 360f, 9f, 18f, 40, 8f, boss = true),
}

class SpawnEntry(val fromSeconds: Float, val kind: EnemyKind, val weight: Int)

class StageDef(
    val id: Int,
    val name: String,
    val emoji: String,
    val blurb: String,
    val background: Int,
    val spawns: List<SpawnEntry>,
    val boss: EnemyKind,
)

object Stages {
    val all: List<StageDef> = listOf(
        StageDef(
            0, "Haunted Bedroom", "🛏️", "Zombies under the bed, bats in the curtains.", 0xFF1D1730.toInt(),
            listOf(
                SpawnEntry(0f, EnemyKind.ZOMBIE, 10), SpawnEntry(0f, EnemyKind.BAT, 4),
                SpawnEntry(12f, EnemyKind.SKELETON, 4), SpawnEntry(30f, EnemyKind.BRUTE, 2),
            ),
            EnemyKind.NIGHTMARE,
        ),
        StageDef(
            1, "Crypt of Naps", "⚰️", "Vampires, skeletons, and a very long coffin queue.", 0xFF2A1218.toInt(),
            listOf(
                SpawnEntry(0f, EnemyKind.SKELETON, 8), SpawnEntry(0f, EnemyKind.BAT, 5),
                SpawnEntry(10f, EnemyKind.VAMPIRE, 3), SpawnEntry(25f, EnemyKind.BRUTE, 2),
            ),
            EnemyKind.COUNT,
        ),
        StageDef(
            2, "Moonlit Graveyard", "🪦", "Wolves howl, ghosts drift, and the moon is watching.", 0xFF0F2320.toInt(),
            listOf(
                SpawnEntry(0f, EnemyKind.ZOMBIE, 8), SpawnEntry(0f, EnemyKind.WOLF, 4),
                SpawnEntry(10f, EnemyKind.GHOST, 3), SpawnEntry(20f, EnemyKind.VAMPIRE, 3), SpawnEntry(35f, EnemyKind.BRUTE, 3),
            ),
            EnemyKind.GRIM,
        ),
    )
    fun byId(id: Int): StageDef = all.firstOrNull { it.id == id } ?: all[0]
}

class Character(
    val id: String,
    val name: String,
    val emoji: String,
    val blurb: String,
    val startWeapon: WeaponId,
    val hpMul: Float = 1f,
    val mightMul: Float = 1f,
    val speedMul: Float = 1f,
    val cooldownMul: Float = 1f,
    val areaMul: Float = 1f,
)

object Characters {
    val all: List<Character> = listOf(
        Character("nora", "Nora Nightgown", "👧", "A wide-eyed dreamer with a knack for glowing bolts.", WeaponId.MISSILE),
        Character("snoozealot", "Sir Snoozealot", "🛡️", "Slow to wake, hard to kill. +25% health, starts with Garlic.", WeaponId.GARLIC, hpMul = 1.25f),
        Character("insomnia", "Dr. Insomnia", "🧪", "Hasn't slept in days. -15% cooldowns, starts with Lightning.", WeaponId.LIGHTNING, cooldownMul = 0.85f),
        Character("luna", "Luna Moonwalker", "🌙", "Sleepwalks right through danger. +20% size, starts with Holy Water.", WeaponId.HOLY_WATER, areaMul = 1.2f),
        Character("coffee", "Captain Coffee", "☕", "Wired. +15% speed, starts with the Lucky Axe.", WeaponId.AXE, speedMul = 1.15f),
        Character("jammies", "Indiana Jammies", "🤠", "Fortune and glory before breakfast. +10% damage, starts with the Whip.", WeaponId.WHIP, mightMul = 1.1f),
    )
    fun byId(id: String): Character = all.firstOrNull { it.id == id } ?: all[0]
}

/** The character a run starts with. Every character is available from the start. */
class SurvivorsLoadout(val character: Character = Characters.byId("nora")) {
    val hpMul = character.hpMul
    val mightMul = character.mightMul
    val speedMul = character.speedMul
    val magnetMul = 1f
    val xpMul = 1f
    val cooldownMul = character.cooldownMul
    val areaMul = character.areaMul
}

/** What a finished run produced, for the history. */
data class RunSummary(val seconds: Int, val kills: Int, val level: Int, val won: Boolean, val bossKilled: Boolean)

/** Implemented by games that pause for an in-game choice (Survivors level-ups). */
interface LevelUpGame : MiniGame {
    val offers: List<Offer>?
    fun choose(index: Int)
}

sealed interface Offer {
    val title: String
    val blurb: String
    val emoji: String

    data class Weapon(val id: WeaponId, val newLevel: Int) : Offer {
        override val title get() = if (newLevel == 1) "New: ${id.title}" else "${id.title} → Lv $newLevel"
        override val blurb get() = id.blurb
        override val emoji get() = id.emoji
    }

    data class Passive(val id: PassiveId, val newLevel: Int) : Offer {
        override val title get() = if (newLevel == 1) "New: ${id.title}" else "${id.title} → Lv $newLevel"
        override val blurb get() = id.blurb
        override val emoji get() = id.emoji
    }

    data object Heal : Offer {
        override val title get() = "Roast Chicken"
        override val blurb get() = "Restore 40% of your health."
        override val emoji get() = "🍗"
    }
}
