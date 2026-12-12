package io.first2d.project

import com.badlogic.gdx.utils.Json
import com.badlogic.gdx.utils.JsonReader
import com.badlogic.gdx.utils.JsonWriter
import io.first2d.engine.*

/** Do not enable libGDX's default polymorphic `class` tag on project input. */
object Codec {
    const val MAX_DOCUMENT_BYTES = 16 * 1024 * 1024
    private fun json() = Json(JsonWriter.OutputType.json).apply {
        setTypeName(null)
        setUsePrototypes(false)
        setIgnoreUnknownFields(false)
    }

    fun encode(value: Any): String = json().toJson(value)

    fun <T : Any> read(type: Class<T>, data: String): T {
        require(data.length <= MAX_DOCUMENT_BYTES) { "Document exceeds 16 MiB" }
        val node = JsonReader().parse(data)
        require(node.isObject) { "Expected a JSON object" }
        if (type == Project::class.java) {
            require(node.getInt("format", -1) == FORMAT_VERSION) { "Unsupported First2D file version" }
            require(node.has("scenes")) { "Missing scenes" }
        }
        return json().readValue(type, node)
    }

    fun decode(data: String) = read(Project::class.java, data).also(Validation::project)
    fun copy(project: Project) = decode(encode(project))
    fun copy(entity: Entity) = read(Entity::class.java, encode(entity))
}
