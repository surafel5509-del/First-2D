package com.first2d.core.data

import com.first2d.core.json.Json
import com.first2d.core.json.JsonParseException
import com.first2d.core.json.arr
import com.first2d.core.json.asObj
import com.first2d.core.json.asString
import com.first2d.core.json.boolOr
import com.first2d.core.json.asArr
import com.first2d.core.json.bool
import com.first2d.core.json.boolOr
import com.first2d.core.json.float
import com.first2d.core.json.floatOr
import com.first2d.core.json.int
import com.first2d.core.json.intOr
import com.first2d.core.json.obj
import com.first2d.core.json.str
import com.first2d.core.json.strOr
import com.first2d.core.model.AssetInfo
import com.first2d.core.model.AssetKind
import com.first2d.core.model.BuildSettings
import com.first2d.core.model.Component
import com.first2d.core.model.GameObject
import com.first2d.core.model.GameProject
import com.first2d.core.model.GameSettings
import com.first2d.core.model.Scene
import com.first2d.core.model.SceneCamera
import com.first2d.core.model.Transform2D

/** Thrown when a project or scene file is malformed or from a newer format. */
class ProjectFormatException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/**
 * Reads and writes First2D's on-disk JSON format.
 *
 * Layout of one project directory:
 * ```
 * <projectId>/project.json          metadata, build settings, asset index
 * <projectId>/scenes/<sceneId>.json one file per scene (objects live here)
 * <projectId>/assets/<file>         imported images and audio
 * ```
 *
 * Scenes are split into separate files on purpose: autosave during editing
 * rewrites one small scene instead of the entire project, and a damaged scene
 * file cannot take the whole project down. Every document carries a
 * `formatVersion`; readers fill in defaults for missing keys so adding a field
 * never breaks existing projects.
 */
object ProjectFormat {
    const val FORMAT_PROJECT = "first2d.project"
    const val FORMAT_SCENE = "first2d.scene"
    const val FORMAT_VERSION = 1

    fun projectPath(projectId: String) = "$projectId/project.json"

    fun scenePath(projectId: String, sceneId: String) = "$projectId/scenes/$sceneId.json"

    fun assetPath(projectId: String, fileName: String) = "$projectId/assets/$fileName"

    // ---------------------------------------------------------------------
    // Project document
    // ---------------------------------------------------------------------

    fun encodeProject(project: GameProject, sceneOrder: List<String> = project.scenes.map { it.id }): String {
        val assets = Json.Arr()
        for (asset in project.assets) {
            assets.items += Json.obj(
                "id" to Json.of(asset.id),
                "name" to Json.of(asset.name),
                "kind" to Json.of(if (asset.kind == AssetKind.IMAGE) "image" else "audio"),
                "source" to Json.of(asset.source),
                "width" to Json.of(asset.width),
                "height" to Json.of(asset.height),
                "sizeBytes" to Json.of(asset.sizeBytes),
                "importedAt" to Json.of(asset.importedAt),
            )
        }

        val doc = Json.obj(
            "format" to Json.of(FORMAT_PROJECT),
            "formatVersion" to Json.of(FORMAT_VERSION),
            "id" to Json.of(project.id),
            "name" to Json.of(project.name),
            "createdAt" to Json.of(project.createdAt),
            "updatedAt" to Json.of(project.updatedAt),
            "startSceneId" to Json.of(project.startSceneId),
            "sceneOrder" to Json.arrOfStrings(sceneOrder),
            "settings" to Json.obj(
                "designWidth" to Json.of(project.settings.designWidth),
                "designHeight" to Json.of(project.settings.designHeight),
                "gravity" to Json.of(project.settings.gravity),
                "targetFps" to Json.of(project.settings.targetFps),
                "pixelsPerUnit" to Json.of(project.settings.pixelsPerUnit),
            ),
            "build" to Json.obj(
                "packageId" to Json.of(project.build.packageId),
                "appName" to Json.of(project.build.appName),
                "versionName" to Json.of(project.build.versionName),
                "versionCode" to Json.of(project.build.versionCode),
                "orientation" to Json.of(project.build.orientation),
                "iconAssetId" to (project.build.iconAssetId?.let { Json.of(it) } ?: Json.Null),
                "includeDebugOverlay" to Json.of(project.build.includeDebugOverlay),
            ),
            "assets" to assets,
        )
        return Json.stringify(doc)
    }

