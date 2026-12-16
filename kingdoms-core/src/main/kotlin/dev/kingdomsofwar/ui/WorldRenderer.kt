package dev.kingdomsofwar.ui

import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import dev.first2d.engine.render.Align
import dev.first2d.engine.render.Fit
import dev.first2d.engine.render.Surface
import dev.first2d.engine.render.Weight
import dev.first2d.engine.render.image
import dev.kingdomsofwar.data.*
import dev.kingdomsofwar.economy.Economy
import dev.kingdomsofwar.sim.*
import dev.kingdomsofwar.world.KingdomMap
import dev.kingdomsofwar.world.MapCamera
import dev.kingdomsofwar.world.TileKind
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/**
 * Renders the lush fantasy Kingdom world and real-time RTS battles on First2D's Surface boundary.
 */
object WorldRenderer {
    fun drawTerrain(s: Surface, cam: MapCamera, time: Float, showGrid: Boolean) {
        val t = KingdomMap.TILE
        val scale = cam.effectiveScale
        val visStart = cam.screenToWorld(Point(cam.viewport.x, cam.viewport.y))
        val visEnd = cam.screenToWorld(Point(cam.viewport.right, cam.viewport.bottom))
        val minGx = (visStart.x / t).toInt().coerceAtLeast(0)
        val maxGx = ((visEnd.x / t).toInt() + 1).coerceAtMost(KingdomMap.GRID - 1)
        val minGy = (visStart.y / t).toInt().coerceAtLeast(0)
        val maxGy = ((visEnd.y / t).toInt() + 1).coerceAtMost(KingdomMap.GRID - 1)

        // Base ocean/meadow fill behind everything
        s.rect(cam.viewport, 0xFF3E6E33.toInt())

        for (gy in minGy..maxGy) {
            for (gx in minGx..maxGx) {
                val box = cam.worldRectToScreen(gx * t, gy * t, t + 0.6f, t + 0.6f)
                val kind = KingdomMap.tileAt(gx, gy)
                val col = when (kind) {
                    TileKind.GRASS -> 0xFF66AC49.toInt()
                    TileKind.GRASS_ALT -> 0xFF5CA242.toInt()
                    TileKind.ROAD -> 0xFFC5AE7F.toInt()
                    TileKind.RIVER -> 0xFF3594D6.toInt()
                    TileKind.LAKE -> 0xFF2B88C9.toInt()
                    TileKind.BRIDGE -> 0xFF9C6B3C.toInt()
                    TileKind.MOUNTAIN -> 0xFF507A43.toInt()
                    TileKind.BORDER -> 0xFF478339.toInt()
                }
                s.rect(box, col)
                if (kind == TileKind.ROAD) {
                    // Cobblestone highlights
                    s.rect(box.inset(box.w * 0.14f), 0x26FFF0CE, 3f)
                    if ((gx + gy) % 2 == 0) {
                        s.rect(Box(box.x + box.w * 0.18f, box.y + box.h * 0.22f, box.w * 0.26f, box.h * 0.18f), 0x337A6444, 2f)
                    }
                } else if (kind == TileKind.RIVER || kind == TileKind.LAKE) {
                    val ripple = sin(time * 2.4f + gx * 0.9f + gy * 0.7f)
                    if (ripple > 0.25f) {
                        val rw = box.w * 0.55f
                        val rx = box.x + (box.w - rw) / 2f + ripple * 3f * scale
                        s.rect(Box(rx, box.y + box.h * 0.42f, rw, (2.4f * scale).coerceAtLeast(1.5f)), 0x66C7F0FF, 2f)
                    }
                } else if (kind == TileKind.BRIDGE) {
                    // Plank seams & wooden railing posts
                    for (p in 0..2) {
                        val px = box.x + box.w * (p / 3f)
                        s.line(px, box.y, px, box.bottom, 0xFF6B421E.toInt(), (1.5f * scale).coerceAtLeast(1f))
                    }
                    s.rect(Box(box.x, box.y, box.w, 4f * scale), 0xFF6E431E.toInt())
                    s.rect(Box(box.x, box.bottom - 4f * scale, box.w, 4f * scale), 0xFF6E431E.toInt())
                }
                if (showGrid && gx in KingdomMap.BUILD_MIN..KingdomMap.BUILD_MAX && gy in KingdomMap.BUILD_MIN..KingdomMap.BUILD_MAX) {
                    s.rect(box, 0x16FFFFFF, 0f, 0.7f)
                }
            }
        }

        // Outer border scenic props (mountains, forests, boulders)
        for (prop in KingdomMap.scenicProps) {
            val sway = if (prop.sprite.contains("tree")) sin(time * 1.4f + prop.x * 0.03f) * 1.8f else 0f
            val box = cam.worldRectToScreen(prop.x + sway, prop.y, prop.w, prop.h)
            if (box.right < cam.viewport.x || box.x > cam.viewport.right || box.bottom < cam.viewport.y || box.y > cam.viewport.bottom) continue
            s.image(prop.sprite, box, Fit.CONTAIN)
        }
    }

