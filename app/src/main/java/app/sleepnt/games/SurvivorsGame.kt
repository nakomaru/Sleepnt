package app.sleepnt.games

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Nightmare Survivors: a tiny survivor-roguelite. You only steer; weapons fire themselves. Kill to
 * collect XP, level up to pick upgrades, outlast the horde (and a boss) until the clock runs out.
 *
 * The world is unbounded; the camera follows the player, who is always drawn at (50, 80).
 */
class SurvivorsGame(p: GameParams, private val loadout: SurvivorsLoadout = SurvivorsLoadout()) : BaseGame(p), LevelUpGame {

    // ── entities ──
    class Enemy(val kind: EnemyKind, var x: Float, var y: Float, var hp: Float, val maxHp: Float, val speedMul: Float, val damage: Float) {
        var flash = 0f
        var kx = 0f
        var ky = 0f
        var shootIn = 2f
        var wobble = 0f
        var bookCd = 0f
        val radius get() = kind.radius
    }

    class Proj(
        var x: Float, var y: Float, var vx: Float, var vy: Float, val damage: Float, var life: Float,
        var pierce: Int, val radius: Float, val glyph: String?, val gravity: Float = 0f, val hostile: Boolean = false,
    ) { val hit = HashSet<Enemy>() }

    class Gem(var x: Float, var y: Float, val value: Float) { var pulled = false }
    class Pickup(val x: Float, val y: Float, val type: Int)
    class Puddle(val x: Float, val y: Float, val r: Float, var life: Float, val damage: Float) { var tick = 0f }
    class Fx(val kind: Int, val x: Float, val y: Float, val x2: Float, val y2: Float, var ttl: Float, val size: Float)
    class WeaponState(val id: WeaponId, var level: Int) { var cd = 0.4f; var tick = 0f }

    val enemies = ArrayList<Enemy>()
    private val projs = ArrayList<Proj>()
    private val gems = ArrayList<Gem>()
    private val pickups = ArrayList<Pickup>()
    private val puddles = ArrayList<Puddle>()
    private val fx = ArrayList<Fx>()

    // ── player ──
    var playerX = 0f; private set
    var playerY = 0f; private set
    var hp: Float; private set
    var level = 1; private set
    var kills = 0; private set
    var clock = 0f; private set
    var bossKilled = false; private set
    private var xp = 0f
    private var invuln = 0f
    private var faceX = 1f
    private var inX = 0f
    private var inY = 0f
    private var anchorX = Float.NaN
    private var anchorY = Float.NaN
    private var pendingLevelUps = 0
    private var bossSpawned = false
    private var spawnAcc = 0f
    private var nextSwarm = 16f
    private var bookAngle = 0f

    private val weapons = LinkedHashMap<WeaponId, WeaponState>()
    private val passives = LinkedHashMap<PassiveId, Int>()
    private val stage = Stages.byId(p.variant)

    override var offers: List<Offer>? = null
        private set

    init {
        weapons[loadout.character.startWeapon] = WeaponState(loadout.character.startWeapon, 1)
        hp = maxHp
    }

    // ── derived stats ──
    private fun pl(id: PassiveId) = passives[id] ?: 0
    val maxHp: Float get() = 100f * loadout.hpMul + 20f * pl(PassiveId.VITALITY)
    private val might: Float get() = loadout.mightMul * (1f + 0.12f * pl(PassiveId.MIGHT))
    private val areaMul: Float get() = loadout.areaMul * (1f + 0.10f * pl(PassiveId.AREA))
    private val cooldownMul: Float get() = loadout.cooldownMul * (1f - 0.08f * pl(PassiveId.HASTE)).coerceAtLeast(0.4f)
    private val moveSpeed: Float get() = BASE_SPEED * loadout.speedMul * (1f + 0.08f * pl(PassiveId.SWIFT))
    private val magnetRange: Float get() = 14f * loadout.magnetMul * (1f + 0.30f * pl(PassiveId.MAGNET))
    private val armor: Float get() = pl(PassiveId.ARMOR).toFloat()
    private val regen: Float get() = 0.6f * pl(PassiveId.REGEN)
    private val xpToNext: Float get() = 5f + 4f * level

