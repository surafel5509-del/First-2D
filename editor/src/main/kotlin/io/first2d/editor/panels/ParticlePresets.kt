package io.first2d.editor.panels

import io.first2d.engine.Emitter
import io.first2d.engine.Ramp

/**
 * Named particle starting points.
 *
 * A preset writes every field it owns, so applying one is reproducible and does not depend on what
 * the emitter looked like before. It is deliberately not a locked type: once applied, every control
 * in the inspector is still editable, which is how a designer turns "fire" into their own fire.
 *
 * [nameFor] reports which preset a set of values currently matches, so the inspector can show the
 * provenance of an effect instead of guessing.
 */
class ParticlePreset(val name: String, private val write: (Emitter) -> Unit) {
    /** Applies this preset's values to [emitter], overwriting every field it owns. */
    fun apply(emitter: Emitter) = write(emitter)

    /** True when [emitter] already has exactly this preset's characteristic values. */
    fun matches(emitter: Emitter): Boolean {
        val probe = Emitter().also { write(it) }
        // Only the fields a preset is responsible for, compared with float tolerance: a designer
        // nudging "Life" should not lose the preset label, but changing the ramp should.
        return probe.ramp == emitter.ramp &&
            near(probe.rate, emitter.rate) && near(probe.life, emitter.life) &&
            near(probe.angle, emitter.angle) && near(probe.spread, emitter.spread) &&
            near(probe.gravity, emitter.gravity) && near(probe.speed, emitter.speed) &&
            near(probe.startSize, emitter.startSize) && near(probe.endSize, emitter.endSize) &&
            near(probe.pulse, emitter.pulse) && near(probe.damping, emitter.damping)
    }

    private fun near(a: Float, b: Float) = kotlin.math.abs(a - b) < .001f
}

object ParticlePresets {
    /** Fire: warm, buoyant, flickering upward with a little drag. */
    val fire = ParticlePreset("Fire", { it: Emitter ->
        it.texture = it.texture.ifEmpty { "" }
        it.rate = 42f; it.burst = 0; it.life = 1.1f; it.lifeSpread = .45f
        it.angle = 90f; it.spread = 46f; it.speed = 86f; it.speedSpread = .5f
        it.gravity = 34f; it.wind = 0f; it.damping = 1.2f
        it.startSize = 34f; it.endSize = 4f; it.sizeSpread = .35f
        it.spin = 20f; it.radius = 12f
        it.from = "ffd86bff"; it.to = "c2380a00"; it.ramp = Ramp.INSIDE_OUT
        it.pulse = .35f; it.pulseRate = 2.4f; it.maxParticles = 256; it.prewarm = 1.5f; it.playing = true
    })

    /** Smoke: slow, heavy, wide, fading as it spreads. */
    val smoke = ParticlePreset("Smoke", { it: Emitter ->
        it.rate = 14f; it.burst = 0; it.life = 4.2f; it.lifeSpread = .4f
        it.angle = 90f; it.spread = 26f; it.speed = 26f; it.speedSpread = .45f
        it.gravity = 12f; it.wind = 8f; it.damping = .55f
        it.startSize = 22f; it.endSize = 96f; it.sizeSpread = .3f
        it.spin = 8f; it.radius = 18f
        it.from = "9aa3ad66"; it.to = "2a2f3400"; it.ramp = Ramp.INSIDE_OUT
        it.pulse = .2f; it.pulseRate = .6f; it.maxParticles = 160; it.prewarm = 2f; it.playing = true
    })

