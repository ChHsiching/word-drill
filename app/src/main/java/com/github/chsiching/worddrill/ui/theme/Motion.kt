package com.github.chsiching.worddrill.ui.theme

import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Whether the system asks for no animations (the animator duration scale is 0). Motion that
 * only decorates, a shimmer or a sweep, stops then and leaves a still picture; a change of
 * state still shows, it just does not move.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}
