package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import com.example.data.sfDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class CaptchaAlarmManager(private val context: Context) {

    companion object {
        private val KEY_ALARM_VOLUME = floatPreferencesKey("captcha_alarm_volume")
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _volume = MutableStateFlow(0.85f)
    val volume: StateFlow<Float> = _volume.asStateFlow()

    private val _isRinging = MutableStateFlow(false)
    val isRinging: StateFlow<Boolean> = _isRinging.asStateFlow()

    private var mediaPlayer: MediaPlayer? = null
    private var toneGenerator: ToneGenerator? = null
    private var toneLoopJob: Job? = null
    private var testStopJob: Job? = null

    suspend fun loadVolume(): Float {
        val prefs = context.sfDataStore.data.first()
        val saved = (prefs[KEY_ALARM_VOLUME] ?: 0.85f).coerceIn(0f, 1f)
        _volume.value = saved
        return saved
    }

    suspend fun setVolume(newVolume: Float) {
        val clamped = newVolume.coerceIn(0f, 1f)
        _volume.value = clamped
        runCatching {
            mediaPlayer?.setVolume(clamped, clamped)
        }
        context.sfDataStore.edit { prefs ->
            prefs[KEY_ALARM_VOLUME] = clamped
        }
    }

    fun startLoopingAlarm() {
        testStopJob?.cancel()
        if (_isRinging.value) return
        _isRinging.value = true
        playAlarmInternal(loop = true)
    }

    fun playTestSound() {
        stopAlarm()
        _isRinging.value = true
        playAlarmInternal(loop = false)
        testStopJob = scope.launch {
            delay(3_000L)
            stopAlarm()
        }
    }

    fun stopAlarm() {
        testStopJob?.cancel()
        testStopJob = null
        toneLoopJob?.cancel()
        toneLoopJob = null
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        runCatching { toneGenerator?.release() }
        toneGenerator = null
        _isRinging.value = false
    }

    private fun playAlarmInternal(loop: Boolean) {
        val vol = _volume.value.coerceIn(0f, 1f)
        val candidateUris: List<Uri?> = listOf(
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        )

        for (uri in candidateUris) {
            if (uri == null) continue
            try {
                val mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    setDataSource(context, uri)
                    isLooping = loop
                    setVolume(vol, vol)
                    prepare()
                    start()
                }
                mediaPlayer = mp
                return
            } catch (_: Throwable) {
                // Fall through to next available sound source
            }
        }

        // Ultimate fallback: ToneGenerator
        try {
            val tg = ToneGenerator(AudioManager.STREAM_ALARM, (vol * 100).toInt().coerceIn(5, 100))
            toneGenerator = tg
            toneLoopJob = scope.launch {
                while (isActive && _isRinging.value) {
                    tg.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 500)
                    delay(900L)
                    if (!loop) break
                }
            }
        } catch (_: Throwable) {
        }
    }
}