    /** Sparks: fast, thin, straight, bouncing off gravity with strong drag. */
    val sparks = ParticlePreset("Sparks", { it: Emitter ->
        it.rate = 0f; it.burst = 26; it.life = .55f; it.lifeSpread = .7f
        it.angle = 90f; it.spread = 360f; it.speed = 420f; it.speedSpread = .8f
        it.gravity = -520f; it.wind = 0f; it.damping = .6f
        it.startSize = 6f; it.endSize = 1f; it.sizeSpread = .5f
        it.spin = 0f; it.radius = 3f
        it.from = "fff3b0ff"; it.to = "ff7a1800"; it.ramp = Ramp.INSIDE_OUT
        it.pulse = 0f; it.maxParticles = 320; it.prewarm = 0f; it.playing = true
    })

    /** Explosion: one dense burst that cools from white to embers. */
    val explosion = ParticlePreset("Explosion", { it: Emitter ->
        it.rate = 0f; it.burst = 120; it.life = 1.3f; it.lifeSpread = .6f
        it.angle = 90f; it.spread = 360f; it.speed = 300f; it.speedSpread = .9f
        it.gravity = -90f; it.damping = 1.6f
        it.startSize = 26f; it.endSize = 2f; it.sizeSpread = .6f
        it.spin = 180f; it.radius = 10f
        it.from = "ffffffff"; it.to = "ff330000"; it.ramp = Ramp.FLASH
        it.pulse = 0f; it.maxParticles = 512; it.prewarm = 0f; it.playing = true
    })

    /** Magic: glowing motes that drift slowly upward and pulse in brightness. */
    val magic = ParticlePreset("Magic", { it: Emitter ->
        it.rate = 22f; it.burst = 0; it.life = 2.6f; it.lifeSpread = .55f
        it.angle = 90f; it.spread = 180f; it.speed = 34f; it.speedSpread = .6f
        it.gravity = 16f; it.wind = 0f; it.damping = .3f
        it.startSize = 16f; it.endSize = 0f; it.sizeSpread = .5f
        it.spin = 40f; it.radius = 46f
        it.from = "9d7bfff0"; it.to = "37e6ff00"; it.ramp = Ramp.FADE_IN
        it.pulse = .6f; it.pulseRate = 1.4f; it.maxParticles = 220; it.prewarm = 2.5f; it.playing = true
    })

    /** Confetti: bright, varied, spins hard, settles under gravity. */
    val confetti = ParticlePreset("Confetti", { it: Emitter ->
        it.rate = 0f; it.burst = 90; it.life = 2.4f; it.lifeSpread = .5f
        it.angle = 90f; it.spread = 140f; it.speed = 260f; it.speedSpread = .7f
        it.gravity = -360f; it.wind = 30f; it.damping = .9f
        it.startSize = 12f; it.endSize = 9f; it.sizeSpread = .5f
        it.spin = 540f; it.spinSpread = 1f; it.radius = 8f
        it.from = "ffe066ff"; it.to = "ff4f8bff"; it.ramp = Ramp.RANDOM
        it.pulse = 0f; it.maxParticles = 400; it.prewarm = 0f; it.playing = true
    })

    /** Rain: fast, thin, downward, no spread and no spin. */
    val rain = ParticlePreset("Rain", { it: Emitter ->
        it.rate = 120f; it.burst = 0; it.life = .9f; it.lifeSpread = .25f
        it.angle = 270f; it.spread = 6f; it.speed = 680f; it.speedSpread = .15f
        it.gravity = -120f; it.wind = -40f; it.damping = 0f
        it.startSize = 4f; it.endSize = 3f; it.sizeSpread = .3f
        it.spin = 0f; it.spinSpread = 0f; it.radius = 60f
        it.from = "a8c4e0cc"; it.to = "6f8fae00"; it.ramp = Ramp.INSIDE_OUT
        it.pulse = 0f; it.maxParticles = 600; it.prewarm = 1f; it.playing = true
    })

    val all: List<ParticlePreset> = listOf(fire, smoke, sparks, explosion, magic, confetti, rain)

    /** The preset whose characteristic values match, or "Custom" when none does. */
    fun nameFor(emitter: Emitter): String = all.firstOrNull { it.matches(emitter) }?.name ?: "Custom"
}