    fun weaponLevel(id: WeaponId) = weapons[id]?.level ?: 0
    fun passiveLevel(id: PassiveId) = pl(id)
    val summary: RunSummary get() = RunSummary(clock.toInt(), kills, level, status == GameStatus.WON, bossKilled)

    override val hud: String
        get() = "${loadout.character.emoji} Lv$level  ❤ ${hp.toInt()}/${maxHp.toInt()}  ⏱ ${max(0, (p.goal - clock).toInt())}s  ☠ $kills"

    // ── input ──
    override fun pointerDown(x: Float, y: Float) { anchorX = x; anchorY = y; inX = 0f; inY = 0f }

    override fun pointerMove(x: Float, y: Float) {
        if (anchorX.isNaN()) { anchorX = x; anchorY = y; return }
        var dx = x - anchorX; var dy = y - anchorY
        val len = sqrt(dx * dx + dy * dy)
        if (len > STICK_MAX) { // the stick follows your thumb, so reversing direction is instant
            anchorX += dx / len * (len - STICK_MAX); anchorY += dy / len * (len - STICK_MAX)
            dx = x - anchorX; dy = y - anchorY
        }
        val l = sqrt(dx * dx + dy * dy)
        if (l < STICK_DEADZONE) { inX = 0f; inY = 0f } else { inX = dx / l; inY = dy / l }
    }

    override fun pointerUp(x: Float, y: Float) { anchorX = Float.NaN; anchorY = Float.NaN; inX = 0f; inY = 0f }

    /** Direct steering (unit vector or zero); used by tests and keyboard-style input. */
    fun steer(dx: Float, dy: Float) {
        val l = sqrt(dx * dx + dy * dy)
        if (l < 1e-4f) { inX = 0f; inY = 0f } else { inX = dx / l; inY = dy / l }
    }

    // ── level-up choices ──
    override fun choose(index: Int) {
        val list = offers ?: return
        when (val o = list.getOrNull(index) ?: return) {
            is Offer.Weapon -> weapons.getOrPut(o.id) { WeaponState(o.id, 0) }.level = o.newLevel
            is Offer.Passive -> {
                passives[o.id] = o.newLevel
                if (o.id == PassiveId.VITALITY) hp = min(maxHp, hp + 20f)
            }
            Offer.Heal -> hp = min(maxHp, hp + maxHp * 0.4f)
        }
        offers = null
        good()
        if (pendingLevelUps > 0) { pendingLevelUps--; offers = buildOffers() }
    }

    private fun buildOffers(): List<Offer> {
        val pool = ArrayList<Offer>()
        weapons.values.filter { it.level < MAX_LEVEL }.forEach { pool += Offer.Weapon(it.id, it.level + 1) }
        if (weapons.size < MAX_WEAPONS) {
            WeaponId.values().filter { it !in weapons }.forEach { pool += Offer.Weapon(it, 1) }
        }
        passives.filter { it.value < MAX_LEVEL }.forEach { pool += Offer.Passive(it.key, it.value + 1) }
        if (passives.size < MAX_PASSIVES) PassiveId.values().filter { it !in passives }.forEach { pool += Offer.Passive(it, 1) }
        val picks = pool.shuffled(rnd).take(3).toMutableList()
        if (picks.size < 3) picks += Offer.Heal
        return picks
    }

    private fun gainXp(amount: Float) {
        xp += amount * loadout.xpMul
        while (xp >= xpToNext) {
            xp -= xpToNext; level++
            if (offers == null) offers = buildOffers() else pendingLevelUps++
        }
    }

    // ── main loop ──
    override fun step(dt: Float) {
        if (offers != null) return // paused while you choose
        clock += dt
        invuln = max(0f, invuln - dt)

        movePlayer(dt)
        hp = min(maxHp, hp + regen * dt)
        director(dt)
        for (w in weapons.values) updateWeapon(w, dt)
        updateEnemies(dt)
        updateProjectiles(dt)
        updatePuddles(dt)
        updatePickups(dt)
        val fi = fx.iterator()
        while (fi.hasNext()) { val f = fi.next(); f.ttl -= dt; if (f.ttl <= 0f) fi.remove() }

        if (hp <= 0f) die()
        if (status == GameStatus.PLAYING && clock >= p.goal) { good(); win() }
    }

