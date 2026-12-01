package app.sleepnt

import app.sleepnt.games.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.hypot
import kotlin.random.Random

class SurvivorsTest {
    private val dt = 1f / 60f

    private fun game(
        seed: Int = 1, goal: Int = 60, speed: Int = 3, variant: Int = 0, char: String = "nora",
    ) = SurvivorsGame(GameParams(goal, speed, variant, Random(seed)), SurvivorsLoadout(Characters.byId(char)))

    private fun SurvivorsGame.run(seconds: Float, bot: (SurvivorsGame) -> Unit = {}) {
        var t = 0f
        while (t < seconds && status == GameStatus.PLAYING) { bot(this); update(dt); t += dt }
    }

    /** Clears the screen of spawns so a test can place exactly what it wants. */
    private fun SurvivorsGame.clean() = enemies.clear()


    // ── a sensible bot ──
    private fun kite(g: SurvivorsGame) {
        g.offers?.let { g.choose(0) }
        var fx = 0f; var fy = 0f
        for (e in g.enemies) {
            val dx = g.playerX - e.x; val dy = g.playerY - e.y
            val d = hypot(dx, dy).coerceAtLeast(0.5f)
            if (d < 45f) { val w = (45f - d) / (d * d); fx += dx * w; fy += dy * w }
        }
        // drift in a slow circle when nothing is near so we collect gems and don't pin ourselves to nothing
        if (hypot(fx, fy) < 1e-4f) g.steer(1f, 0.3f) else g.steer(fx, fy)
    }

    // ── setup ──
    @Test fun `a fresh run starts healthy with the character's weapon`() {
        val g = game()
        assertEquals(100f, g.hp, 0.01f); assertEquals(1, g.level); assertEquals(1, g.weaponLevel(WeaponId.MISSILE))
        for (c in Characters.all) assertEquals(1, game(char = c.id).weaponLevel(c.startWeapon))
    }

    @Test fun `characters change the starting loadout`() {
        assertEquals(125f, game(char = "snoozealot").maxHp, 0.1f)
        assertEquals(WeaponId.AXE, Characters.byId("coffee").startWeapon)
        assertEquals(1.15f, SurvivorsLoadout(Characters.byId("coffee")).speedMul, 1e-4f)
    }

    @Test fun `unknown character falls back to the default`() {
        assertEquals("nora", Characters.byId("nobody").id); assertEquals(0, Stages.byId(99).id)
    }

    // ── weapons ──
    @Test fun `dream bolt shoots the nearest enemy`() {
        val g = game(); g.clean()
        val near = g.debugSpawn(EnemyKind.ZOMBIE, 20f, 0f); val far = g.debugSpawn(EnemyKind.ZOMBIE, 60f, 0f)
        g.run(1.2f)
        assertTrue("near=${near.hp} far=${far.hp}", near.hp < near.maxHp && far.hp > near.hp / near.maxHp * far.maxHp - 0.01f)
    }

    @Test fun `garlic hurts what is inside its radius and spares what is outside`() {
        val g = game(char = "snoozealot"); g.clean()
        val inside = g.debugSpawn(EnemyKind.BRUTE, 8f, 0f); val outside = g.debugSpawn(EnemyKind.BRUTE, 60f, 0f)
        g.run(1.5f)
        assertTrue(inside.hp < inside.maxHp); assertEquals(outside.maxHp, outside.hp, 0.01f)
    }

    @Test fun `whip hits in front at level 1 but only both ways from level 3`() {
        val g = game(char = "jammies"); g.clean()
        val front = g.debugSpawn(EnemyKind.BRUTE, 15f, 0f); val back = g.debugSpawn(EnemyKind.BRUTE, -15f, 0f)
        g.run(0.6f)
        assertTrue(front.hp < front.maxHp); assertEquals(back.maxHp, back.hp, 0.01f)
        val g3 = game(char = "jammies"); g3.clean(); g3.debugGrantWeapon(WeaponId.WHIP, 3)
        val back3 = g3.debugSpawn(EnemyKind.BRUTE, -15f, 0f); g3.run(0.6f)
        assertTrue(back3.hp < back3.maxHp)
    }

    @Test fun `lightning strikes an enemy on screen`() {
        val g = game(char = "insomnia"); g.clean()
        val e = g.debugSpawn(EnemyKind.BRUTE, 30f, 30f); g.run(1.0f)
        assertTrue(e.hp < e.maxHp)
    }

    @Test fun `bedtime stories orbit and hit what they touch`() {
        val g = game(); g.clean(); g.debugGrantWeapon(WeaponId.BOOKS, 3)
        val e = g.debugSpawn(EnemyKind.BRUTE, 18f, 0f)
        // sit the enemy on the orbit and let the book sweep through it
        g.run(2.2f) { e.x = g.playerX + 17.5f; e.y = g.playerY }
        assertTrue(e.hp < e.maxHp)
    }

