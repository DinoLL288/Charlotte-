package com.charlotte.luke.nativeapp.data

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import com.charlotte.luke.nativeapp.R
import com.charlotte.luke.nativeapp.logic.popSoundRate

/**
 * Bubble Pop sounds (bubble-pop.html). The site plays little WebAudio
 * tones: a triangle pop at 400 + combo*30 Hz for 0.12s, a two-note
 * square power-up (660 then 880 Hz), and a two-note sine ending (330
 * then 220 Hz) — all at gain 0.08 with an exponential fade. The native
 * game plays the same notes from five tiny synthesised WAVs bundled in
 * res/raw (54 KB total, generated to match those exact frequencies,
 * waveforms and fades), through a SoundPool so pops stay light on a
 * 4 GB phone. The pop pitch rises with the combo by playing the one
 * 400 Hz sample faster ([popSoundRate]); SoundPool rates run 0.5–2.0,
 * so very long combos top out at 800 Hz. Sounds only load once and
 * never play before their sample has finished loading.
 */
class PopSoundPlayer(context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private val pool = SoundPool.Builder()
        .setMaxStreams(5)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()
    private val loaded = mutableSetOf<Int>()
    private val popId = pool.load(context, R.raw.pop_400, 1)
    private val power660Id = pool.load(context, R.raw.power_660, 1)
    private val power880Id = pool.load(context, R.raw.power_880, 1)
    private val end330Id = pool.load(context, R.raw.end_330, 1)
    private val end220Id = pool.load(context, R.raw.end_220, 1)

    init {
        pool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) loaded.add(sampleId)
        }
    }

    /** One pop, pitched by the combo after the pop (like the site's popSound(combo)). */
    fun pop(combo: Int) {
        play(popId, popSoundRate(combo))
    }

    /** The power-up jingle: 660 Hz, then 880 Hz 120ms later. */
    fun power() {
        play(power660Id, 1f)
        handler.postDelayed({ play(power880Id, 1f) }, 120)
    }

    /** The time's-up jingle: 330 Hz, then 220 Hz 200ms later. */
    fun end() {
        play(end330Id, 1f)
        handler.postDelayed({ play(end220Id, 1f) }, 200)
    }

    private fun play(sampleId: Int, rate: Float) {
        if (loaded.contains(sampleId)) {
            pool.play(sampleId, 1f, 1f, 1, 0, rate)
        }
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        pool.release()
    }
}