    private fun movePlayer(dt: Float) {
        if (inX != 0f || inY != 0f) {
            playerX += inX * moveSpeed * dt; playerY += inY * moveSpeed * dt
            if (abs(inX) > 0.2f) faceX = if (inX > 0) 1f else -1f
        }
    }

    private fun die() = lose()

    // ── spawning ──
    private fun director(dt: Float) {
        spawnAcc += (1.1f + 0.045f * clock) * pace * dt
        while (spawnAcc >= 1f) {
            spawnAcc -= 1f
            if (enemies.size < MAX_ENEMIES) spawnRandom()
        }
        if (clock >= nextSwarm) { // a ring of bats closes in from every side
            nextSwarm += 22f
            val n = 12 + (clock / 12f).toInt()
            repeat(n) { i ->
                val a = 2f * PI.toFloat() * i / n
                if (enemies.size < MAX_ENEMIES + 20) enemies += makeEnemy(EnemyKind.BAT, playerX + cos(a) * 62f, playerY + sin(a) * 62f)
            }
        }
        if (!bossSpawned && clock >= p.goal * 0.55f) {
            bossSpawned = true
            val a = rnd.range(0f, 2f * PI.toFloat())
            enemies += makeEnemy(stage.boss, playerX + cos(a) * 80f, playerY + sin(a) * 80f)
        }
    }

    private fun spawnRandom() {
        val table = stage.spawns.filter { it.fromSeconds <= clock }
        var roll = rnd.nextInt(table.sumOf { it.weight })
        val kind = table.first { roll -= it.weight; roll < 0 }.kind
        val a = rnd.range(0f, 2f * PI.toFloat())
        val d = rnd.range(98f, 112f)
        enemies += makeEnemy(kind, playerX + cos(a) * d, playerY + sin(a) * d)
    }

    internal fun makeEnemy(kind: EnemyKind, x: Float, y: Float): Enemy {
        val scale = if (kind.boss) (p.goal / 60f).coerceIn(0.5f, 2f) * (0.6f + 0.4f * pace) else 1f + clock / 50f * 0.6f * pace
        val hp = kind.hp * scale
        val dmg = kind.damage * (1f + clock / 90f * 0.4f)
        return Enemy(kind, x, y, hp, hp, 1f + 0.1f * (pace - 1f), dmg).also { it.wobble = rnd.range(0f, 6.28f); it.shootIn = rnd.range(1f, 3f) }
    }

    /** Test hook: place an enemy exactly. */
    internal fun debugSpawn(kind: EnemyKind, x: Float, y: Float): Enemy = makeEnemy(kind, x, y).also { enemies += it }
    internal fun debugGiveXp(amount: Float) = gainXp(amount / loadout.xpMul)
    internal fun debugGrantWeapon(id: WeaponId, lvl: Int) { weapons.getOrPut(id) { WeaponState(id, 0) }.level = lvl }
    internal fun debugGrantPassive(id: PassiveId, lvl: Int) { passives[id] = lvl; hp = min(hp, maxHp) }
    internal fun debugDropGem(x: Float, y: Float, v: Float) { gems += Gem(x, y, v) }
    internal fun debugDropPickup(type: Int, x: Float, y: Float) { pickups += Pickup(x, y, type) }
    internal fun debugHurtPlayer(amount: Float) { hp -= amount }
    internal val gemCount get() = gems.size
    internal val puddleCount get() = puddles.size
    internal val projectileCount get() = projs.count { !it.hostile }