    fun drawHomeKingdom(
        s: Surface,
        cam: MapCamera,
        state: PlayerState,
        selectedBuildingId: String?,
        movingBuildingId: String?,
        ghostType: BuildingType?,
        ghostGrid: Pair<Int, Int>?,
        time: Float,
        nowMs: Long,
        showGrid: Boolean,
    ) {
        drawTerrain(s, cam, time, showGrid || ghostType != null || movingBuildingId != null)
        val t = KingdomMap.TILE

        // Courtyard border outline
        val yard = cam.worldRectToScreen(
            KingdomMap.BUILD_MIN * t,
            KingdomMap.BUILD_MIN * t,
            (KingdomMap.BUILD_MAX - KingdomMap.BUILD_MIN + 1) * t,
            (KingdomMap.BUILD_MAX - KingdomMap.BUILD_MIN + 1) * t,
        )
        s.rect(yard, 0x38FFFFFF, 6f, 1.5f)

        // Obstacles
        for (o in state.obstacles) {
            val sway = if (o.kind.contains("tree")) sin(time * 1.6f + o.gridX) * 1.5f else 0f
            val box = cam.worldRectToScreen(o.gridX * t - 4f + sway, o.gridY * t - 14f, t + 8f, t + 18f)
            s.image("sprites/${o.kind}.png", box, Fit.CONTAIN)
        }

        // Depth-sorted buildings
        val sorted = state.buildings.sortedWith(compareBy({ it.gridY + it.type.sizeTiles }, { it.gridX }))
        for (b in sorted) {
            val isSelected = b.id == selectedBuildingId
            val isMoving = b.id == movingBuildingId
            val sz = b.type.sizeTiles * t
            val foot = cam.worldRectToScreen(b.gridX * t, b.gridY * t, sz, sz)
            if (isSelected) {
                if (b.type.isDefense && b.type.rangeTiles > 0f) {
                    val c = KingdomMap.buildingCenterWorld(b)
                    val r = b.type.rangeTiles * t
                    val ring = cam.worldRectToScreen(c.x - r, c.y - r, r * 2f, r * 2f)
                    s.oval(ring, 0x20FFFFFF)
                    s.oval(ring, 0x99F5C642.toInt(), 2f)
                }
                s.rect(foot.inset(-3f), 0x44FFD659, 8f)
                s.rect(foot.inset(-3f), KoWPalette.gold, 8f, 2.2f)
            }
            // Wall connector bars to neighbor walls
            if (b.type.isWall) {
                val hasRight = state.buildings.any { it.type.isWall && it.gridX == b.gridX + 1 && it.gridY == b.gridY }
                val hasDown = state.buildings.any { it.type.isWall && it.gridX == b.gridX && it.gridY == b.gridY + 1 }
                if (hasRight) s.rect(cam.worldRectToScreen((b.gridX + 0.5f) * t, b.gridY * t + 10f, t, t - 20f), 0xFF9C907E.toInt(), 3f)
                if (hasDown) s.rect(cam.worldRectToScreen(b.gridX * t + 10f, (b.gridY + 0.5f) * t, t - 20f, t), 0xFF8C8170.toInt(), 3f)
            }
            val bob = if (b.type == BuildingType.WIZARD_TOWER || b.type == BuildingType.LABORATORY) sin(time * 2.6f + b.gridX) * 2.5f else 0f
            val drawBox = Box(foot.x - foot.w * 0.1f, foot.y - foot.h * 0.24f + bob, foot.w * 1.2f, foot.h * 1.2f)
            val op = if (isMoving) 0.45f else if (b.type.isTrap) 0.85f else 1f
            s.image(b.type.sprite, drawBox, Fit.CONTAIN, opacity = op)

            // Level badge on non-wall buildings when selected or major
            if (!b.type.isWall && (isSelected || b.type == BuildingType.TOWN_HALL || b.type == BuildingType.CLAN_CASTLE)) {
                val badge = Box(foot.cx - 12f, foot.y - 6f, 24f, 15f)
                s.rect(badge, 0xD0151E28.toInt(), 5f)
                s.text("L${b.level}", badge.cx, badge.cy, 9.5f, KoWPalette.textGold, Weight.BOLD, Align.CENTER)
            }

            // Upgrade scaffolding & progress bar
            if (b.isUpgrading(nowMs)) {
                val rem = b.remainingSeconds(nowMs)
                val total = GameData.buildingStats(b.type, (b.level + 1).coerceAtMost(b.type.maxLevel)).buildSeconds.coerceAtLeast(1)
                val frac = 1f - (rem.toFloat() / total).coerceIn(0f, 1f)
                val bar = Box(foot.x + 4f, foot.y - 16f, (foot.w - 8f).coerceAtLeast(38f), 11f)
                s.rect(bar, 0xDF101822.toInt(), 5f)
                s.rect(Box(bar.x + 1.5f, bar.y + 1.5f, (bar.w - 3f) * frac, bar.h - 3f), KoWPalette.gold, 4f)
                s.text(Economy.formatDuration(rem), bar.cx, bar.y - 6f, 10f, KoWPalette.text, Weight.BOLD, Align.CENTER)
            }

            // Bouncing floating collect bubble when collector holds >= 10 resource
            val prodRes = Economy.producedResource(b)
            if (prodRes != null && b.storedResource >= 10L && !b.isUpgrading(nowMs)) {
                val bounce = abs(sin(time * 3.1f + b.gridX)) * 5f
                val bubble = Box(foot.cx - 13f, foot.y - 26f - bounce, 26f, 26f)
                s.oval(bubble, 0xE8FFFFFF.toInt())
                s.oval(bubble, prodRes.color, 2f)
                s.image(prodRes.icon, bubble.inset(4f), Fit.CONTAIN)
            }
        }

        // Animated patrolling garrison troops near army camp / crossroads for living kingdom feel
        drawAmbientGarrison(s, cam, state, time)

        // Ghost placement preview
        if (ghostType != null && ghostGrid != null) {
            val (gx, gy) = ghostGrid
            val valid = KingdomMap.canPlace(ghostType, gx, gy, state.buildings, state.obstacles, movingBuildingId)
            val sz = ghostType.sizeTiles * t
            val box = cam.worldRectToScreen(gx * t, gy * t, sz, sz)
            s.rect(box, if (valid) 0x5533E87A else 0x66FF4444, 6f)
            s.rect(box, if (valid) 0xFF33E87A.toInt() else 0xFFFF4444.toInt(), 6f, 2.5f)
            val drawBox = Box(box.x - box.w * 0.1f, box.y - box.h * 0.24f, box.w * 1.2f, box.h * 1.2f)
            s.image(ghostType.sprite, drawBox, Fit.CONTAIN, opacity = 0.85f)
        }
    }

