package dev.first2d.engine.scene

/** A soft radial point light in world units. Static scene-authored source (not a shadow caster). */
data class PointLight(
    val x: Float,
    val y: Float,
    val radius: Float = 240f,
    val color: Int = 0xffffe0a0.toInt(),
    val intensity: Float = 1f,
) {
    init {
        require(x.isFinite() && y.isFinite())
        require(radius in 8f..4096f && intensity in 0f..1f)
    }
}