    // ── enemies ──
    private fun updateEnemies(dt: Float) {
        val it = enemies.iterator()
        while (it.hasNext()) {
            val e = it.next()
            e.flash = max(0f, e.flash - dt); e.bookCd = max(0f, e.bookCd - dt)
            val dx = playerX - e.x; val dy = playerY - e.y
            val d = max(0.001f, sqrt(dx * dx + dy * dy))
            var mx = dx / d; var my = dy / d
            val sp = e.kind.speed * e.speedMul
            if (e.kind == EnemyKind.BAT) { // erratic flutter
                e.wobble += dt * 6f
                val w = sin(e.wobble) * 0.7f
                val nx = mx - my * w; val ny = my + mx * w
                mx = nx; my = ny
            }
            if (e.kind.ranged) {
                if (d < 34f) { mx = -mx * 0.4f; my = -my * 0.4f }  // back off a little
                e.shootIn -= dt
                if (e.shootIn <= 0f && d < 70f) {
                    e.shootIn = 2.8f
                    projs += Proj(e.x, e.y, dx / d * 30f, dy / d * 30f, e.damage * 0.8f, 3f, 0, 1.8f, "🩸", hostile = true)
                }
            }
            e.x += (mx * sp + e.kx) * dt; e.y += (my * sp + e.ky) * dt
            e.kx *= max(0f, 1f - 6f * dt); e.ky *= max(0f, 1f - 6f * dt)

            if (invuln <= 0f && d < e.radius + PLAYER_R) hurtPlayer(e.damage)
        }
        // loose separation so the horde reads as a crowd, not one blob (skipped when it would be costly)
        if (enemies.size <= 90) {
            for (i in enemies.indices) for (j in i + 1 until enemies.size) {
                val a = enemies[i]; val b = enemies[j]
                val dx = b.x - a.x; val dy = b.y - a.y
                val min = (a.radius + b.radius) * 0.7f
                val d2 = dx * dx + dy * dy
                if (d2 < min * min && d2 > 0.0001f) {
                    val d = sqrt(d2); val push = (min - d) * 0.5f
                    a.x -= dx / d * push; a.y -= dy / d * push; b.x += dx / d * push; b.y += dy / d * push
                }
            }
        }
    }

    private fun hurtPlayer(raw: Float) {
        val dmg = max(1f, raw - armor)
        hp -= dmg; invuln = INVULN_TIME; bad()
        fx += Fx(FX_RING, playerX, playerY, 0f, 0f, 0.25f, 8f)
    }

    internal fun hurt(e: Enemy, amount: Float, fromX: Float, fromY: Float, knock: Float) {
        if (e.hp <= 0f) return
        e.hp -= amount; e.flash = 0.12f
        if (knock > 0f && !e.kind.boss) {
            val dx = e.x - fromX; val dy = e.y - fromY
            val d = max(0.001f, sqrt(dx * dx + dy * dy))
            e.kx += dx / d * knock; e.ky += dy / d * knock
        }
        if (e.hp <= 0f) kill(e)
    }

    private fun kill(e: Enemy) {
        enemies.remove(e); kills++; good()
        if (e.kind.boss) {
            bossKilled = true
            hp = maxHp
            repeat(6) { i -> val a = i * 1.047f; gems += Gem(e.x + cos(a) * 5f, e.y + sin(a) * 5f, 8f) }
            fx += Fx(FX_RING, e.x, e.y, 0f, 0f, 0.6f, 30f)
            return
        }
        gems += Gem(e.x, e.y, e.kind.xp.toFloat())
        if (rnd.nextFloat() < 0.025f) pickups += Pickup(e.x, e.y, listOf(PICK_HEAL, PICK_HEAL, PICK_HEAL, PICK_MAGNET, PICK_MAGNET, PICK_BOMB).random(rnd))
    }

    // ── weapons ──
    private fun nearestEnemies(n: Int, maxDist: Float): List<Enemy> =
        enemies.filter { dist(it.x, it.y, playerX, playerY) <= maxDist }.sortedBy { dist(it.x, it.y, playerX, playerY) }.take(n)

