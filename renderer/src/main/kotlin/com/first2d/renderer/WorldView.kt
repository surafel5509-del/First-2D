package com.first2d.renderer

import com.first2d.core.model.Vec2

/**
 * Maps between world units and on-screen pixels for a camera + zoom pair.
 *
 * Both the painter and the editor's hit-testing use this class, which guarantees
 * that what the user taps is exactly what they see.
 *
 * The camera is a point in world space that appears in the middle of the
 * viewport.
 */
class WorldView(
    var camera: Vec2,
    var zoom: Float,
    var viewportWidth: Float,
    var viewportHeight: Float,
) {
    fun worldToScreen(world: Vec2): Vec2 = Vec2(
        (world.x - camera.x) * zoom + viewportWidth / 2f,
        (world.y - camera.y) * zoom + viewportHeight / 2f,
    )

    fun screenToWorld(screen: Vec2): Vec2 = Vec2(
        (screen.x - viewportWidth / 2f) / zoom + camera.x,
        (screen.y - viewportHeight / 2f) / zoom + camera.y,
    )

    fun worldLengthToScreen(length: Float): Float = length * zoom

    fun screenLengthToWorld(length: Float): Float = length / zoom

    /** Visible world rectangle, used for culling and grid extents. */
    fun visibleRect(): com.first2d.core.model.Rect2 {
        val halfW = viewportWidth / (2f * zoom)
        val halfH = viewportHeight / (2f * zoom)
        return com.first2d.core.model.Rect2(
            camera.x - halfW,
            camera.y - halfH,
            halfW * 2f,
            halfH * 2f,
        )
    }

    /** Pans so the camera center follows a drag in screen pixels. */
    fun panByScreen(dx: Float, dy: Float) {
        camera = Vec2(camera.x - dx / zoom, camera.y - dy / zoom)
    }

    /**
     * Zooms around [focusScreen] so the world point under the user's fingers
     * stays put, matching the behaviour of every professional editor.
     */
    fun zoomAround(focusScreen: Vec2, factor: Float, minZoom: Float = 0.08f, maxZoom: Float = 6f) {
        val before = screenToWorld(focusScreen)
        zoom = (zoom * factor).coerceIn(minZoom, maxZoom)
        val after = screenToWorld(focusScreen)
        camera = Vec2(camera.x + (before.x - after.x), camera.y + (before.y - after.y))
    }

    /** Centers the camera on a world point, used by "Fit" and object focus. */
    fun lookAt(world: Vec2) {
        camera = world
    }
}