    /**
     * Decodes `project.json`. Scene ids are returned separately because scene
     * bodies are loaded lazily from their own files.
     */
    fun decodeProjectHeader(text: String): ProjectHeader {
        val root = try {
            Json.parse(text).asObj()
        } catch (e: JsonParseException) {
            throw ProjectFormatException("project.json is not valid JSON: ${e.message}", e)
        }
        val format = root.str("format")
        if (format != FORMAT_PROJECT) {
            throw ProjectFormatException("Not a First2D project (format='${format ?: "missing"}')")
        }
        val version = root.int("formatVersion") ?: 0
        if (version > FORMAT_VERSION) {
            throw ProjectFormatException(
                "Project was saved by a newer First2D (format $version); this build reads up to $FORMAT_VERSION",
            )
        }
        val sceneIds = root.arr("sceneOrder")?.items?.mapNotNull { (it as? Json.Str)?.value } ?: emptyList()
        val assets = root.arr("assets")?.items?.mapNotNull { item ->
            val o = item as? Json.Obj ?: return@mapNotNull null
            val id = o.str("id") ?: return@mapNotNull null
            AssetInfo(
                id = id,
                name = o.strOr("name", id),
                kind = if (o.str("kind") == "audio") AssetKind.AUDIO else AssetKind.IMAGE,
                source = o.strOr("source", ""),
                width = o.intOr("width", 0),
                height = o.intOr("height", 0),
                sizeBytes = o.intOr("sizeBytes", 0).toLong(),
                importedAt = o.intOr("importedAt", 0).toLong(),
            )
        } ?: emptyList()
        val settings = root.obj("settings")
        val build = root.obj("build")
        return ProjectHeader(
            id = root.str("id") ?: throw ProjectFormatException("project.json has no id"),
            name = root.strOr("name", "Untitled game"),
            startSceneId = root.str("startSceneId") ?: sceneIds.firstOrNull() ?: "",
            sceneIds = sceneIds,
            assets = assets,
            settings = GameSettings(
                designWidth = settings?.intOr("designWidth", 1920) ?: 1920,
                designHeight = settings?.intOr("designHeight", 1080) ?: 1080,
                gravity = settings?.floatOr("gravity", 2400f) ?: 2400f,
                targetFps = settings?.intOr("targetFps", 60) ?: 60,
                pixelsPerUnit = settings?.floatOr("pixelsPerUnit", 1f) ?: 1f,
            ),
            build = BuildSettings(
                packageId = build?.strOr("packageId", "com.example.game") ?: "com.example.game",
                appName = build?.strOr("appName", root.strOr("name", "First2D Game")) ?: "First2D Game",
                versionName = build?.strOr("versionName", "1.0.0") ?: "1.0.0",
                versionCode = build?.intOr("versionCode", 1) ?: 1,
                orientation = build?.strOr("orientation", BuildSettings.ORIENTATION_LANDSCAPE)
                    ?: BuildSettings.ORIENTATION_LANDSCAPE,
                iconAssetId = build?.str("iconAssetId"),
                includeDebugOverlay = build?.boolOr("includeDebugOverlay", false) ?: false,
            ),
            createdAt = root.intOr("createdAt", 0).toLong(),
            updatedAt = root.intOr("updatedAt", 0).toLong(),
        )
    }

    // ---------------------------------------------------------------------
    // Scene documents
    // ---------------------------------------------------------------------

