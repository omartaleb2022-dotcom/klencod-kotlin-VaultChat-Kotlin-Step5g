package com.vaultchat.app.ui

import android.media.MediaPlayer
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

/** مشغّل صوت واحد مشترك (رسالة واحدة تشتغل بكل وقت)، مع سرعة 1x / 1.5x / 2x مثل النسخة القديمة. */
class AudioController {
    private var mp: MediaPlayer? = null
    private var ticker: Job? = null

    private val _key = MutableStateFlow<String?>(null)
    val key: StateFlow<String?> = _key.asStateFlow()
    private val _playing = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = _playing.asStateFlow()
    private val _pos = MutableStateFlow(0)
    val pos: StateFlow<Int> = _pos.asStateFlow()
    private val _dur = MutableStateFlow(0)
    val dur: StateFlow<Int> = _dur.asStateFlow()
    private val _speed = MutableStateFlow(1f)
    val speed: StateFlow<Float> = _speed.asStateFlow()

    private fun applySpeed(p: MediaPlayer) {
        if (Build.VERSION.SDK_INT >= 23) runCatching { p.playbackParams = p.playbackParams.setSpeed(_speed.value) }
    }

    fun start(scope: CoroutineScope, key: String, f: File): Boolean {
        stop()
        val p = MediaPlayer()
        try {
            p.setDataSource(f.absolutePath)
            p.setOnCompletionListener { stop() }
            p.setOnErrorListener { _, _, _ -> stop(); true }
            p.prepare()
            p.start()
            applySpeed(p)
        } catch (_: Throwable) {
            runCatching { p.release() }
            return false
        }
        mp = p
        _key.value = key; _dur.value = p.duration; _pos.value = 0; _playing.value = true
        ticker = scope.launch {
            while (true) {
                mp?.let { if (it.isPlaying) _pos.value = it.currentPosition }
                delay(100)
            }
        }
        return true
    }

    fun toggle() {
        val p = mp ?: return
        if (_playing.value) { runCatching { p.pause() }; _playing.value = false }
        else { runCatching { p.start(); applySpeed(p) }; _playing.value = true }
    }

    fun cycleSpeed() {
        _speed.value = when (_speed.value) { 1f -> 1.5f; 1.5f -> 2f; else -> 1f }
        val p = mp
        if (p != null && _playing.value) applySpeed(p)
    }

    fun stop() {
        ticker?.cancel(); ticker = null
        mp?.let { runCatching { it.stop() }; runCatching { it.release() } }
        mp = null
        _key.value = null; _playing.value = false; _pos.value = 0; _dur.value = 0
    }
}