    private fun drawAmbientGarrison(s: Surface, cam: MapCamera, state: PlayerState, time: Float) {
        val sample = state.army.entries.filter { it.value > 0 }.flatMap { (t, c) -> List(c.coerceAtMost(2)) { t } }.take(6)
        sample.forEachIndexed { idx, troop ->
            val a = time * 0.45f + idx * 1.08f
            val wx = 15.5f * KingdomMap.TILE + kotlin.math.cos(a) * (150f + (idx % 2) * 50f)
            val wy = 16.0f * KingdomMap.TILE + sin(a * 0.8f) * (110f + (idx % 3) * 35f)
            val sz = 36f * cam.effectiveScale
            val p = cam.worldToScreen(Point(wx, wy))
            val frame = ((time * 6f).toInt() + idx) % 4
            s.spriteFrame(troop.sprite, frame, 1, 4, 4, Box(p.x - sz / 2f, p.y - sz * 0.8f, sz, sz))
        }
    }

    fun drawBattle(s: Surface, cam: MapCamera, battle: BattleEngine, time: Float) {
        drawTerrain(s, cam, time, false)
        val t = KingdomMap.TILE

        // In PREP phase, show subtle red restricted deployment boundary around enemy buildings
        if (battle.phase == BattlePhase.PREP) {
            for (b in battle.buildings) {
                if (b.instance.type.isTrap) continue
                val box = cam.worldRectToScreen(
                    (b.instance.gridX - 1) * t, (b.instance.gridY - 1) * t,
                    (b.instance.type.sizeTiles + 2) * t, (b.instance.type.sizeTiles + 2) * t,
                )
                s.rect(box, 0x22FF4444, 4f)
            }
        }

        // Spell effect zones under units
        for (z in battle.spellsActive) {
            val r = z.radiusPx
            val box = cam.worldRectToScreen(z.center.x - r, z.center.y - r, r * 2f, r * 2f)
            val alpha = ((z.remaining / z.duration).coerceIn(0f, 1f) * 85).toInt()
            val fill = (z.type.color and 0x00FFFFFF) or (alpha shl 24)
            s.oval(box, fill)
            s.oval(box, z.type.color, 2.5f)
        }

        // Buildings sorted by Y
        val sorted = battle.buildings.sortedWith(compareBy({ it.instance.gridY + it.instance.type.sizeTiles }, { it.instance.gridX }))
        for (b in sorted) {
            val sz = b.instance.type.sizeTiles * t
            val foot = cam.worldRectToScreen(b.instance.gridX * t, b.instance.gridY * t, sz, sz)
            if (!b.revealed) continue
            if (b.destroyed) {
                if (!b.instance.type.isTrap) {
                    s.rect(foot.inset(4f), 0x883D362E.toInt(), 6f)
                    s.rect(foot.inset(10f), 0x88241F1A.toInt(), 4f)
                }
                continue
            }
            val recoilOffset = b.recoil * 3f
            val drawBox = Box(foot.x - foot.w * 0.1f, foot.y - foot.h * 0.24f + recoilOffset, foot.w * 1.2f, foot.h * 1.2f)
            s.image(b.instance.type.sprite, drawBox, Fit.CONTAIN)
            if (b.frozenTimer > 0f) {
                s.oval(foot.inset(-2f), 0x5575ECFF)
                s.oval(foot.inset(-2f), 0xFFB8F8FF.toInt(), 2f)
            }
            if (b.hitFlash > 0.1f) {
                s.rect(foot, 0x44FFFFFF, 6f)
            }
            if (b.hp < b.maxHp) {
                val bw = max(24f, foot.w - 6f)
                val bar = Box(foot.cx - bw / 2f, foot.y - 10f, bw, 5.5f)
                s.rect(bar, 0xAA0E141C.toInt(), 3f)
                val frac = (b.hp / b.maxHp).coerceIn(0f, 1f)
                s.rect(Box(bar.x + 1f, bar.y + 1f, (bar.w - 2f) * frac, bar.h - 2f),
                    if (frac > 0.5f) 0xFF42E075.toInt() else 0xFFFFB238.toInt(), 2f)
            }
        }

        // Units sorted by Y (flying rendered after ground)
        val sortedUnits = battle.units.sortedWith(compareBy({ if (it.type.flying) 1 else 0 }, { it.pos.y }))
        for (u in sortedUnits) {
            if (!u.alive && u.deathTimer > 0.9f) continue
            val col = if (u.alive) ((u.animTime * 8f).toInt() % 4) else ((u.deathTimer * 4.5f).toInt()).coerceIn(0, 3)
            val sz = (if (u.type in setOf(TroopType.GIANT, TroopType.GOLEM, TroopType.DRAGON)) 52f else 38f) * cam.effectiveScale
            val p = cam.worldToScreen(u.pos)
            val dest = Box(p.x - sz / 2f, p.y - sz * 0.78f, sz, sz)
            val op = if (u.stealthed) 0.45f else if (!u.alive) (1f - u.deathTimer).coerceIn(0.1f, 1f) else 1f
            if (u.shieldHp > 0f && u.alive) {
                s.oval(Box(p.x - sz * 0.42f, p.y - sz * 0.55f, sz * 0.84f, sz * 0.5f), 0x444AD2FF)
                s.oval(Box(p.x - sz * 0.42f, p.y - sz * 0.55f, sz * 0.84f, sz * 0.5f), 0xAA7CEEFF.toInt(), 1.6f)
            }
            s.spriteFrame(u.type.sprite, col, u.anim.row, 4, 4, dest, flipX = !u.facingRight, opacity = op)
            if (u.alive && u.hp < u.maxHp) {
                val bw = 24f * cam.effectiveScale.coerceAtLeast(0.8f)
                val bar = Box(p.x - bw / 2f, dest.y - 4f, bw, 4f)
                s.rect(bar, 0xCC0D131A.toInt(), 2f)
                val frac = (u.hp / u.maxHp).coerceIn(0f, 1f)
                s.rect(Box(bar.x + 0.5f, bar.y + 0.5f, (bar.w - 1f) * frac, bar.h - 1f),
                    if (frac > 0.4f) 0xFF42F58A.toInt() else 0xFFFF5252.toInt(), 1.5f)
            }
        }

        // Projectiles
        for (p in battle.projectiles) {
            val arc = if (p.kind == ProjectileKind.MORTAR_SHELL || p.kind == ProjectileKind.ARROW)
                sin(p.progress * Math.PI).toFloat() * (if (p.kind == ProjectileKind.MORTAR_SHELL) 78f else 22f) else 0f
            val screenPos = cam.worldToScreen(Point(p.pos.x, p.pos.y - arc))
            val startPos = cam.worldToScreen(p.start)
            val endPos = cam.worldToScreen(p.target)
            when (p.kind) {
                ProjectileKind.HEAL_RAY -> s.line(startPos.x, startPos.y - 12f, endPos.x, endPos.y - 8f, 0xBB62FFB8.toInt(), 4f)
                ProjectileKind.ARROW -> s.line(screenPos.x - 5f, screenPos.y - 2f, screenPos.x + 5f, screenPos.y + 2f, 0xFFFFEE99.toInt(), 2.2f)
                ProjectileKind.CANNONBALL -> s.oval(Box(screenPos.x - 5f, screenPos.y - 5f, 10f, 10f), 0xFF23272E.toInt())
                ProjectileKind.MORTAR_SHELL -> {
                    val sh = cam.worldToScreen(p.pos)
                    s.oval(Box(sh.x - 6f, sh.y - 4f, 12f, 8f), 0x44000000)
                    s.oval(Box(screenPos.x - 8f, screenPos.y - 8f, 16f, 16f), 0xFF2B2E35.toInt())
                    s.oval(Box(screenPos.x - 4f, screenPos.y - 6f, 7f, 7f), 0xFFFF8822.toInt())
                }
                ProjectileKind.MAGIC_BOLT -> s.oval(Box(screenPos.x - 6f, screenPos.y - 6f, 12f, 12f), 0xFF66EEFF.toInt())
                ProjectileKind.FIRE_BREATH -> s.oval(Box(screenPos.x - 8f, screenPos.y - 8f, 16f, 16f), 0xFFFF7A1A.toInt())
                ProjectileKind.ROCKET -> s.oval(Box(screenPos.x - 5f, screenPos.y - 9f, 10f, 18f), 0xFFEB4034.toInt())
            }
        }

        // Particles
        for (pt in battle.particles) {
            val sp = cam.worldToScreen(Point(pt.x, pt.y))
            val alpha = ((pt.life / pt.maxLife).coerceIn(0f, 1f) * 255).toInt()
            val c = (pt.color and 0x00FFFFFF) or (alpha shl 24)
            s.oval(Box(sp.x - pt.size / 2f, sp.y - pt.size / 2f, pt.size, pt.size), c)
        }

        // Floating text
        for (ft in battle.popups) {
            val sp = cam.worldToScreen(Point(ft.x, ft.y))
            val alpha = ((ft.life / ft.maxLife).coerceIn(0f, 1f) * 255).toInt()
            val c = (ft.color and 0x00FFFFFF) or (alpha shl 24)
            s.text(ft.text, sp.x, sp.y, 13.5f, c, Weight.BOLD, Align.CENTER)
        }
    }
}