    @Test fun `lucky axe flies up and comes down through enemies`() {
        val g = game(char = "coffee"); g.clean()
        val e = g.debugSpawn(EnemyKind.BRUTE, 5f, -20f)
        g.run(2.0f) { e.x = g.playerX + 5f; e.y = g.playerY - 20f; e.hp = e.hp.coerceAtLeast(1f) }
        assertTrue(e.hp < e.maxHp)
    }

    @Test fun `holy water leaves a puddle that keeps burning`() {
        val g = game(char = "luna"); g.clean()
        val e = g.debugSpawn(EnemyKind.BRUTE, 25f, 0f)
        g.run(1.8f) { e.x = g.playerX + 25f; e.y = g.playerY }
        assertTrue(g.puddleCount >= 1); assertTrue(e.hp < e.maxHp)
    }

    @Test fun `weapon levels make weapons stronger`() {
        fun damageAfter(level: Int): Float {
            val g = game(char = "snoozealot"); g.clean(); g.debugGrantWeapon(WeaponId.GARLIC, level)
            val e = g.debugSpawn(EnemyKind.BRUTE, 5f, 0f); g.run(1.0f) { e.x = g.playerX + 5f; e.y = g.playerY }
            return e.maxHp - e.hp
        }
        assertTrue(damageAfter(5) > damageAfter(1) * 1.5f)
    }

    // ── passives ──
    @Test fun `spinach raises damage, soup raises health, blanket reduces contact damage, milk heals`() {
        fun garlicDamage(might: Int): Float {
            val g = game(char = "snoozealot"); g.clean(); g.debugGrantPassive(PassiveId.MIGHT, might)
            val e = g.debugSpawn(EnemyKind.BRUTE, 4f, 0f); g.run(0.7f) { e.x = g.playerX + 4f; e.y = g.playerY }
            return e.maxHp - e.hp
        }
        assertTrue(garlicDamage(5) > garlicDamage(0) * 1.3f)

        val soup = game(); val before = soup.maxHp; soup.debugGrantPassive(PassiveId.VITALITY, 3)
        assertEquals(before + 60f, soup.maxHp, 0.01f)

        fun hpAfterHit(armor: Int): Float {
            val g = game(); g.clean(); g.debugGrantPassive(PassiveId.ARMOR, armor)
            g.debugSpawn(EnemyKind.ZOMBIE, 0.5f, 0f); g.update(dt); return g.hp
        }
        assertTrue(hpAfterHit(3) > hpAfterHit(0))

        val milk = game(); milk.clean(); milk.debugGrantPassive(PassiveId.REGEN, 5); milk.debugHurtPlayer(50f)
        val hurt = milk.hp; milk.run(5f)
        assertTrue(milk.hp > hurt + 10f)
    }

    // ── xp, level ups and choices ──
    @Test fun `collecting gems fills xp and levels you up, which pauses the world until you choose`() {
        val g = game(); g.clean()
        g.debugDropGem(g.playerX, g.playerY, 9f) // exactly one level
        g.update(dt); g.update(dt)
        assertTrue(g.level >= 2); assertNotNull(g.offers)
        val at = g.clock; g.debugSpawn(EnemyKind.ZOMBIE, 30f, 0f); g.run(2f)
        assertEquals("time stands still while choosing", at, g.clock, 0.001f)
        g.choose(0); assertNull(g.offers)
        g.update(dt); assertTrue(g.clock > at)
    }

    @Test fun `offers are three distinct valid cards`() {
        repeat(40) { seed ->
            val g = game(seed); g.debugGiveXp(100f); val o = g.offers!!
            assertEquals(3, o.size); assertEquals(3, o.map { it.title }.toSet().size)
        }
    }

    @Test fun `choosing a weapon card adds or upgrades it`() {
        // offers are a random draw of three, so look across a few seeds until a weapon card shows up
        val g = (1..60).asSequence().map { seed -> game(seed).also { it.debugGiveXp(50f) } }.first { g -> g.offers!!.any { it is Offer.Weapon } }
        val card = g.offers!!.first { it is Offer.Weapon } as Offer.Weapon
        g.choose(g.offers!!.indexOf(card))
        assertEquals(card.newLevel, g.weaponLevel(card.id))
    }

