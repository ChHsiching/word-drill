package com.github.chsiching.worddrill.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isDialog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The closing rules of the shared dialog: a tap outside never closes it, the Back key closes
 *  it by default, and the Back key parameter turns that off. */
@RunWith(AndroidJUnit4::class)
class WordDrillDialogTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var dismissed = 0

    private fun setContent(dismissOnBackPress: Boolean = true) {
        dismissed = 0
        composeRule.setContent {
            WordDrillTheme {
                // The way a screen hosts a dialog: gone from the composition once dismissed.
                var shown by remember { mutableStateOf(true) }
                if (shown) {
                    WordDrillDialog(
                        onDismissRequest = {
                            dismissed++
                            shown = false
                        },
                        title = "删除词书",
                        message = "可从回收站恢复",
                        dismissOnBackPress = dismissOnBackPress,
                        buttons = {
                            DialogButton(text = "取消", onClick = {
                                dismissed++
                                shown = false
                            })
                        },
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun tapOutside() {
        // The dialog window fills the screen; its corner lies outside the sheet.
        composeRule.onNode(isDialog()).performTouchInput { click(Offset(2f, 2f)) }
        composeRule.waitForIdle()
    }

    private fun pressBack() {
        Espresso.pressBack()
        composeRule.waitForIdle()
    }

    @Test
    fun tapOutside_doesNotDismiss() {
        setContent()
        tapOutside()
        assertThat(dismissed).isEqualTo(0)
        composeRule.onNodeWithText("删除词书").assertIsDisplayed()
    }

    @Test
    fun back_dismissesByDefault() {
        setContent()
        pressBack()
        assertThat(dismissed).isEqualTo(1)
        composeRule.onNodeWithText("删除词书").assertDoesNotExist()
    }

    @Test
    fun back_doesNothing_whenTheParameterIsOff() {
        setContent(dismissOnBackPress = false)
        pressBack()
        assertThat(dismissed).isEqualTo(0)
        composeRule.onNodeWithText("删除词书").assertIsDisplayed()
        composeRule.onNodeWithText("取消").performClick()
        composeRule.waitForIdle()
        assertThat(dismissed).isEqualTo(1)
    }
}
