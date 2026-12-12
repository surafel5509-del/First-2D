package com.first2d.core.editor

import com.first2d.core.model.Component
import com.first2d.core.model.GameProject
import com.first2d.core.model.Scene
import com.first2d.core.model.collectible
import com.first2d.core.model.goal
import com.first2d.core.model.logic
import com.first2d.core.model.platformer

/**
 * Static level review, run from the editor's "Validate" action.
 *
 * The checks are the ones that actually break published games: no player, no
 * exit, an exit walled in by a solid, coins above the jump arc, logic pointing
 * at deleted objects, and objects outside the world bounds. Everything here is
 * pure data analysis — it does not simulate — so it is instant and explains
 * *what to fix*, unlike a playthrough failure.
 */
object LevelValidator {

    enum class Severity { Error, Warning, Info }

    data class Issue(
        val severity: Severity,
        val message: String,
        val objectId: String? = null,
        val sceneId: String? = null,
    ) {
        override fun toString(): String = "${severity.name.lowercase()}: $message"
    }

    data class Report(val sceneId: String, val sceneName: String, val issues: List<Issue>) {
        val errors: List<Issue> get() = issues.filter { it.severity == Severity.Error }
        val warnings: List<Issue> get() = issues.filter { it.severity == Severity.Warning }
        val passed: Boolean get() = errors.isEmpty()
        val summary: String
            get() = when {
                issues.isEmpty() -> "No problems found"
                errors.isNotEmpty() -> "${errors.size} error(s), ${warnings.size} warning(s)"
                else -> "${warnings.size} warning(s)"
            }
    }

    /** Validates every scene in [project]. */
    fun validateProject(project: GameProject): List<Report> = project.scenes.map { validateScene(it, project) }

    fun validateScene(scene: Scene, project: GameProject? = null): Report {
        val issues = mutableListOf<Issue>()
        val player = scene.objects.firstOrNull { it.platformer() != null }
        if (player == null) {
            issues += Issue(Severity.Error, "No player. Add a Platformer Controller component to one object.", sceneId = scene.id)
        }
        if (scene.objects.none { it.goal() != null }) {
            issues += Issue(Severity.Error, "No goal. The level can never be completed.", sceneId = scene.id)
        }
        // Jump reach: coins well above any surface are uncollectable.
        val jumpSpeed = player?.platformer()?.jumpSpeed ?: 1180f
        val gravity = project?.settings?.gravity ?: 2600f
        val jumpHeight = (jumpSpeed * jumpSpeed) / (2f * gravity)
        val surfaces = scene.objects.filter { it.isSolid }.map { it.transform.rect().top }
        val groundTop = scene.height * 0.88f
        for (coin in scene.objects.filter { it.collectible() != null }) {
            val bottom = coin.transform.rect().bottom
            val highestStand = (surfaces + groundTop).minOrNull() ?: groundTop
            if (bottom < highestStand - jumpHeight) {
                issues += Issue(
                    Severity.Warning,
                    "'${coin.name}' is ${(highestStand - bottom).toInt()}px above the highest surface — beyond the " +
                        "${jumpHeight.toInt()}px jump. Add a platform under it.",
                    objectId = coin.id,
                    sceneId = scene.id,
                )
            }
        }
        // Goal buried in geometry.
        for (goal in scene.objects.filter { it.goal() != null }) {
            val goalRect = goal.transform.rect().expanded(-8f)
            val blocking = scene.objects.firstOrNull { other ->
                other.id != goal.id && other.isSolid && other.transform.rect().intersects(goalRect)
            }
            if (blocking != null) {
                issues += Issue(
                    Severity.Error,
                    "Goal '${goal.name}' overlaps solid '${blocking.name}' — the player cannot stand on it.",
                    objectId = goal.id,
                    sceneId = scene.id,
                )
            }
        }
        // Logic rules pointing at nothing, or at themselves in a confusing way.
        val ids = scene.objects.map { it.id }.toSet()
        for (obj in scene.objects) {
            val logic = obj.logic() ?: continue
            for ((index, rule) in logic.rules.withIndex()) {
                val target = rule.targetObjectId
                if (target == null) {
                    issues += Issue(Severity.Info, "'${obj.name}' rule ${index + 1} has no target object.", obj.id, scene.id)
                } else if (target !in ids) {
                    issues += Issue(
                        Severity.Warning,
                        "'${obj.name}' rule ${index + 1} points at an object that no longer exists.",
                        obj.id,
                        scene.id,
                    )
                }
            }
        }
        // Objects outside the world bounds.
        val bounds = scene.worldBounds()
        for (obj in scene.objects) {
            val rect = obj.transform.rect()
            if (rect.right < bounds.left || rect.left > bounds.right || rect.bottom < bounds.top || rect.top > bounds.bottom) {
                issues += Issue(
                    Severity.Warning,
                    "'${obj.name}' is outside the ${scene.width}x${scene.height} world and will never be seen.",
                    obj.id,
                    scene.id,
                )
            }
        }
        // Two players is a hard engine rule.
        val players = scene.objects.count { it.platformer() != null }
        if (players > 1) {
            issues += Issue(Severity.Error, "$players objects have a Platformer Controller; only one player is supported.", sceneId = scene.id)
        }
        // Hazards without a collider cannot hurt anything.
        for (obj in scene.objects) {
            if (obj.components.any { it is Component.Hazard } && obj.components.none { it is Component.BoxCollider }) {
                issues += Issue(
                    Severity.Warning,
                    "Hazard '${obj.name}' has no Box Collider, so it can never hurt the player.",
                    obj.id,
                    scene.id,
                )
            }
        }
        if (scene.objects.none { it.isSolid }) {
            issues += Issue(Severity.Warning, "No solid geometry — the player will fall forever.", sceneId = scene.id)
        }
        return Report(scene.id, scene.name, issues)
    }
}
