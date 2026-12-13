package com.gizmo.signalwear.ui

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator

fun performClick(context: Context) {
    val vibrator = context.getSystemService(Vibrator::class.java) ?: return
    if (!vibrator.hasVibrator()) return
    vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
}