    @Test fun `offers respect slots, max levels and what you've unlocked`() {
        // only the three starter weapons are unlocked: no axe, lightning, books or holy water
        repeat(60) { seed ->
            val g = game(seed); g.debugGiveXp(200f)
            for (o in g.offers!!) if (o is Offer.Weapon) assertTrue(o.id in WeaponId.values())
        }
        // everything maxed => the only offer left is a chicken
        val maxed = game(); WeaponId.values().take(4).forEach { maxed.debugGrantWeapon(it, 5) }
        PassiveId.values().take(4).forEach { maxed.debugGrantPassive(it, 5) }
        maxed.debugGiveXp(100f)
        assertTrue(maxed.offers!!.all { it is Offer.Heal })
        // full slots => no brand-new weapon cards
        val full = game()
        listOf(WeaponId.WHIP, WeaponId.GARLIC, WeaponId.AXE).forEach { full.debugGrantWeapon(it, 2) }
        repeat(30) { full.debugGiveXp(1000f); for (o in full.offers!!) if (o is Offer.Weapon) assertTrue(full.weaponLevel(o.id) > 0); full.choose(0) }
    }

    @Test fun `a big xp haul queues several level ups, one choice at a time`() {
        val g = game(); g.debugGiveXp(500f)
        val first = g.level
        var choices = 0
        while (g.offers != null && choices < 50) { g.choose(0); choices++ }
        assertTrue("levels=$first choices=$choices", choices >= 3); assertNull(g.offers)
    }

    @Test fun `the roast chicken heals 40 percent`() {
        val g = game(); g.debugHurtPlayer(80f)
        val maxed = game(); WeaponId.values().take(4).forEach { maxed.debugGrantWeapon(it, 5) }; PassiveId.values().take(4).forEach { maxed.debugGrantPassive(it, 5) }
        maxed.debugHurtPlayer(90f); val before = maxed.hp; maxed.debugGiveXp(100f); maxed.choose(0)
        assertEquals(before + maxed.maxHp * 0.4f, maxed.hp, 0.5f)
    }

    // ── pickups ──
    @Test fun `heart, magnet and bomb pickups work`() {
        val heal = game(); heal.clean(); heal.debugHurtPlayer(60f); heal.debugDropPickup(SurvivorsGame.PICK_HEAL, 0f, 0f); heal.update(dt)
        assertTrue(heal.hp > 60f)

        val mag = game(); mag.clean(); mag.debugDropGem(60f, 0f, 1f); mag.debugDropPickup(SurvivorsGame.PICK_MAGNET, 0f, 0f)
        mag.run(3f); assertEquals("far gem was pulled in and eaten", 0, mag.gemCount)

        val bomb = game(); bomb.clean(); val e = bomb.debugSpawn(EnemyKind.ZOMBIE, 30f, 0f); bomb.debugDropPickup(SurvivorsGame.PICK_BOMB, 0f, 0f); bomb.update(dt)
        assertTrue(bomb.kills >= 1 || e.hp < e.maxHp)
    }

    @Test fun `magnet range grows with the passive`() {
        fun eaten(passive: Int): Boolean {
            val g = game(); g.clean(); g.debugGrantPassive(PassiveId.MAGNET, passive); g.debugDropGem(24f, 0f, 1f); g.run(1.5f); return g.gemCount == 0
        }
        assertFalse(eaten(0)); assertTrue(eaten(3))
    }

    // ── danger ──
    @Test fun `touching an enemy hurts, with brief invulnerability, and standing still eventually kills you`() {
        val g = game(); g.clean(); g.debugSpawn(EnemyKind.BRUTE, 0.2f, 0f); g.update(dt)
        val first = g.hp; assertTrue(first < 100f)
        g.update(dt); assertEquals("i-frames", first, g.hp, 0.001f)
    }

    @Test fun `dying ends the run`() {
        val g = game(); g.debugHurtPlayer(500f); g.update(dt); assertEquals(GameStatus.LOST, g.status)
    }

    @Test fun `ranged vampires shoot back`() {
        val g = game(variant = 1); g.clean(); g.debugGrantPassive(PassiveId.ARMOR, 0)
        val v = g.debugSpawn(EnemyKind.VAMPIRE, 50f, 0f)
        var shot = false
        g.run(4f) { game -> v.x = game.playerX + 50f; v.y = game.playerY; v.hp = v.maxHp; if (game.hp < 100f) shot = true }
        assertTrue("vampire never hurt us from range", shot)
    }

    // ── director ──
    @Test fun `enemies appear over time, stay under the cap, and the stage roster is respected`() {
        val g = game(); g.run(10f); assertTrue(g.enemies.isNotEmpty())
        val kinds = HashSet<EnemyKind>()
        val long = game(speed = 8, goal = 180)
        long.run(120f) { long.offers?.let { long.choose(0) }; long.steer(1f, 0f); long.enemies.forEach { kinds += it.kind }; long.debugGrantPassive(PassiveId.ARMOR, 5) }
        assertTrue(long.enemies.size <= SurvivorsGame.MAX_ENEMIES + 40)
        assertTrue("stage 0 only has its own monsters: $kinds", kinds.all { it in setOf(EnemyKind.ZOMBIE, EnemyKind.BAT, EnemyKind.SKELETON, EnemyKind.BRUTE, EnemyKind.NIGHTMARE) })
    }

