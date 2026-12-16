package dev.kingdomsofwar.sim

import dev.first2d.engine.core.Point
import dev.kingdomsofwar.audio.SoundCue
import dev.kingdomsofwar.data.*
import dev.kingdomsofwar.economy.Economy
import dev.kingdomsofwar.progression.Progression
import dev.kingdomsofwar.world.KingdomMap
import kotlin.math.*

enum class BattlePhase { PREP, ACTIVE, ENDED }
enum class AnimState(val row: Int) { IDLE(0), WALK(1), ATTACK(2), DEATH(3) }

data class BattleBuilding(
    val instance: BuildingInstance,
    val center: Point,
    val maxHp: Int,
    var hp: Float,
    val dps: Int,
    var cooldown: Float = 0f,
    var frozenTimer: Float = 0f,
    var revealed: Boolean = !instance.type.isTrap,
    var destroyed: Boolean = false,
    var recoil: Float = 0f,
    var hitFlash: Float = 0f,
)

data class BattleUnit(
    val id: Int,
    val type: TroopType,
    val level: Int,
    var pos: Point,
    val maxHp: Float,
    var hp: Float,
    val dps: Float,
    var facingRight: Boolean = true,
    var anim: AnimState = AnimState.IDLE,
    var animTime: Float = 0f,
    var attackCooldown: Float = 0f,
    var stealthed: Boolean = type == TroopType.ASSASSIN,
    var shieldHp: Float = if (type == TroopType.ROYAL_KNIGHT) maxHp * 0.35f else 0f,
    var alive: Boolean = true,
    var deathTimer: Float = 0f,
    var targetBuildingId: String? = null,
    var targetUnitId: Int? = null,
    var hitFlash: Float = 0f,
)

enum class ProjectileKind { ARROW, CANNONBALL, MORTAR_SHELL, MAGIC_BOLT, ROCKET, HEAL_RAY, FIRE_BREATH }

data class BattleProjectile(
    val kind: ProjectileKind,
    val start: Point,
    var pos: Point,
    val target: Point,
    val targetBuildingId: String? = null,
    val targetUnitId: Int? = null,
    val fromPlayer: Boolean,
    val damage: Float,
    val splashRadiusPx: Float,
    val speed: Float,
    var progress: Float = 0f,
    val duration: Float,
    var done: Boolean = false,
)

data class SpellEffectZone(
    val type: SpellType,
    val center: Point,
    val radiusPx: Float,
    var remaining: Float,
    val duration: Float,
    val power: Float,
    var pulseTimer: Float = 0f,
)

data class BattleParticle(
    var x: Float, var y: Float,
    var vx: Float, var vy: Float,
    var life: Float, val maxLife: Float,
    val size: Float, val color: Int,
)

data class FloatingText(
    var x: Float, var y: Float,
    val text: String, val color: Int,
    var life: Float, val maxLife: Float = 0.85f,
)

data class BattleSummary(
    val victory: Boolean,
    val stars: Int,
    val destructionPct: Int,
    val durationSeconds: Int,
    val goldLooted: Long,
    val elixirLooted: Long,
    val darkLooted: Long,
    val trophyDelta: Int,
    val troopsDeployed: Int,
    val troopsLost: Int,
    val defensesDestroyed: Int,
    val spellsCast: Int,
    val enemyName: String,
    val enemyId: String,
)

/**
 * Deterministic real-time RTS battle simulator.
 * Drives intelligent troop targeting, wall breaching, flying units, splash defenses,
 * hidden trap triggers, spell zones, projectiles, particles, destruction %, and 3-star scoring.
 */
