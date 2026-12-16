package dev.first2d.engine.core

import dev.first2d.engine.core.Game.Host
import dev.first2d.engine.scene.GameObject
import dev.first2d.engine.scene.Role
import dev.first2d.engine.physics.overlaps
import dev.first2d.engine.sprite.Sprite
import kotlin.math.hypot

/**
 * Fixed-step arcade combat for top-down scenes: player shells, pursuing raiders that fire back,
 * lives and respawn grace. The host owns presentation, contact damage and scene state; this class
 * only moves and counts. Stepping is skipped entirely outside tank-shooter scenes.
 */
internal class TankCombat(private val host: Host) {
    var facing = 90f
        private set
    var cooldown = 0f
        private set
    var invulnerability = 0f
        private set
    var lives = 3
        private set
    private val enemyFire = mutableMapOf<String, Float>()
    private val shells = mutableListOf<TankShell>()
    private val dead = mutableSetOf<String>()
    private val enemies = mutableListOf<GameObject>()

    val kills get() = dead.size
    fun isDead(id: String) = id in dead
    val enemyCount get() = enemies.count { it.id !in dead }

    fun reset(objects: List<GameObject>) {
        shells.clear(); dead.clear(); enemyFire.clear(); cooldown = 0f; facing = 90f; invulnerability = 0f; lives = 3
        enemies.clear(); enemies += objects.filter { it.role == Role.HAZARD }
    }

    fun forget(id: String) { dead -= id; enemyFire -= id; enemies.removeAll { it.id == id } }

    /** A script instance of a hazard joins the fight. */
    fun enlist(obj: GameObject) { if (obj.role == Role.HAZARD && enemies.none { it.id == obj.id }) enemies += obj }

    /** Contact with a raider costs one life. Returns true when the tank was destroyed. */
    fun contactDamage(): Boolean {
        if (invulnerability > 0f) return false
        lives--
        if (lives <= 0) return true
        invulnerability = 1.2f
        return false
    }

    fun step(dt: Float, fire: Boolean, axis: Int, vertical: Int, world: dev.first2d.engine.core.Box, active: List<GameObject>) {
        cooldown = (cooldown - dt).coerceAtLeast(0f)
        invulnerability = (invulnerability - dt).coerceAtLeast(0f)
        if (axis != 0) facing = if (axis > 0) 90f else 270f
        else if (vertical != 0) facing = if (vertical > 0) 180f else 0f
        val player = host.player() ?: return
        if (fire && cooldown <= 0f && lives > 0) {
            val direction = tankVelocity(facing, 560f)
            shells += TankShell(player.x + direction.x * .04f, player.y + direction.y * .04f, direction.x, direction.y, false, "player")
            cooldown = .22f
        }
        val playerCenter = Point(player.x, player.y)
        for (enemy in enemies) {
            if (enemy.id in dead || !host.isActive(enemy.id)) continue
            val at = host.poseOf(enemy)
            val dx = playerCenter.x - at.x; val dy = playerCenter.y - at.y
            val distance = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            val aim = Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f
            if (distance > 1f) {
                val speed = 54f * dt
                val moveX = dx / distance * speed; val moveY = dy / distance * speed
                val candidate = at.copy(x = (at.x + moveX).coerceIn(at.width / 2, world.right - at.width / 2),
                    y = (at.y + moveY).coerceIn(at.height / 2, world.bottom - at.height / 2))
                if (!host.blocked(candidate.bounds)) host.move(enemy.id, candidate.copy(rotation = aim))
                else host.move(enemy.id, at.copy(rotation = aim))
            }
            val remaining = (enemyFire.getOrDefault(enemy.id, .9f) - dt)
            if (remaining <= 0f && distance > 110f) {
                val direction = tankVelocity(aim, 330f)
                val enemyAt = host.poseOf(enemy)
                shells += TankShell(enemyAt.x + direction.x * .08f, enemyAt.y + direction.y * .08f,
                    direction.x, direction.y, true, enemy.id)
                enemyFire[enemy.id] = 2.5f + (enemy.id.hashCode().ushr(1) % 9) * .14f
            } else enemyFire[enemy.id] = remaining
        }
        val moved = shells.map { it.advance(dt) }
        val survivors = ArrayList<TankShell>(moved.size)
        for (shell in moved) {
            if (shell.age > 1.7f || shell.x !in world.x..world.right || shell.y !in world.y..world.bottom) continue
            val box = shell.transform.bounds
            if (host.blocked(box)) continue
            if (!shell.hostile) {
                val target = active.firstOrNull { it.role == Role.HAZARD && it.id !in dead && host.poseOf(it).bounds.overlaps(box) }
                if (target != null) { dead += target.id; host.markDead(target.id); host.explode(box, 18); continue }
                // Wrecks absorb further shells, so fire aimed at a downed raider stops there.
                if (active.any { it.role == Role.HAZARD && it.id in dead && host.poseOf(it).bounds.overlaps(box) }) continue
            } else if (invulnerability <= 0f && host.player()?.bounds?.overlaps(box) == true) {
                lives--
                if (lives <= 0) host.destroyed()
                else { host.respawnPlayer(); invulnerability = 1.2f; host.message("Tank hit · $lives left") }
                continue
            }
            survivors += shell
        }
        shells.clear(); shells += survivors
        val total = enemies.size
        if (total > 0 && kills >= total) host.message("All hostiles cleared · reach the base", 2.5)
    }

    /** Projectiles as plain decor objects for the shared layered renderer. */
    fun shellObjects(): List<GameObject> = shells.map { shell ->
        GameObject("Shell", shell.transform, Sprite("tank_shell"), Role.DECOR, dev.first2d.engine.scene.Layer.FRONT, id = shell.id)
    }
}