    private fun updateWeapon(w: WeaponState, dt: Float) {
        val l = w.level
        when (w.id) {
            WeaponId.GARLIC -> {
                w.tick -= dt
                if (w.tick <= 0f) {
                    w.tick = (0.6f - 0.06f * l) * cooldownMul
                    val r = (13f + 2.6f * l) * areaMul
                    for (e in enemies.toList()) if (dist(e.x, e.y, playerX, playerY) <= r + e.radius) hurt(e, (3f + 1.6f * l) * might, playerX, playerY, 14f)
                }
            }
            WeaponId.BOOKS -> {
                bookAngle += dt * 2.4f * (1f + 0.1f * l)
                val n = min(3, 1 + l / 2)
                val orbit = (16f + 1.5f * l) * areaMul
                for (i in 0 until n) {
                    val a = bookAngle + i * 2f * PI.toFloat() / n
                    val bx = playerX + cos(a) * orbit; val by = playerY + sin(a) * orbit
                    for (e in enemies.toList()) if (e.bookCd <= 0f && dist(e.x, e.y, bx, by) <= e.radius + 3.5f * areaMul) {
                        e.bookCd = 0.5f; hurt(e, (6f + 2.5f * l) * might, bx, by, 10f)
                    }
                }
            }
            else -> {
                w.cd -= dt
                if (w.cd > 0f) return
                when (w.id) {
                    WeaponId.MISSILE -> fireMissiles(w)
                    WeaponId.WHIP -> fireWhip(w)
                    WeaponId.AXE -> fireAxes(w)
                    WeaponId.LIGHTNING -> fireLightning(w)
                    WeaponId.HOLY_WATER -> throwWater(w)
                    else -> Unit
                }
            }
        }
    }

    private fun fireMissiles(w: WeaponState) {
        val targets = nearestEnemies(1 + w.level / 2, 70f)
        if (targets.isEmpty()) { w.cd = 0.15f; return }
        w.cd = max(0.4f, 1.0f - 0.09f * w.level) * cooldownMul
        for (t in targets) {
            val dx = t.x - playerX; val dy = t.y - playerY; val d = max(0.001f, sqrt(dx * dx + dy * dy))
            projs += Proj(playerX, playerY, dx / d * 78f, dy / d * 78f, (8f + 3f * w.level) * might, 1.6f, 1 + w.level / 3, 2.4f * areaMul, null)
        }
    }

    private fun fireWhip(w: WeaponState) {
        w.cd = max(0.45f, 1.3f - 0.12f * w.level) * cooldownMul
        val len = (24f + 3f * w.level) * areaMul; val h = 8f * areaMul
        val dirs = if (w.level >= 3) listOf(faceX, -faceX) else listOf(faceX)
        for (dir in dirs) {
            fx += Fx(FX_SLASH, playerX + dir * len / 2, playerY, dir * len, h, 0.15f, 0f)
            for (e in enemies.toList()) {
                val fwd = (e.x - playerX) * dir
                if (fwd >= -e.radius && fwd <= len + e.radius && abs(e.y - playerY) <= h / 2 + e.radius) hurt(e, (14f + 5f * w.level) * might, playerX, playerY, 12f)
            }
        }
    }

    private fun fireAxes(w: WeaponState) {
        w.cd = max(0.6f, 1.7f - 0.16f * w.level) * cooldownMul
        repeat(1 + w.level / 2) {
            projs += Proj(playerX, playerY, rnd.range(-26f, 26f), -88f, (12f + 4f * w.level) * might, 2.4f, 999, 4f * areaMul, "🪓", gravity = 150f)
        }
    }

    private fun fireLightning(w: WeaponState) {
        val pool = nearestEnemies(40, 60f)
        if (pool.isEmpty()) { w.cd = 0.2f; return }
        w.cd = max(0.9f, 1.9f - 0.2f * w.level) * cooldownMul
        for (t in pool.shuffled(rnd).take(1 + w.level / 2)) {
            fx += Fx(FX_BOLT, t.x, t.y - 90f, t.x, t.y, 0.22f, 0f)
            val dmg = (16f + 6f * w.level) * might
            for (e in enemies.toList()) if (dist(e.x, e.y, t.x, t.y) <= 6f * areaMul + e.radius) hurt(e, dmg, t.x, t.y, 4f)
        }
    }

    private fun throwWater(w: WeaponState) {
        w.cd = max(1.0f, 2.6f - 0.3f * w.level) * cooldownMul
        val t = nearestEnemies(12, 55f).randomOrNull(rnd)
        val x = t?.x ?: (playerX + rnd.range(-25f, 25f)); val y = t?.y ?: (playerY + rnd.range(-25f, 25f))
        puddles += Puddle(x, y, (9f + 1.5f * w.level) * areaMul, 2.5f + 0.3f * w.level, (4f + 2f * w.level) * might)
    }

