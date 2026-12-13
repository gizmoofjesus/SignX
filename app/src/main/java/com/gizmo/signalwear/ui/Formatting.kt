package com.gizmo.signalwear.ui

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.gizmo.signalwear.R
import com.gizmo.signalwear.data.ChatTime
import com.gizmo.signalwear.data.classifyTime

@Composable
fun chatTimeLabel(epochMs: Long, nowMs: Long): String {
    val is24Hour = DateFormat.is24HourFormat(LocalContext.current)
    return when (val time = classifyTime(epochMs, nowMs, is24Hour)) {
        is ChatTime.Clock -> time.text
        ChatTime.Yesterday -> stringResource(R.string.yesterday)
        is ChatTime.Weekday -> time.text
        is ChatTime.Date -> time.text
    }
}

@Composable
fun disappearLabel(ttlMs: Long): String {
    return when (ttlMs) {
        0L -> stringResource(R.string.disappear_off)
        5 * 60_000L -> stringResource(R.string.disappear_5_min)
        60 * 60_000L -> stringResource(R.string.disappear_1_hour)
        8 * 60 * 60_000L -> stringResource(R.string.disappear_8_hours)
        24 * 60 * 60_000L -> stringResource(R.string.disappear_1_day)
        7 * 24 * 60 * 60_000L -> stringResource(R.string.disappear_1_week)
        else -> stringResource(R.string.disappear_custom)
    }
}
