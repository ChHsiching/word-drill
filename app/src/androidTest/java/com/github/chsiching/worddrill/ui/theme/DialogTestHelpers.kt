package com.github.chsiching.worddrill.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.performTouchInput

/** Taps a corner of the dialog window, which lies outside the sheet. That is the scrim. */
fun ComposeContentTestRule.tapOutsideTheDialog() {
    onNode(isDialog()).performTouchInput { click(Offset(2f, 2f)) }
    waitForIdle()
}