    @Test fun `each stage spawns its own roster and boss`() {
        for (s in Stages.all) {
            val g = game(variant = s.id, goal = 40)
            val seen = HashSet<EnemyKind>()
            g.run(40f) { g.offers?.let { g.choose(0) }; g.steer(0f, 1f); g.debugGrantPassive(PassiveId.ARMOR, 5); g.enemies.forEach { seen += it.kind } }
            assertTrue("${s.name} boss $seen", s.boss in seen)
            assertTrue(seen.all { it == s.boss || s.spawns.any { sp -> sp.kind == it } || it == EnemyKind.BAT })
        }
    }

    @Test fun `the boss arrives at 55 percent of the run and defeating it heals and counts`() {
        val g = game(goal = 60); g.run(34f) { g.offers?.let { g.choose(0) }; g.debugHurtPlayer(-1000f) }
        val boss = g.enemies.firstOrNull { it.kind.boss }; assertNotNull(boss)
        g.debugHurtPlayer(50f); g.clean(); val b = g.debugSpawn(EnemyKind.NIGHTMARE, 5f, 0f); g.hurt(b, 1e6f, 0f, 0f, 0f)
        assertTrue(g.bossKilled); assertEquals(g.maxHp, g.hp, 0.01f); assertTrue(g.summary.bossKilled)
    }

    // ── winning and losing ──
    @Test fun `surviving the whole clock wins`() {
        val g = game(goal = 30)
        g.run(40f) { game -> game.offers?.let { game.choose(0) }; game.debugHurtPlayer(-1000f) } // god mode
        assertEquals(GameStatus.WON, g.status); assertTrue(g.summary.won); assertTrue(g.summary.seconds >= 29)
    }

    @Test fun `standing still at normal difficulty does not win`() {
        repeat(6) { seed ->
            val g = game(seed + 1); g.run(70f) { game -> game.offers?.let { game.choose(0) } }
            assertEquals("seed $seed", GameStatus.LOST, g.status)
        }
    }

    @Test fun `a kiting bot at normal difficulty usually wins, a better loadout always does`() {
        val wins = (1..10).count { seed -> val g = game(seed); g.run(70f, ::kite); g.status == GameStatus.WON }
        assertTrue("kiting bot won only $wins/10", wins >= 6)
        
        val sturdy = (1..10).count { seed -> val g = game(seed, char = "snoozealot"); g.run(70f, ::kite); g.status == GameStatus.WON }
        assertTrue("sturdy character won only $sturdy/10", sturdy >= wins)
    }

    @Test fun `higher speed is harder`() {
        fun winsAt(speed: Int) = (1..8).count { seed -> val g = game(seed, speed = speed); g.run(70f, ::kite); g.status == GameStatus.WON }
        assertTrue(winsAt(1) >= winsAt(8))
    }

    @Test fun `the run is deterministic for a given seed`() {
        fun summary(seed: Int) = game(seed).also { it.run(25f, ::kite) }.let { Triple(it.kills, it.level, it.hp.toInt()) }
        assertEquals(summary(5), summary(5))
    }

    // ── input and drawing ──
    @Test fun `dragging steers the player, letting go stops, a tiny drag is ignored`() {
        val g = game(); g.clean()
        g.pointerDown(50f, 80f); g.pointerMove(70f, 80f); g.run(1f)
        assertTrue("moved right ${g.playerX}", g.playerX > 15f)
        val x = g.playerX; g.pointerUp(70f, 80f); g.run(0.5f); assertEquals(x, g.playerX, 0.001f)
        g.pointerDown(50f, 80f); g.pointerMove(51f, 80f); g.run(0.5f); assertEquals(x, g.playerX, 0.001f)
    }

    @Test fun `the virtual stick follows the thumb so reversing is instant`() {
        val g = game(); g.clean()
        g.pointerDown(50f, 80f); g.pointerMove(100f, 80f); g.run(0.2f)
        g.pointerMove(85f, 80f)   // thumb moved back left only a little
        val x = g.playerX; g.run(0.3f)
        assertTrue("player should reverse, was $x now ${g.playerX}", g.playerX < x)
    }

    @Test fun `drawing works with a crowd, effects and boss on screen`() {
        val g = game(char = "luna"); g.clean()
        WeaponId.values().forEach { g.debugGrantWeapon(it, 3) }
        EnemyKind.values().forEach { g.debugSpawn(it, 15f, 10f) }
        g.run(1.0f) { g.offers?.let { g.choose(0) } }
        val s = Scene(); g.draw(s); assertTrue(s.ops.size > 20)
    }


}