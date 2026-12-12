package com.first2d.core.model

/**
 * Position, rotation, scale and design size of a scene object.
 *
 * [x]/[y] are the object's center in world units (one unit is one design pixel).
 * Sizes are given at scale 1; [worldWidth]/[worldHeight] apply scale so painters
 * and physics agree about the object's real footprint.
 */
data class Transform2D(
    val x: Float = 0f,
    val y: Float = 0f,
    val rotation: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val width: Float = 128f,
    val height: Float = 128f,
) {
    val position: Vec2 get() = Vec2(x, y)
    val worldWidth: Float get() = width * scaleX
    val worldHeight: Float get() = height * scaleY
    val worldSize: Vec2 get() = Vec2(worldWidth, worldHeight)

    fun rect(): Rect2 = Rect2.around(position, worldSize)

    fun movedTo(next: Vec2): Transform2D = copy(x = next.x, y = next.y)

    fun movedBy(deltaX: Float, deltaY: Float): Transform2D = copy(x = x + deltaX, y = y + deltaY)

    /** True when the world point is inside the (rotated) object bounds. */
    fun containsWorld(point: Vec2, padding: Float = 0f): Boolean {
        val local = (point - position).rotated(-rotation)
        return kotlin.math.abs(local.x) <= worldWidth / 2f + padding &&
            kotlin.math.abs(local.y) <= worldHeight / 2f + padding
    }

    companion object {
        /** Player-sized default used by the editor's quick-add menu. */
        fun default(width: Float = 128f, height: Float = 128f) = Transform2D(width = width, height = height)
    }
}

/**
 * Camera behaviour for play mode.
 *
 * [deadzoneX]/[deadzoneY] form a box around the viewport centre (in world
 * units) the player can move inside before the camera starts following, which
 * stops the view from jittering on every small step. [maxZoom] is a zoom-in
 * ceiling so tiny scenes do not fill the screen with a few giant pixels.
 */
data class SceneCamera(
    val x: Float = 0f,
    val y: Float = 0f,
    val zoom: Float = 1f,
    val followPlayer: Boolean = true,
    val lookAheadX: Float = 0f,
    val lookAheadY: Float = 0f,
    val deadzoneX: Float = 0f,
    val deadzoneY: Float = 0f,
    val smoothTime: Float = 0.16f,
    val minZoom: Float = 0.25f,
    val maxZoom: Float = 3f,
) {
    companion object {
        val DEFAULT = SceneCamera()
    }
}

/**
 * One editable level. Scenes own their objects; the project owns the scenes.
 *
 * [width]/[height] define the playable world bounds, used to clamp the play
 * camera and to fit the level when the scene is opened in the editor.
 */
data class Scene(
    val id: String,
    val name: String,
    val width: Int = 2560,
    val height: Int = 1080,
    val skyTop: String = "#5BC0EB",
    val skyBottom: String = "#BFE8F5",
    val camera: SceneCamera = SceneCamera(),
    val objects: List<GameObject> = emptyList(),
    val nextSceneId: String? = null,
    /** Optional music/ambience asset started when the scene loads. */
    val musicAssetId: String? = null,
) {
    fun objectById(objectId: String): GameObject? = objects.firstOrNull { it.id == objectId }

    fun indexOfObject(objectId: String): Int = objects.indexOfFirst { it.id == objectId }

    fun worldBounds(): Rect2 = Rect2(0f, 0f, width.toFloat(), height.toFloat())

    /** Highest layer + 1; new objects are inserted above everything. */
    fun nextLayer(): Int = (objects.maxOfOrNull { it.layer } ?: 0) + 1

    fun player(): GameObject? = objects.firstOrNull { it.platformer() != null }

    fun cameraCenter(): Vec2 = Vec2(camera.x, camera.y)
}

/**
 * A single editable object. Ids stay stable across saves so scene transitions
 * and future script references survive edits.
 */