    fun encodeScene(scene: Scene): String {
        val objects = Json.Arr()
        for (obj in scene.objects) {
            objects.items += Json.obj(
                "id" to Json.of(obj.id),
                "name" to Json.of(obj.name),
                "layer" to Json.of(obj.layer),
                "visible" to Json.of(obj.visible),
                "locked" to Json.of(obj.locked),
                "transform" to Json.obj(
                    "x" to Json.of(obj.transform.x),
                    "y" to Json.of(obj.transform.y),
                    "rotation" to Json.of(obj.transform.rotation),
                    "scaleX" to Json.of(obj.transform.scaleX),
                    "scaleY" to Json.of(obj.transform.scaleY),
                    "width" to Json.of(obj.transform.width),
                    "height" to Json.of(obj.transform.height),
                ),
                "components" to Json.Arr(obj.components.map(::encodeComponent).toMutableList()),
            )
        }
        val doc = Json.obj(
            "format" to Json.of(FORMAT_SCENE),
            "formatVersion" to Json.of(FORMAT_VERSION),
            "id" to Json.of(scene.id),
            "name" to Json.of(scene.name),
            "width" to Json.of(scene.width),
            "height" to Json.of(scene.height),
            "skyTop" to Json.of(scene.skyTop),
            "skyBottom" to Json.of(scene.skyBottom),
            "camera" to Json.obj(
                "x" to Json.of(scene.camera.x),
                "y" to Json.of(scene.camera.y),
                "zoom" to Json.of(scene.camera.zoom),
                "followPlayer" to Json.of(scene.camera.followPlayer),
            ),
            "nextSceneId" to (scene.nextSceneId?.let { Json.of(it) } ?: Json.Null),
            "objects" to objects,
        )
        return Json.stringify(doc)
    }

    fun decodeScene(text: String): Scene {
        val root = try {
            Json.parse(text).asObj()
        } catch (e: JsonParseException) {
            throw ProjectFormatException("Scene file is not valid JSON: ${e.message}", e)
        }
        val format = root.str("format")
        if (format != FORMAT_SCENE) {
            throw ProjectFormatException("Not a First2D scene (format='${format ?: "missing"}')")
        }
        val version = root.int("formatVersion") ?: 0
        if (version > FORMAT_VERSION) {
            throw ProjectFormatException("Scene was saved by a newer First2D (format $version)")
        }
        val objects = root.arr("objects")?.items?.mapIndexedNotNull { index, item ->
            val o = item as? Json.Obj ?: return@mapIndexedNotNull null
            try {
                decodeObject(o)
            } catch (e: ProjectFormatException) {
                throw ProjectFormatException("Object #$index: ${e.message}", e)
            }
        } ?: emptyList()
        val camera = root.obj("camera")
        return Scene(
            id = root.str("id") ?: throw ProjectFormatException("scene has no id"),
            name = root.strOr("name", "Scene"),
            width = root.intOr("width", 2560).coerceAtLeast(320),
            height = root.intOr("height", 1080).coerceAtLeast(180),
            skyTop = root.strOr("skyTop", "#5BC0EB"),
            skyBottom = root.strOr("skyBottom", "#BFE8F5"),
            camera = SceneCamera(
                x = camera?.floatOr("x", 0f) ?: 0f,
                y = camera?.floatOr("y", 0f) ?: 0f,
                zoom = camera?.floatOr("zoom", 1f) ?: 1f,
                followPlayer = camera?.boolOr("followPlayer", true) ?: true,
            ),
            nextSceneId = root.str("nextSceneId"),
            objects = objects,
        )
    }

    // ---------------------------------------------------------------------
    // Components
    // ---------------------------------------------------------------------

    private fun encodeComponent(component: Component): Json = when (component) {
        is Component.SpriteRenderer -> Json.obj(
            "type" to Json.of(Component.SpriteRenderer.TYPE),
            "assetId" to (component.assetId?.let { Json.of(it) } ?: Json.Null),
            "color" to Json.of(component.color),
            "alpha" to Json.of(component.alpha),
            "flipX" to Json.of(component.flipX),
            "flipY" to Json.of(component.flipY),
            "tile" to Json.of(component.tile),
            "parallax" to Json.of(component.parallax),
            "rounded" to Json.of(component.rounded),
            "label" to (component.label?.let { Json.of(it) } ?: Json.Null),
        )
        is Component.BoxCollider -> Json.obj(
            "type" to Json.of(Component.BoxCollider.TYPE),
            "solid" to Json.of(component.solid),
            "trigger" to (component.trigger?.let { Json.of(it) } ?: Json.Null),
            "friction" to Json.of(component.friction),
        )
        is Component.PlatformerController -> Json.obj(
            "type" to Json.of(Component.PlatformerController.TYPE),
            "moveSpeed" to Json.of(component.moveSpeed),
            "acceleration" to Json.of(component.acceleration),
            "jumpSpeed" to Json.of(component.jumpSpeed),
            "gravityScale" to Json.of(component.gravityScale),
            "coyoteTime" to Json.of(component.coyoteTime),
            "jumpBuffer" to Json.of(component.jumpBuffer),
            "jumpCutMultiplier" to Json.of(component.jumpCutMultiplier),
        )
        is Component.Collectible -> Json.obj(
            "type" to Json.of(Component.Collectible.TYPE),
            "points" to Json.of(component.points),
            "bob" to Json.of(component.bob),
        )
        is Component.Goal -> Json.obj(
            "type" to Json.of(Component.Goal.TYPE),
            "nextSceneId" to (component.nextSceneId?.let { Json.of(it) } ?: Json.Null),
        )
    }