    // ── projectiles, puddles, pickups ──
    private fun updateProjectiles(dt: Float) {
        val it = projs.iterator()
        while (it.hasNext()) {
            val pr = it.next()
            pr.vy += pr.gravity * dt
            pr.x += pr.vx * dt; pr.y += pr.vy * dt
            pr.life -= dt
            if (pr.life <= 0f) { it.remove(); continue }
            if (pr.hostile) {
                if (invuln <= 0f && dist(pr.x, pr.y, playerX, playerY) < pr.radius + PLAYER_R) { hurtPlayer(pr.damage); it.remove() }
                continue
            }
            var spent = false
            for (e in enemies.toList()) {
                if (e in pr.hit || dist(e.x, e.y, pr.x, pr.y) > e.radius + pr.radius) continue
                pr.hit += e
                hurt(e, pr.damage, pr.x - pr.vx * 0.01f, pr.y - pr.vy * 0.01f, 6f)
                if (--pr.pierce < 0) { spent = true; break }
            }
            if (spent) it.remove()
        }
    }

    private fun updatePuddles(dt: Float) {
        val it = puddles.iterator()
        while (it.hasNext()) {
            val pd = it.next()
            pd.life -= dt; pd.tick -= dt
            if (pd.life <= 0f) { it.remove(); continue }
            if (pd.tick <= 0f) {
                pd.tick = 0.4f
                for (e in enemies.toList()) if (dist(e.x, e.y, pd.x, pd.y) <= pd.r + e.radius * 0.5f) hurt(e, pd.damage, pd.x, pd.y, 0f)
            }
        }
    }

    private fun updatePickups(dt: Float) {
        val range = magnetRange
        val gi = gems.iterator()
        while (gi.hasNext()) {
            val g = gi.next()
            val d = dist(g.x, g.y, playerX, playerY)
            if (d < range) g.pulled = true
            if (g.pulled) {
                val s = (70f + 30f * (1f - min(1f, d / 100f))) * dt
                g.x += (playerX - g.x) / max(0.001f, d) * s; g.y += (playerY - g.y) / max(0.001f, d) * s
            }
            if (d < 3.2f) { gi.remove(); gainXp(g.value) }
        }
        val pi = pickups.iterator()
        while (pi.hasNext()) {
            val pk = pi.next()
            if (dist(pk.x, pk.y, playerX, playerY) > 6f) continue
            pi.remove()
            when (pk.type) {
                PICK_HEAL -> hp = min(maxHp, hp + maxHp * 0.25f)
                PICK_MAGNET -> gems.forEach { it.pulled = true }
                PICK_BOMB -> {
                    fx += Fx(FX_RING, playerX, playerY, 0f, 0f, 0.4f, 60f)
                    for (e in enemies.toList()) if (dist(e.x, e.y, playerX, playerY) <= 62f) hurt(e, 60f, playerX, playerY, 0f)
                }
            }
            good()
        }
        if (gems.size > 400) gems.subList(0, gems.size - 400).clear() // never let drops pile up
    }

    // ── drawing ──
    private fun sx(x: Float) = 50f + (x - playerX)
    private fun sy(y: Float) = 80f + (y - playerY)

