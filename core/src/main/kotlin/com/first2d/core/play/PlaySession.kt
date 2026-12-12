package com.first2d.core.play

import com.first2d.core.model.GameProject
import com.first2d.core.model.Scene

/**
 * Play-mode state machine shared by the editor's Play overlay and, in the
 * future, the standalone game runtime.
 *
 * ```
 *   IDLE --play--> RUNNING <--resume-- PAUSED
 *                    |  ^                 |
 *                    v  +-----restart-----+
 *                  FINISHED --restart-->  RUNNING
 * ```
 *
 * The session owns the [GameLoop] and the current [GameWorld]; the shell feeds it
 * frame deltas and input and renders [world]. Scene transitions rebuild the
 * world, which is cheap and guarantees no stale state leaks between levels.
 */
class PlaySession(
    private val project: GameProject,
    private val startScene: Scene,
    val viewportWidth: Float,
    val viewportHeight: Float,
) {
    enum class State { RUNNING, PAUSED, FINISHED }

    var state: State = State.RUNNING
        private set

    private val loop = GameLoop()
    var world: GameWorld = createWorld(startScene)
        private set

    /** Scene currently being simulated (or the final one once finished). */
    private var currentScene: Scene = startScene

    /** Scenes visited, useful for debugging transitions. */
    val visitedScenes = mutableListOf(startScene.id)

    /** Human-readable log lines the editor console shows during play. */
    val messages = mutableListOf<String>()

    var framesRendered: Long = 0
        private set

    private var tickSeconds: Float = 1f / 60f

    val elapsedSeconds: Float get() = world.elapsedSeconds

    fun worldForScene(scene: Scene): GameWorld = createWorld(scene)

    private fun createWorld(scene: Scene): GameWorld {
        tickSeconds = 1f / (project.settings.targetFps.coerceIn(30, 120))
        return GameWorld(
            project = project,
            scene = scene,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
        )
    }

    fun pause() {
        if (state == State.RUNNING) {
            state = State.PAUSED
            loop.dropPartialStep()
            messages += "Paused"
        }
    }

    fun resume() {
        if (state == State.PAUSED) {
            state = State.RUNNING
            loop.dropPartialStep()
            messages += "Resumed"
        }
    }

    fun togglePlayPause() {
        when (state) {
            State.RUNNING -> pause()
            State.PAUSED -> resume()
            State.FINISHED -> restart()
        }
    }

    /** Rebuilds the start scene from pristine project data. */
    fun restart() {
        currentScene = startScene
        world = createWorld(startScene)
        loop.reset()
        state = State.RUNNING
        visitedScenes.clear()
        visitedScenes += startScene.id
        messages += "Restarted '${startScene.name}'"
    }

    /**
     * Advances the simulation. Returns true when a scene transition happened,
     * so the UI can rebind render data.
     */
    fun update(deltaSeconds: Float, input: PlayerInput): Boolean {
        framesRendered++
        if (state != State.RUNNING) return false
        var transitioned = false
        loop.advance(deltaSeconds.coerceAtLeast(0f)) {
            world.step(tickSeconds, input)
            for (event in world.drainEvents()) {
                when (event) {
                    is PlayEvent.Collected ->
                        messages += "Collected ${event.name} (+${event.points})"
                    is PlayEvent.GoalReached -> {
                        messages += "Goal reached!"
                        transitioned = handleGoal(event)
                    }
                    is PlayEvent.Landed -> Unit
                }
            }
        }
        return transitioned
    }

    private fun handleGoal(event: PlayEvent.GoalReached): Boolean {
        val nextId = event.nextSceneId
        val nextScene = project.sceneById(nextId)
        if (nextScene == null || nextScene.id == currentScene.id) {
            state = State.FINISHED
            messages += if (nextId == null) {
                "Scene finished — score ${world.score}. Press restart to play again."
            } else {
                "Goal points to a missing scene '$nextId'; staying in this level."
            }
            return false
        }
        messages += "Loading scene '${nextScene.name}'"
        currentScene = nextScene
        world = createWorld(nextScene)
        loop.reset()
        visitedScenes += nextScene.id
        return true
    }

    /** True once the level is complete and the overlay should show results. */
    val isFinished: Boolean get() = state == State.FINISHED

    val loopTicks: Long get() = loop.totalTicks
}