data class GameObject(
    val id: String,
    val name: String,
    val layer: Int = 0,
    val visible: Boolean = true,
    val locked: Boolean = false,
    val transform: Transform2D = Transform2D(),
    val components: List<Component> = emptyList(),
) {
    val isSolid: Boolean get() = collider()?.solid == true

    fun withTransform(block: (Transform2D) -> Transform2D): GameObject = copy(transform = block(transform))

    fun withComponent(component: Component): GameObject = copy(components = components.replacing(component))

    fun withComponents(components: List<Component>): GameObject = copy(components = components)

    companion object {
        fun sprite(
            name: String,
            x: Float,
            y: Float,
            width: Float,
            height: Float,
            assetId: String? = null,
            color: String = "#FF8A3D",
            layer: Int = 1,
            tile: Boolean = false,
            parallax: Float = 1f,
            label: String? = null,
        ): GameObject = GameObject(
            id = Ids.objectId(),
            name = name,
            layer = layer,
            transform = Transform2D(x = x, y = y, width = width, height = height),
            components = listOf(
                Component.SpriteRenderer(
                    assetId = assetId,
                    color = color,
                    tile = tile,
                    parallax = parallax,
                    label = label,
                ),
            ),
        )

        fun rectangle(
            name: String,
            x: Float,
            y: Float,
            width: Float,
            height: Float,
            color: String = "#3B82F6",
            layer: Int = 1,
            solid: Boolean = false,
        ): GameObject {
            val components = mutableListOf<Component>(
                Component.SpriteRenderer(color = color, rounded = true),
            )
            if (solid) components += Component.BoxCollider(solid = true)
            return GameObject(
                id = Ids.objectId(),
                name = name,
                layer = layer,
                transform = Transform2D(x = x, y = y, width = width, height = height),
                components = components,
            )
        }

        fun player(
            x: Float,
            y: Float,
            width: Float = 88f,
            height: Float = 132f,
            assetId: String? = null,
            moveSpeed: Float = 420f,
            jumpSpeed: Float = 1180f,
        ): GameObject = GameObject(
            id = Ids.objectId(),
            name = "Player",
            layer = 6,
            transform = Transform2D(x = x, y = y, width = width, height = height),
            components = listOf(
                Component.SpriteRenderer(assetId = assetId, color = "#3B82F6"),
                Component.BoxCollider(solid = false),
                Component.PlatformerController(moveSpeed = moveSpeed, jumpSpeed = jumpSpeed),
            ),
        )

        fun coin(x: Float, y: Float, assetId: String? = null, points: Int = 1): GameObject = GameObject(
            id = Ids.objectId(),
            name = "Coin",
            layer = 4,
            transform = Transform2D(x = x, y = y, width = 48f, height = 48f),
            components = listOf(
                Component.SpriteRenderer(assetId = assetId, color = "#F5B429"),
                Component.BoxCollider(solid = false, trigger = "coin"),
                Component.Collectible(points = points),
            ),
        )

        fun goal(x: Float, y: Float, assetId: String? = null): GameObject = GameObject(
            id = Ids.objectId(),
            name = "Goal",
            layer = 3,
            transform = Transform2D(x = x, y = y, width = 96f, height = 160f),
            components = listOf(
                Component.SpriteRenderer(assetId = assetId, color = "#34D399"),
                Component.BoxCollider(solid = false, trigger = "goal"),
                Component.Goal(),
            ),
        )

        fun solid(
            name: String,
            x: Float,
            y: Float,
            width: Float,
            height: Float,
            assetId: String? = null,
            color: String = "#6B4A34",
            layer: Int = 2,
            tile: Boolean = false,
        ): GameObject = GameObject(
            id = Ids.objectId(),
            name = name,
            layer = layer,
            transform = Transform2D(x = x, y = y, width = width, height = height),
            components = listOf(
                Component.SpriteRenderer(assetId = assetId, color = color, tile = tile),
                Component.BoxCollider(solid = true),
            ),
        )
    }
}
