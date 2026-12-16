package dev.first2d.platform

import android.app.Activity
import android.os.Build
import android.view.*
import dev.first2d.engine.audio.AudioMixer
import dev.first2d.runtime.CanvasScreen

abstract class CanvasActivity : Activity() {
    /** Shared by the editor's preview and auditions, and by exported games. */
    val audio: AudioMixer by lazy { AudioMixer(AndroidMixer(this)) }
    private var view: CanvasView? = null
    private var screen: CanvasScreen? = null

    protected fun show(screen: CanvasScreen) {
        this.screen = screen
        view = CanvasView(this, screen)
        setContentView(view)
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) {
                navigateBack()
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.apply {
                hide(WindowInsets.Type.systemBars())
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        }
    }

    @Deprecated("For Android 8–12")
    override fun onBackPressed() = navigateBack()
    private fun navigateBack() { if (screen?.back() != true) finish() }

    override fun onDestroy() {
        audio.stop()
        super.onDestroy()
    }

    override fun onPause() {
        screen?.pause()
        audio.pause()
        super.onPause()
    }

    fun redraw(delayMillis: Long) {
        if (delayMillis == 0L) view?.postInvalidateOnAnimation() else view?.postInvalidateDelayed(delayMillis)
    }
}
