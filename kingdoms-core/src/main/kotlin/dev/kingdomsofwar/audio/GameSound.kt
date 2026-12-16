package dev.kingdomsofwar.audio

enum class MusicTrack(val assetPath: String) {
    MENU("audio/music_menu.wav"),
    KINGDOM("audio/music_kingdom.wav"),
    BATTLE("audio/music_battle.wav"),
}

enum class SoundCue(val assetPath: String) {
    CLICK("audio/sfx_click.wav"),
    BUILD("audio/sfx_build.wav"),
    UPGRADE("audio/sfx_upgrade.wav"),
    COLLECT("audio/sfx_collect.wav"),
    DEPLOY("audio/sfx_deploy.wav"),
    SWORD("audio/sfx_sword.wav"),
    ARROW("audio/sfx_arrow.wav"),
    CANNON("audio/sfx_cannon.wav"),
    MORTAR("audio/sfx_mortar.wav"),
    MAGIC("audio/sfx_magic.wav"),
    HEAL("audio/sfx_heal.wav"),
    DRAGON("audio/sfx_dragon.wav"),
    EXPLOSION("audio/sfx_explosion.wav"),
    ROCKET_OR_EXPLOSION("audio/sfx_explosion.wav"),
    TRAP("audio/sfx_trap.wav"),
    STAR("audio/sfx_star.wav"),
    ERROR("audio/sfx_error.wav"),
    VICTORY("audio/music_victory.wav"),
    DEFEAT("audio/music_defeat.wav"),
}

/** Independent Music & SFX controller used identically by Android and headless JVM tests. */
interface GameSoundEngine {
    fun playMusic(track: MusicTrack)
    fun playSfx(cue: SoundCue)
    fun updateVolumes(musicVol: Float, sfxVol: Float, musicMuted: Boolean, sfxMuted: Boolean)
    fun pause()
    fun resume()
    fun stopAll()
}

object SilentSoundEngine : GameSoundEngine {
    override fun playMusic(track: MusicTrack) = Unit
    override fun playSfx(cue: SoundCue) = Unit
    override fun updateVolumes(musicVol: Float, sfxVol: Float, musicMuted: Boolean, sfxMuted: Boolean) = Unit
    override fun pause() = Unit
    override fun resume() = Unit
    override fun stopAll() = Unit
}