    override fun draw(scene: Scene) {
        scene.background = stage.background
        // ground dots scroll with the world so movement is visible
        val step = 18f
        val ox = -((playerX % step) + step) % step; val oy = -((playerY % step) + step) % step
        var gx = ox
        while (gx < 100f) { var gy = oy; while (gy < 160f) { scene.circle(gx, gy, 0.5f, 0x22FFFFFF); gy += step }; gx += step }

        for (pd in puddles) {
            scene.circle(sx(pd.x), sy(pd.y), pd.r, 0x5542A5F5)
            scene.circle(sx(pd.x), sy(pd.y), pd.r, 0xAA90CAF9.toInt(), stroke = 0.8f)
        }
        weapons[WeaponId.GARLIC]?.let { scene.circle(50f, 80f, (13f + 2.6f * it.level) * areaMul, 0x66C5E1A5, stroke = 0.8f) }
        for (g in gems) scene.circle(sx(g.x), sy(g.y), if (g.value >= 3) 1.6f else 1.1f, if (g.value >= 8) Pal.PURPLE else if (g.value >= 3) Pal.BLUE else Pal.GREEN)
        for (pk in pickups) scene.text(sx(pk.x), sy(pk.y), when (pk.type) { PICK_HEAL -> "🍗"; PICK_MAGNET -> "🧲"; else -> "💣" }, 6f)
        for (e in enemies) {
            val x = sx(e.x); val y = sy(e.y)
            if (x < -12f || x > 112f || y < -12f || y > 172f) continue
            scene.text(x, y, e.kind.emoji, e.radius * 2.5f)
            if (e.flash > 0f) scene.circle(x, y, e.radius, 0x88FFFFFF.toInt())
            if (e.kind.boss) { scene.rect(x - 8f, y - e.radius - 4f, 16f, 1.6f, Pal.PANEL); scene.rect(x - 8f, y - e.radius - 4f, 16f * (e.hp / e.maxHp).coerceIn(0f, 1f), 1.6f, Pal.RED) }
        }
        for (pr in projs) {
            val x = sx(pr.x); val y = sy(pr.y)
            if (pr.glyph != null) scene.text(x, y, pr.glyph, pr.radius * 2.4f) else scene.circle(x, y, pr.radius, if (pr.hostile) Pal.RED else Pal.YELLOW)
        }
        weapons[WeaponId.BOOKS]?.let { w ->
            val n = min(3, 1 + w.level / 2); val orbit = (16f + 1.5f * w.level) * areaMul
            for (i in 0 until n) { val a = bookAngle + i * 2f * PI.toFloat() / n; scene.text(50f + cos(a) * orbit, 80f + sin(a) * orbit, "📖", 7f) }
        }
        for (f in fx) when (f.kind) {
            FX_SLASH -> scene.rect(sx(f.x) - abs(f.x2) / 2, sy(f.y) - f.y2 / 2, abs(f.x2), f.y2, 0xAAFFFFFF.toInt(), 2f)
            FX_BOLT -> scene.line(sx(f.x), sy(f.y), sx(f.x2), sy(f.y2), 1.4f, Pal.YELLOW)
            FX_RING -> scene.circle(sx(f.x), sy(f.y), f.size * (1.2f - f.ttl), Pal.WHITE, stroke = 1f)
        }
        if (invuln <= 0f || (clock * 14).toInt() % 2 == 0) scene.text(50f, 80f, loadout.character.emoji, 9f)

        // bars: xp along the very top, health under the player
        scene.rect(0f, 0f, 100f, 1.6f, Pal.PANEL)
        scene.rect(0f, 0f, 100f * (xp / xpToNext).coerceIn(0f, 1f), 1.6f, Pal.BLUE)
        scene.rect(41f, 87f, 18f, 1.4f, Pal.PANEL)
        scene.rect(41f, 87f, 18f * (hp / maxHp).coerceIn(0f, 1f), 1.4f, if (hp / maxHp < 0.3f) Pal.RED else Pal.GREEN)
        val loadoutText = weapons.values.joinToString(" ") { "${it.id.emoji}${it.level}" } + "  " + passives.entries.joinToString(" ") { "${it.key.emoji}${it.value}" }
        scene.text(50f, 154f, loadoutText, 4.5f, Pal.DIM)
    }

    companion object {
        const val BASE_SPEED = 26f
        const val PLAYER_R = 3f
        const val INVULN_TIME = 0.45f
        const val MAX_ENEMIES = 110
        const val MAX_LEVEL = 5
        const val MAX_WEAPONS = 4
        const val MAX_PASSIVES = 4
        const val STICK_MAX = 9f
        const val STICK_DEADZONE = 2f
        const val PICK_HEAL = 0; const val PICK_MAGNET = 1; const val PICK_BOMB = 2
        private const val FX_SLASH = 0; private const val FX_BOLT = 1; private const val FX_RING = 2
    }
}

internal fun <T> List<T>.randomOrNull(random: kotlin.random.Random): T? = if (isEmpty()) null else this[random.nextInt(size)]