class BattleEngine(
    val enemy: EnemyKingdom,
    playerArmy: Map<TroopType, Int>,
    playerSpells: Map<SpellType, Int>,
    private val troopLevels: Map<TroopType, Int>,
    private val labLevel: Int,
    private val onSound: (SoundCue) -> Unit = {},
    private val onShake: (Float) -> Unit = {},
) {
    var phase: BattlePhase = BattlePhase.PREP
        private set
    val maxDuration: Float = 180f
    var elapsed: Float = 0f
        private set
    val timeRemaining: Float get() = max(0f, maxDuration - elapsed)

    val availableTroops: MutableMap<TroopType, Int> = playerArmy.filterValues { it > 0 }.toMutableMap()
    val availableSpells: MutableMap<SpellType, Int> = playerSpells.filterValues { it > 0 }.toMutableMap()

    val buildings: List<BattleBuilding> = enemy.buildings.map { b ->
        val st = GameData.buildingStats(b.type, b.level)
        BattleBuilding(
            instance = b,
            center = KingdomMap.buildingCenterWorld(b),
            maxHp = st.maxHp,
            hp = st.maxHp.toFloat(),
            dps = st.dps,
        )
    }

    val units = mutableListOf<BattleUnit>()
    val projectiles = mutableListOf<BattleProjectile>()
    val spellsActive = mutableListOf<SpellEffectZone>()
    val particles = mutableListOf<BattleParticle>()
    val popups = mutableListOf<FloatingText>()

    private var nextUnitId = 1
    var selectedTroop: TroopType? = availableTroops.keys.firstOrNull()
    var selectedSpell: SpellType? = null

    var troopsDeployed = 0
        private set
    var spellsCast = 0
        private set
    var defensesDestroyed = 0
        private set
    var goldLooted = 0L
        private set
    var elixirLooted = 0L
        private set
    var darkLooted = 0L
        private set
    var summary: BattleSummary? = null
        private set

    // Non-wall, non-trap buildings count toward 100% destruction
    private val countableBuildings get() = buildings.filter { !it.instance.type.isWall && !it.instance.type.isTrap }

    val destructionPct: Int
        get() {
            val all = countableBuildings
            if (all.isEmpty()) return 100
            return ((all.count { it.destroyed } * 100f) / all.size).toInt().coerceIn(0, 100)
        }

    val townHallDestroyed: Boolean
        get() = buildings.any { it.instance.type == BuildingType.TOWN_HALL && it.destroyed }

    val stars: Int
        get() {
            var s = 0
            if (destructionPct >= 50) s++
            if (townHallDestroyed) s++
            if (destructionPct >= 100) s++
            return s
        }

    private var previousStars = 0

    fun selectTroop(type: TroopType) {
        if ((availableTroops[type] ?: 0) > 0) {
            selectedTroop = type
            selectedSpell = null
        }
    }

    fun selectSpell(type: SpellType) {
        if ((availableSpells[type] ?: 0) > 0) {
            selectedSpell = type
            selectedTroop = null
        }
    }

    fun deployAt(world: Point): String? {
        if (phase == BattlePhase.ENDED) return "Battle has ended."
        val spell = selectedSpell
        if (spell != null) return castSpellAt(spell, world)
        val troop = selectedTroop ?: availableTroops.entries.firstOrNull { it.value > 0 }?.key
            ?: return "No troops remaining!"
        val left = availableTroops[troop] ?: 0
        if (left <= 0) return "Out of ${troop.title}s."
        val (gx, gy) = KingdomMap.worldToGrid(world.x, world.y)
        if (!KingdomMap.canDeployAt(gx, gy, buildings.map { it.instance })) {
            onSound(SoundCue.ERROR)
            return "Deploy outside the red fortress zone!"
        }
        if (phase == BattlePhase.PREP) phase = BattlePhase.ACTIVE
        if (left == 1) availableTroops.remove(troop) else availableTroops[troop] = left - 1
        if (troop !in availableTroops) {
            selectedTroop = availableTroops.keys.firstOrNull()
        }
        val lv = (troopLevels[troop] ?: 1).coerceIn(1, 10)
        val st = GameData.troopStats(troop, lv)
        val px = world.x.coerceIn(KingdomMap.TILE, KingdomMap.WORLD_W - KingdomMap.TILE)
        val py = world.y.coerceIn(KingdomMap.TILE, KingdomMap.WORLD_H - KingdomMap.TILE)
        val unit = BattleUnit(
            id = nextUnitId++,
            type = troop,
            level = lv,
            pos = Point(px, py),
            maxHp = st.hp.toFloat(),
            hp = st.hp.toFloat(),
            dps = st.dps.toFloat(),
        )
        units += unit
        troopsDeployed++
        spawnBurst(px, py, 0xFFE8F5FF.toInt(), 7, 50f)
        onSound(SoundCue.DEPLOY)
        return null
    }

    private fun castSpellAt(spell: SpellType, world: Point): String? {
        val left = availableSpells[spell] ?: 0
        if (left <= 0) return "No ${spell.title} left."
        if (phase == BattlePhase.PREP) phase = BattlePhase.ACTIVE
        if (left == 1) availableSpells.remove(spell) else availableSpells[spell] = left - 1
        if (spell !in availableSpells) {
            selectedSpell = null
            selectedTroop = availableTroops.keys.firstOrNull()
        }
        val radiusPx = spell.radiusTiles * KingdomMap.TILE
        val power = GameData.spellPower(spell, labLevel)
        spellsActive += SpellEffectZone(spell, world, radiusPx, spell.duration, spell.duration, power)
        spellsCast++
        onSound(if (spell == SpellType.HEAL) SoundCue.HEAL else SoundCue.MAGIC)
        popups += FloatingText(world.x, world.y - 16f, spell.title, spell.color, 1.0f)
        if (spell == SpellType.STORM) {
            onShake(7f)
            spawnBurst(world.x, world.y, 0xFF7CEEFF.toInt(), 24, 130f)
            for (b in buildings) {
                if (!b.destroyed && !b.instance.type.isTrap && dist(world, b.center) <= radiusPx) {
                    damageBuilding(b, power)
                }
            }
        } else if (spell == SpellType.FROST) {
            spawnBurst(world.x, world.y, 0xFFC4F8FF.toInt(), 18, 95f)
            for (b in buildings) {
                if (!b.destroyed && dist(world, b.center) <= radiusPx) {
                    b.frozenTimer = max(b.frozenTimer, spell.duration)
                }
            }
        } else {
            spawnBurst(world.x, world.y, spell.color, 16, 85f)
        }
        return null
    }

    fun step(rawDt: Float) {
        val dt = rawDt.coerceIn(0f, 0.05f)
        updateParticles(dt)
        if (phase != BattlePhase.ACTIVE) return
        elapsed += dt

        // 1. Update spells
        val spIter = spellsActive.iterator()
        while (spIter.hasNext()) {
            val z = spIter.next()
            z.remaining -= dt
            z.pulseTimer -= dt
            if (z.type == SpellType.HEAL && z.pulseTimer <= 0f) {
                z.pulseTimer = 0.4f
                for (u in units) {
                    if (u.alive && dist(u.pos, z.center) <= z.radiusPx) {
                        val healed = min(u.maxHp - u.hp, z.power * 0.4f)
                        if (healed > 0f) {
                            u.hp += healed
                            spawnBurst(u.pos.x, u.pos.y, 0xFF72FFB2.toInt(), 3, 28f)
                        }
                    }
                }
            }
            if (z.remaining <= 0f) spIter.remove()
        }

        // 2. Update buildings (defenses, traps, flashes)
        for (b in buildings) {
            b.recoil = max(0f, b.recoil - dt * 5f)
            b.hitFlash = max(0f, b.hitFlash - dt * 4f)
            if (b.destroyed) continue
            if (b.frozenTimer > 0f) {
                b.frozenTimer = max(0f, b.frozenTimer - dt)
                continue
            }
            if (!b.instance.type.isDefense) continue
            b.cooldown = max(0f, b.cooldown - dt)
            val rangePx = b.instance.type.rangeTiles * KingdomMap.TILE
            if (b.instance.type.isTrap) {
                val trigger = units.firstOrNull { u ->
                    u.alive && !u.type.flying && !u.stealthed && dist(u.pos, b.center) <= rangePx
                }
                if (trigger != null) {
                    b.revealed = true
                    b.destroyed = true
                    onSound(SoundCue.TRAP)
                    onShake(6f)
                    spawnBurst(b.center.x, b.center.y, 0xFFFF7A26.toInt(), 20, 110f)
                    val splash = b.instance.type.splashRadius * KingdomMap.TILE
                    for (u in units) {
                        if (u.alive && !u.type.flying && dist(u.pos, b.center) <= splash) {
                            damageUnit(u, b.dps.toFloat())
                        }
                    }
                }
                continue
            }
            if (b.cooldown > 0f) continue
            val target = findDefenseTarget(b, rangePx) ?: continue
            b.cooldown = b.instance.type.attackInterval
            b.recoil = 1f
            fireDefense(b, target)
        }

        // 3. Update units (AI targeting, wall breaching, movement, attacks, death anims)
        for (u in units) {
            u.hitFlash = max(0f, u.hitFlash - dt * 4f)
            u.animTime += dt
            if (!u.alive) {
                u.deathTimer += dt
                u.anim = AnimState.DEATH
                continue
            }
            u.attackCooldown = max(0f, u.attackCooldown - dt)
            val furyMult = if (spellsActive.any { it.type == SpellType.FURY && dist(u.pos, it.center) <= it.radiusPx }) 1.4f else 1f
            val speedPx = u.type.moveSpeed * KingdomMap.TILE * (if (furyMult > 1f) 1.32f else 1f)
            val rangePx = u.type.rangeTiles * KingdomMap.TILE

            if (u.type == TroopType.HEALER) {
                val ally = units.filter { it.alive && it.id != u.id && !it.type.flying && it.hp < it.maxHp }
                    .minByOrNull { it.hp / it.maxHp }
                if (ally != null) {
                    val d = dist(u.pos, ally.pos)
                    u.facingRight = ally.pos.x >= u.pos.x
                    if (d <= rangePx) {
                        u.anim = AnimState.ATTACK
                        if (u.attackCooldown <= 0f) {
                            u.attackCooldown = u.type.attackInterval
                            val healAmt = u.dps * 1.15f * furyMult
                            ally.hp = min(ally.maxHp, ally.hp + healAmt)
                            projectiles += BattleProjectile(
                                ProjectileKind.HEAL_RAY, u.pos, u.pos, ally.pos,
                                targetUnitId = ally.id, fromPlayer = true, damage = 0f,
                                splashRadiusPx = 0f, speed = 420f, duration = 0.22f,
                            )
                            onSound(SoundCue.HEAL)
                        }
                    } else {
                        u.anim = AnimState.WALK
                        val step = min(d, speedPx * dt)
                        u.pos = Point(u.pos.x + (ally.pos.x - u.pos.x) / d * step,
                            u.pos.y + (ally.pos.y - u.pos.y) / d * step)
                    }
                } else {
                    u.anim = AnimState.IDLE
                }
                continue
            }

            val goal = findUnitTarget(u)
            if (goal == null) {
                u.anim = AnimState.IDLE
                continue
            }
            val d = dist(u.pos, goal.center)
            u.facingRight = goal.center.x >= u.pos.x
            val reach = rangePx + (goal.instance.type.sizeTiles * KingdomMap.TILE * 0.42f)
            if (d <= reach) {
                u.anim = AnimState.ATTACK
                if (u.attackCooldown <= 0f) {
                    u.attackCooldown = u.type.attackInterval / furyMult
                    performUnitAttack(u, goal, furyMult)
                }
            } else {
                // Ground melee/short-range check if a wall blocks direct step
                val nx = (goal.center.x - u.pos.x) / max(1f, d)
                val ny = (goal.center.y - u.pos.y) / max(1f, d)
                val nextPos = Point(u.pos.x + nx * speedPx * dt, u.pos.y + ny * speedPx * dt)
                val blockingWall = if (!u.type.flying) buildings.firstOrNull { w ->
                    w.instance.type.isWall && !w.destroyed && dist(nextPos, w.center) < KingdomMap.TILE * 0.62f
                } else null
                if (blockingWall != null) {
                    u.anim = AnimState.ATTACK
                    if (u.attackCooldown <= 0f) {
                        u.attackCooldown = u.type.attackInterval / furyMult
                        performUnitAttack(u, blockingWall, furyMult)
                    }
                } else {
                    u.anim = AnimState.WALK
                    u.pos = nextPos
                }
            }
        }

        // 4. Advance projectiles
        val pIter = projectiles.iterator()
        while (pIter.hasNext()) {
            val p = pIter.next()
            p.progress = min(1f, p.progress + dt / max(0.05f, p.duration))
            p.pos = Point(
                p.start.x + (p.target.x - p.start.x) * p.progress,
                p.start.y + (p.target.y - p.start.y) * p.progress,
            )
            if (p.progress >= 1f) {
                resolveProjectile(p)
                pIter.remove()
            }
        }

        // Star fanfare check
        val curStars = stars
        if (curStars > previousStars) {
            previousStars = curStars
            onSound(SoundCue.STAR)
            popups += FloatingText(KingdomMap.WORLD_W / 2f, KingdomMap.WORLD_H / 2f - 40f,
                "★ $curStars Star${if (curStars > 1) "s" else ""}!", 0xFFFFDF59.toInt(), 1.2f)
        }

        // End conditions: 100% cleared, timer expired, or all deployed dead & none left
        val allCleared = destructionPct >= 100
        val noTroopsLeft = availableTroops.values.sum() == 0 && units.none { it.alive }
        if (allCleared || elapsed >= maxDuration || noTroopsLeft) {
            endBattle()
        }
    }

    private fun findDefenseTarget(b: BattleBuilding, rangePx: Float): BattleUnit? =
        units.filter { u ->
            u.alive && !u.stealthed &&
                ((u.type.flying && b.instance.type.targetsAir) || (!u.type.flying && b.instance.type.targetsGround)) &&
                dist(b.center, u.pos) <= rangePx
        }.minByOrNull { dist(b.center, it.pos) }

    private fun fireDefense(b: BattleBuilding, target: BattleUnit) {
        val dmg = b.dps * b.instance.type.attackInterval
        val kind = when (b.instance.type) {
            BuildingType.ARCHER_TOWER -> { onSound(SoundCue.ARROW); ProjectileKind.ARROW }
            BuildingType.CANNON -> { onSound(SoundCue.CANNON); ProjectileKind.CANNONBALL }
            BuildingType.MORTAR -> { onSound(SoundCue.MORTAR); ProjectileKind.MORTAR_SHELL }
            BuildingType.WIZARD_TOWER -> { onSound(SoundCue.MAGIC); ProjectileKind.MAGIC_BOLT }
            BuildingType.AIR_DEFENSE -> { onSound(SoundCue.ROCKET_OR_EXPLOSION); ProjectileKind.ROCKET }
            else -> ProjectileKind.ARROW
        }
        val speed = when (kind) {
            ProjectileKind.ARROW -> 460f
            ProjectileKind.CANNONBALL -> 360f
            ProjectileKind.MORTAR_SHELL -> 210f
            ProjectileKind.MAGIC_BOLT -> 330f
            ProjectileKind.ROCKET -> 410f
            else -> 360f
        }
        val d = dist(b.center, target.pos)
        projectiles += BattleProjectile(
            kind = kind, start = b.center, pos = b.center, target = target.pos,
            targetUnitId = target.id, fromPlayer = false, damage = dmg,
            splashRadiusPx = b.instance.type.splashRadius * KingdomMap.TILE,
            speed = speed, duration = max(0.14f, d / speed),
        )
    }

    private fun findUnitTarget(u: BattleUnit): BattleBuilding? {
        val aliveBuildings = buildings.filter { !it.destroyed && !it.instance.type.isTrap && !it.instance.type.isWall }
        if (aliveBuildings.isEmpty()) return null
        val preferred = when (u.type.preference) {
            TargetPreference.DEFENSES -> aliveBuildings.filter { it.instance.type.isDefense }
            TargetPreference.RESOURCES -> aliveBuildings.filter {
                it.instance.type in setOf(
                    BuildingType.GOLD_MINE, BuildingType.GOLD_STORAGE,
                    BuildingType.ELIXIR_COLLECTOR, BuildingType.ELIXIR_STORAGE,
                    BuildingType.DARK_EXTRACTOR, BuildingType.TOWN_HALL,
                )
            }
            else -> emptyList()
        }
        val pool = if (preferred.isNotEmpty()) preferred else aliveBuildings
        return pool.minByOrNull { dist(u.pos, it.center) }
    }

    private fun performUnitAttack(u: BattleUnit, target: BattleBuilding, furyMult: Float) {
        var dmg = u.dps * u.type.attackInterval * furyMult
        if (u.stealthed) {
            u.stealthed = false
            dmg *= 2.4f // Shadow Assassin opening ambush!
            popups += FloatingText(u.pos.x, u.pos.y - 24f, "CRIT!", 0xFFFF75EE.toInt(), 0.7f)
        }
        if (u.type == TroopType.GOBLIN && target.instance.type.category == BuildingCategory.ECONOMY) {
            dmg *= 2.0f
        }
        val splashPx = u.type.splashRadius * KingdomMap.TILE
        when (u.type) {
            TroopType.ARCHER -> {
                onSound(SoundCue.ARROW)
                val d = dist(u.pos, target.center)
                projectiles += BattleProjectile(ProjectileKind.ARROW, u.pos, u.pos, target.center,
                    targetBuildingId = target.instance.id, fromPlayer = true, damage = dmg,
                    splashRadiusPx = 0f, speed = 440f, duration = max(0.12f, d / 440f))
            }
            TroopType.MAGE -> {
                onSound(SoundCue.MAGIC)
                val d = dist(u.pos, target.center)
                projectiles += BattleProjectile(ProjectileKind.MAGIC_BOLT, u.pos, u.pos, target.center,
                    targetBuildingId = target.instance.id, fromPlayer = true, damage = dmg,
                    splashRadiusPx = splashPx, speed = 340f, duration = max(0.15f, d / 340f))
            }
            TroopType.DRAGON -> {
                onSound(SoundCue.DRAGON)
                val d = dist(u.pos, target.center)
                projectiles += BattleProjectile(ProjectileKind.FIRE_BREATH, u.pos, u.pos, target.center,
                    targetBuildingId = target.instance.id, fromPlayer = true, damage = dmg,
                    splashRadiusPx = splashPx, speed = 290f, duration = max(0.16f, d / 290f))
            }
            else -> {
                onSound(SoundCue.SWORD)
                damageBuilding(target, dmg)
                if (splashPx > 0f) {
                    for (other in buildings) {
                        if (other !== target && !other.destroyed && !other.instance.type.isTrap &&
                            dist(target.center, other.center) <= splashPx) {
                            damageBuilding(other, dmg * 0.55f)
                        }
                    }
                }
            }
        }
    }

    private fun resolveProjectile(p: BattleProjectile) {
        if (p.kind == ProjectileKind.HEAL_RAY) return
        if (p.fromPlayer) {
            if (p.splashRadiusPx > 0f) {
                spawnBurst(p.target.x, p.target.y,
                    if (p.kind == ProjectileKind.FIRE_BREATH) 0xFFFF8822.toInt() else 0xFF66EEFF.toInt(), 10, 65f)
                for (b in buildings) {
                    if (!b.destroyed && !b.instance.type.isTrap && dist(p.target, b.center) <= p.splashRadiusPx) {
                        damageBuilding(b, p.damage)
                    }
                }
            } else {
                buildings.firstOrNull { it.instance.id == p.targetBuildingId && !it.destroyed }
                    ?.let { damageBuilding(it, p.damage) }
            }
        } else {
            if (p.splashRadiusPx > 0f) {
                if (p.kind == ProjectileKind.MORTAR_SHELL) onShake(4.5f)
                spawnBurst(p.target.x, p.target.y,
                    if (p.kind == ProjectileKind.MAGIC_BOLT) 0xFF68F0FF.toInt() else 0xFFFF9636.toInt(), 12, 72f)
                for (u in units) {
                    if (u.alive && dist(p.target, u.pos) <= p.splashRadiusPx) {
                        val validAir = p.kind == ProjectileKind.MAGIC_BOLT || !u.type.flying
                        if (validAir) damageUnit(u, p.damage)
                    }
                }
            } else {
                units.firstOrNull { it.id == p.targetUnitId && it.alive }?.let { damageUnit(it, p.damage) }
            }
        }
    }

    private fun damageBuilding(b: BattleBuilding, amount: Float) {
        if (b.destroyed || amount <= 0f) return
        b.hp -= amount
        b.hitFlash = 1f
        spawnBurst(b.center.x, b.center.y, 0xFFFFE599.toInt(), 3, 40f)
        if (b.hp <= 0f) {
            b.hp = 0f
            b.destroyed = true
            if (b.instance.type.isDefense) defensesDestroyed++
            onSound(SoundCue.EXPLOSION)
            onShake(if (b.instance.type == BuildingType.TOWN_HALL) 10f else 5f)
            spawnBurst(b.center.x, b.center.y, 0xFFFF7A29.toInt(), 20, 115f)
            spawnBurst(b.center.x, b.center.y, 0xFF5C5852.toInt(), 10, 65f)
            updateLootFromDestruction()
        }
    }

    private fun damageUnit(u: BattleUnit, amount: Float) {
        if (!u.alive || amount <= 0f) return
        u.hitFlash = 1f
        var rem = amount
        if (u.shieldHp > 0f) {
            val absorbed = min(u.shieldHp, rem)
            u.shieldHp -= absorbed
            rem -= absorbed
            spawnBurst(u.pos.x, u.pos.y, 0xFF88D9FF.toInt(), 4, 38f)
        }
        u.hp -= rem
        if (u.hp <= 0f) {
            u.hp = 0f
            u.alive = false
            u.anim = AnimState.DEATH
            u.deathTimer = 0f
            spawnBurst(u.pos.x, u.pos.y, 0xFFE6DDD0.toInt(), 8, 52f)
            // Stone Golem death shockwave!
            if (u.type == TroopType.GOLEM) {
                onSound(SoundCue.EXPLOSION)
                onShake(7f)
                spawnBurst(u.pos.x, u.pos.y, 0xFF7AF0FF.toInt(), 22, 120f)
                for (b in buildings) {
                    if (!b.destroyed && !b.instance.type.isTrap && dist(u.pos, b.center) <= KingdomMap.TILE * 2.5f) {
                        damageBuilding(b, 140f)
                    }
                }
            }
        }
    }

    private fun updateLootFromDestruction() {
        val ratio = destructionPct / 100f
        goldLooted = (enemy.lootGold * ratio).roundToLong()
        elixirLooted = (enemy.lootElixir * ratio).roundToLong()
        darkLooted = (enemy.lootDark * ratio).roundToLong()
    }

    fun endBattle() {
        if (phase == BattlePhase.ENDED) return
        phase = BattlePhase.ENDED
        updateLootFromDestruction()
        val finalStars = stars
        val victory = finalStars >= 1
        val trophyDelta = when {
            finalStars == 3 -> enemy.trophyValue
            finalStars == 2 -> (enemy.trophyValue * 0.7f).roundToInt()
            finalStars == 1 -> (enemy.trophyValue * 0.4f).roundToInt()
            else -> -max(6, enemy.trophyValue / 3)
        }
        summary = BattleSummary(
            victory = victory,
            stars = finalStars,
            destructionPct = destructionPct,
            durationSeconds = elapsed.roundToInt(),
            goldLooted = goldLooted,
            elixirLooted = elixirLooted,
            darkLooted = darkLooted,
            trophyDelta = trophyDelta,
            troopsDeployed = troopsDeployed,
            troopsLost = units.count { !it.alive },
            defensesDestroyed = defensesDestroyed,
            spellsCast = spellsCast,
            enemyName = enemy.name,
            enemyId = enemy.id,
        )
        onSound(if (victory) SoundCue.VICTORY else SoundCue.DEFEAT)
    }

    private fun spawnBurst(x: Float, y: Float, color: Int, count: Int, speed: Float) {
        if (particles.size > 220) return
        for (i in 0 until count) {
            val a = (i.toFloat() / count) * (Math.PI * 2.0).toFloat() + (particles.size % 7) * 0.13f
            val spd = speed * (0.45f + ((i * 37) % 100) / 150f)
            particles += BattleParticle(x, y, cos(a) * spd, sin(a) * spd - 16f, 0.45f, 0.45f, 4f + (i % 4), color)
        }
    }

    private fun updateParticles(dt: Float) {
        val it = particles.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.vy += 85f * dt
            p.life -= dt
            if (p.life <= 0f) it.remove()
        }
        val tIt = popups.iterator()
        while (tIt.hasNext()) {
            val t = tIt.next()
            t.y -= 28f * dt
            t.life -= dt
            if (t.life <= 0f) tIt.remove()
        }
    }

    private fun dist(a: Point, b: Point): Float = hypot(b.x - a.x, b.y - a.y)

    companion object {
        /** Applies battle outcome to PlayerState with validated rewards, stats, missions, and XP. */
        fun applyResult(state: PlayerState, battle: BattleEngine, nowMs: Long): PlayerState {
            val sum = battle.summary ?: return state
            var next = state
            // Deduct deployed troops & cast spells from player army safely
            val remainingTroops = next.army.toMutableMap()
            for (u in battle.units) {
                val c = (remainingTroops[u.type] ?: 0) - 1
                if (c <= 0) remainingTroops.remove(u.type) else remainingTroops[u.type] = c
            }
            val remainingSpells = next.spells.toMutableMap()
            for (s in SpellType.entries) {
                val initial = (state.spells[s] ?: 0)
                val left = (battle.availableSpells[s] ?: 0)
                val spent = max(0, initial - left)
                val finalCount = max(0, (remainingSpells[s] ?: 0) - spent)
                if (finalCount <= 0) remainingSpells.remove(s) else remainingSpells[s] = finalCount
            }
            next = next.copy(army = remainingTroops, spells = remainingSpells)
            next = Economy.addResource(next, ResourceType.GOLD, sum.goldLooted)
            next = Economy.addResource(next, ResourceType.ELIXIR, sum.elixirLooted)
            next = Economy.addResource(next, ResourceType.DARK_ELIXIR, sum.darkLooted)
            val newTrophies = max(0, next.trophies + sum.trophyDelta)
            val st = next.stats.copy(
                battlesWon = next.stats.battlesWon + if (sum.victory) 1 else 0,
                battlesLost = next.stats.battlesLost + if (sum.victory) 0 else 1,
                totalStars = next.stats.totalStars + sum.stars,
                goldLooted = next.stats.goldLooted + sum.goldLooted,
                elixirLooted = next.stats.elixirLooted + sum.elixirLooted,
                darkLooted = next.stats.darkLooted + sum.darkLooted,
                defensesDestroyed = next.stats.defensesDestroyed + sum.defensesDestroyed,
                spellsCast = next.stats.spellsCast + sum.spellsCast,
                maxTrophies = max(next.stats.maxTrophies, newTrophies),
            )
            next = next.copy(
                trophies = newTrophies,
                stats = st,
                defeatedEnemyIds = if (sum.victory) next.defeatedEnemyIds + sum.enemyId else next.defeatedEnemyIds,
                seasonPoints = next.seasonPoints + sum.stars * 18 + if (sum.victory) 15 else 4,
            )
            next = Progression.addXp(next, 25 + sum.stars * 30 + sum.defensesDestroyed * 4)
            if (sum.victory) next = Progression.recordMission(next, "m_win_1", 1, nowMs)
            if (sum.stars > 0) next = Progression.recordMission(next, "m_stars_3", sum.stars, nowMs)
            if (sum.defensesDestroyed > 0) next = Progression.recordMission(next, "m_def_4", sum.defensesDestroyed, nowMs)
            if (sum.spellsCast > 0) next = Progression.recordMission(next, "m_spell_2", sum.spellsCast, nowMs)
            return next
        }
    }
}
