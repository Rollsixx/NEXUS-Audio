package com.nexus.audio.dsp

import kotlin.math.*

data class DspSettings(
    val enabled: Boolean = false, val preampDb: Float = 0f,
    val autoHeadroom: Boolean = true, val bassDb: Float = 0f,
    val width: Float = 1f, val balance: Float = 0f, val mono: Boolean = false,
    val compressor: Boolean = false, val thresholdDb: Float = -18f,
    val ratio: Float = 3f, val attackMs: Float = 15f, val releaseMs: Float = 150f,
    val limiter: Boolean = true, val ceilingDb: Float = -1f,
    val eq: EqSettings = EqSettings()
) {
    fun sanitized() = copy(
        preampDb = preampDb.bounded(-24f, 6f, 0f), bassDb = bassDb.bounded(0f, 12f, 0f),
        width = width.bounded(0f, 2f, 1f), balance = balance.bounded(-1f, 1f, 0f),
        thresholdDb = thresholdDb.bounded(-48f, 0f, -18f), ratio = ratio.bounded(1f, 12f, 3f),
        attackMs = attackMs.bounded(1f, 100f, 15f), releaseMs = releaseMs.bounded(20f, 1000f, 150f),
        ceilingDb = ceilingDb.bounded(-12f, -0.1f, -1f), eq = eq.sanitized()
    )
    // Conservative peak bound for the bass shelf and mid/side widening.
    val headroomDb: Float get() = if (!enabled || !autoHeadroom) 0f else
        max(0f, preampDb + bassDb + eq.boostBoundDb + (if (mono) 0f else 20f * log10(max(1f,width))))
    val effectiveGainDb: Float get() = preampDb - headroomDb
}
private fun Float.bounded(min:Float,max:Float,fallback:Float) = if(isFinite()) coerceIn(min,max) else fallback
internal fun dbGain(db:Float):Float = 10f.pow(db/20f)
internal fun levelDb(value:Float):Float = if(value<=0.000001f) -120f else 20f*log10(value)
data class DspMeter(
    val sampleRate:Int=0, val channels:Int=0, val peakDb:Float=-120f, val rmsDb:Float=-120f,
    val inputPeakDb:Float=-120f, val reductionDb:Float=0f, val limiterReductionDb:Float=0f,
    val clippedSamples:Long=0, val spectrum:List<Float> = emptyList(), val frequencies:List<Float> = emptyList(),
    val updatedAtMs:Long=0, val processing:Boolean=false
)
