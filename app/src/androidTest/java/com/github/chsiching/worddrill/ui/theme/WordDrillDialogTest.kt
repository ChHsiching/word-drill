package com.github.chsiching.worddrill.ui.theme

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
                // The way a screen hosts a dialog. It leaves the composition once dismissed.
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

    private fun pressBack() {
        Espresso.pressBack()
        composeRule.waitForIdle()
    }

    /** The dialog window leaves with an animation, so the tree needs a moment without it. */
    private fun awaitGone() {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("删除词书").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithText("删除词书").assertDoesNotExist()
    }

    @Test
    fun tapOutside_doesNotDismiss() {
        setContent()
        composeRule.tapOutsideTheDialog()
        assertThat(dismissed).isEqualTo(0)
        composeRule.onNodeWithText("删除词书").assertIsDisplayed()
    }

    @Test
    fun back_dismissesByDefault() {
        setContent()
        pressBack()
        assertThat(dismissed).isEqualTo(1)
        awaitGone()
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