    private fun decodeObject(o: Json.Obj): GameObject {
        val t = o.obj("transform")
        val components = o.arr("components")?.items?.mapIndexedNotNull { i, item ->
            val c = item as? Json.Obj ?: return@mapIndexedNotNull null
            decodeComponent(c) ?: run {
                // Unknown component types are preserved in the file by future
                // versions; older builds skip them rather than refusing to load.
                null
            }
        } ?: emptyList()
        // Guard against hand-edited files producing zero-sized objects that can
        // never be selected or rendered.
        val width = (t?.float("width") ?: 128f).coerceAtLeast(1f)
        val height = (t?.float("height") ?: 128f).coerceAtLeast(1f)
        return GameObject(
            id = o.str("id") ?: com.first2d.core.model.Ids.objectId(),
            name = o.strOr("name", "Object"),
            layer = o.intOr("layer", 0),
            visible = o.boolOr("visible", true),
            locked = o.boolOr("locked", false),
            transform = Transform2D(
                x = t?.floatOr("x", 0f) ?: 0f,
                y = t?.floatOr("y", 0f) ?: 0f,
                rotation = t?.floatOr("rotation", 0f) ?: 0f,
                scaleX = t?.floatOr("scaleX", 1f) ?: 1f,
                scaleY = t?.floatOr("scaleY", 1f) ?: 1f,
                width = width,
                height = height,
            ),
            components = components,
        )
    }

    private fun decodeComponent(o: Json.Obj): Component? = when (o.str("type")) {
        Component.SpriteRenderer.TYPE -> Component.SpriteRenderer(
            assetId = o.str("assetId"),
            color = o.strOr("color", "#FF8A3D"),
            alpha = o.floatOr("alpha", 1f).coerceIn(0f, 1f),
            flipX = o.boolOr("flipX", false),
            flipY = o.boolOr("flipY", false),
            tile = o.boolOr("tile", false),
            parallax = o.floatOr("parallax", 1f),
            rounded = o.boolOr("rounded", false),
            label = o.str("label"),
        )
        Component.BoxCollider.TYPE -> Component.BoxCollider(
            solid = o.boolOr("solid", true),
            trigger = o.str("trigger"),
            friction = o.floatOr("friction", 0.9f),
        )
        Component.PlatformerController.TYPE -> Component.PlatformerController(
            moveSpeed = o.floatOr("moveSpeed", 420f),
            acceleration = o.floatOr("acceleration", 3200f),
            jumpSpeed = o.floatOr("jumpSpeed", 1180f),
            gravityScale = o.floatOr("gravityScale", 1f),
            coyoteTime = o.floatOr("coyoteTime", 0.1f),
            jumpBuffer = o.floatOr("jumpBuffer", 0.12f),
            jumpCutMultiplier = o.floatOr("jumpCutMultiplier", 0.45f),
        )
        Component.Collectible.TYPE -> Component.Collectible(
            points = o.intOr("points", 1),
            bob = o.boolOr("bob", true),
        )
        Component.Goal.TYPE -> Component.Goal(nextSceneId = o.str("nextSceneId"))
        else -> null
    }
}

/** Everything in project.json except the scene bodies. */
data class ProjectHeader(
    val id: String,
    val name: String,
    val startSceneId: String,
    val sceneIds: List<String>,
    val assets: List<AssetInfo>,
    val settings: GameSettings,
    val build: BuildSettings,
    val createdAt: Long,
    val updatedAt: Long,
)
