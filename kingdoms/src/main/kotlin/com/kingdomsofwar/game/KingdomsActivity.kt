package com.kingdomsofwar.game

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import dev.first2d.platform.CanvasActivity
import dev.kingdomsofwar.audio.GameSoundEngine
import dev.kingdomsofwar.audio.MusicTrack
import dev.kingdomsofwar.audio.SoundCue
import dev.kingdomsofwar.data.GameData
import dev.kingdomsofwar.data.PlayerState
import dev.kingdomsofwar.net.BackendConfig
import dev.kingdomsofwar.net.LocalDevMultiplayerService
import dev.kingdomsofwar.net.MultiplayerService
import dev.kingdomsofwar.net.SupabaseMultiplayerService
import dev.kingdomsofwar.save.SaveSystem
import dev.kingdomsofwar.sim.BuildingSystem
import dev.kingdomsofwar.ui.KingdomsHost
import dev.kingdomsofwar.ui.KingdomsScreen
import java.io.File
import java.util.concurrent.Executors

/**
 * Standalone Android host for Kingdoms of War, built on First2D's CanvasActivity & Surface.
 * Wires persistent SHA-256 atomic saves, independent MediaPlayer music + SoundPool multi-SFX,
 * and optional Supabase server-authoritative backend (clearly labeled Local Dev Mode when unconfigured).
 */
class KingdomsActivity : CanvasActivity(), KingdomsHost {
    private val saveFile: File by lazy { filesDir.resolve("kingdoms_save.json") }
    private val diskExecutor = Executors.newSingleThreadExecutor()
    private lateinit var gameScreen: KingdomsScreen
    private lateinit var soundEngine: AndroidKoWSound
    private lateinit var mpService: MultiplayerService

    override val sound: GameSoundEngine get() = soundEngine
    override val multiplayer: MultiplayerService get() = mpService

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        // Load balanced JSON tables from assets (falls back safely to built-in curves if absent)
        runCatching { assets.open("game_data.json").use { GameData.loadJson(it) } }

        val backendCfg = BackendConfig(
            supabaseUrl = BuildConfig.SUPABASE_URL,
            publishableKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY,
        )
        mpService = if (backendCfg.isOnlineConfigured) {
            SupabaseMultiplayerService(backendCfg)
        } else {
            LocalDevMultiplayerService()
        }

        soundEngine = AndroidKoWSound(this)
        val loaded = SaveSystem.loadFromFile(saveFile, System.currentTimeMillis())
        gameScreen = KingdomsScreen(loaded.state, this)
        show(gameScreen)
        if (loaded.message.isNotEmpty()) {
            Toast.makeText(this, loaded.message, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        if (::gameScreen.isInitialized) gameScreen.resumeGame()
    }

    override fun onPause() {
        if (::gameScreen.isInitialized) gameScreen.flushSave()
        super.onPause()
    }

    override fun onDestroy() {
        if (::gameScreen.isInitialized) gameScreen.flushSave()
        if (::soundEngine.isInitialized) soundEngine.stopAll()
        diskExecutor.shutdown()
        super.onDestroy()
    }

    override fun redraw() {
        redraw(0L)
    }

    override fun saveState(state: PlayerState) {
        diskExecutor.execute {
            SaveSystem.saveToFile(saveFile, state)
        }
    }

    override fun resetKingdom(): PlayerState {
        val fresh = BuildingSystem.createStarterKingdom(nowMs = System.currentTimeMillis())
        saveState(fresh)
        return fresh
    }

    override fun promptText(title: String, initial: String, onAccept: (String) -> Unit) {
        runOnUiThread {
            val pad = (22 * resources.displayMetrics.density).toInt()
            val edit = EditText(this).apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                filters = arrayOf(InputFilter.LengthFilter(180))
                setSingleLine(true)
                setText(initial)
                selectAll()
            }
            val wrap = FrameLayout(this).apply { setPadding(pad, 0, pad, 0); addView(edit) }
            val dlg = AlertDialog.Builder(this)
                .setTitle(title)
                .setView(wrap)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    onAccept(edit.text.toString())
                    redraw(0L)
                }
                .create()
            edit.requestFocus()
            dlg.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
            dlg.show()
        }
    }

    override fun copyToClipboard(label: String, text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}

/**
 * Dual-engine Android audio: MediaPlayer for seamless looping music + SoundPool for crisp overlapping combat SFX,
 * with completely independent Music and SFX volume & mute controls.
 */
private class AndroidKoWSound(private val context: Context) : GameSoundEngine {
    private var musicPlayer: MediaPlayer? = null
    private var currentTrack: MusicTrack? = null
    private var musicVol = 0.55f
    private var sfxVol = 0.80f
    private var musicMuted = false
    private var sfxMuted = false
    private var paused = false

    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val sfxPool = SoundPool.Builder()
        .setMaxStreams(8)
        .setAudioAttributes(attrs)
        .build()

    private val soundIds = mutableMapOf<SoundCue, Int>()

    init {
        for (cue in SoundCue.entries) {
            if (cue == SoundCue.VICTORY || cue == SoundCue.DEFEAT) continue
            runCatching {
                context.assets.openFd(cue.assetPath).use { afd ->
                    soundIds[cue] = sfxPool.load(afd, 1)
                }
            }
        }
    }

    override fun playMusic(track: MusicTrack) {
        if (currentTrack == track && musicPlayer != null) return
        currentTrack = track
        musicPlayer?.release()
        musicPlayer = null
        runCatching {
            val mp = MediaPlayer()
            mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).build())
            context.assets.openFd(track.assetPath).use { afd ->
                mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            }
            mp.isLooping = true
            val v = if (musicMuted) 0f else musicVol
            mp.setVolume(v, v)
            mp.setOnPreparedListener {
                if (musicPlayer === mp && !paused) mp.start()
            }
            musicPlayer = mp
            mp.prepareAsync()
        }
    }

    override fun playSfx(cue: SoundCue) {
        if (sfxMuted || sfxVol <= 0.01f) return
        if (cue == SoundCue.VICTORY || cue == SoundCue.DEFEAT) {
            runCatching {
                val mp = MediaPlayer()
                context.assets.openFd(cue.assetPath).use { afd ->
                    mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                }
                mp.setVolume(sfxVol, sfxVol)
                mp.setOnCompletionListener { it.release() }
                mp.prepareAsync()
                mp.setOnPreparedListener { it.start() }
            }
            return
        }
        val id = soundIds[cue] ?: return
        sfxPool.play(id, sfxVol, sfxVol, 1, 0, 1f)
    }

    override fun updateVolumes(musicVol: Float, sfxVol: Float, musicMuted: Boolean, sfxMuted: Boolean) {
        this.musicVol = musicVol.coerceIn(0f, 1f)
        this.sfxVol = sfxVol.coerceIn(0f, 1f)
        this.musicMuted = musicMuted
        this.sfxMuted = sfxMuted
        val mv = if (musicMuted) 0f else this.musicVol
        runCatching { musicPlayer?.setVolume(mv, mv) }
    }

    override fun pause() {
        paused = true
        runCatching { musicPlayer?.takeIf { it.isPlaying }?.pause() }
        sfxPool.autoPause()
    }

    override fun resume() {
        paused = false
        runCatching { musicPlayer?.start() }
        sfxPool.autoResume()
    }

    override fun stopAll() {
        paused = true
        runCatching { musicPlayer?.release() }
        musicPlayer = null
        currentTrack = null
        sfxPool.release()
    }
}
