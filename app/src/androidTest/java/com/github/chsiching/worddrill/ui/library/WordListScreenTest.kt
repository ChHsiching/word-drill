package com.github.chsiching.worddrill.ui.library

import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.chsiching.worddrill.data.local.WordDrillDatabase
import com.github.chsiching.worddrill.data.local.entity.Book
import com.github.chsiching.worddrill.data.local.entity.BookWord
import com.github.chsiching.worddrill.data.local.entity.Sense
import com.github.chsiching.worddrill.data.settings.DeckOrdering
import com.github.chsiching.worddrill.data.settings.PhoneticPreference
import com.github.chsiching.worddrill.ui.theme.WordDrillTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WordListScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var db: WordDrillDatabase
    private val settings = com.github.chsiching.worddrill.data.settings.SettingsRepository(
        ApplicationProvider.getApplicationContext()
    )
    private val deckSequence = com.github.chsiching.worddrill.ui.DeckSequenceState()
    private var customBookId: Long = 0L
    private var presetBookId: Long = 0L

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, WordDrillDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        customBookId = db.bookDao().insert(Book(name = "我的生词本", isPreset = false))
        presetBookId = db.bookDao().insert(Book(name = "CET-4", isPreset = true))
        seedOneWord(customBookId, "apple", "n.", "苹果")
        Unit
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun seedOneWord(bookId: Long, text: String, pos: String, meaning: String) =
        runBlocking {
            // Reuse an existing word row: text is UNIQUE and a plain insert would
            // conflict-IGNORE to -1, breaking the sense's foreign key (#60 tests
            // seed "apple" on top of setUp's).
            val wId = db.wordDao().findOrInsertWord(text, null)
            db.wordDao().insertSense(Sense(wordId = wId, pos = pos, meaning = meaning))
            db.bookDao().linkBookWord(BookWord(bookId, wId))
            Unit
        }

    private fun setContentFor(
        bookId: Long,
        hidePhonetic: Boolean = false,
        phoneticPreference: com.github.chsiching.worddrill.data.settings.PhoneticPreference =
            com.github.chsiching.worddrill.data.settings.PhoneticPreference.US,
    ) {
        val vm = WordListViewModel(
            savedStateHandle = androidx.lifecycle.SavedStateHandle(
                mapOf("bookId" to bookId.toString())
            ).also { },
            db = db,
            wordDao = db.wordDao(),
            bookDao = db.bookDao(),
            dictionaryDao = db.dictionaryDao(),
            settings = settings,
            progressResetter = com.github.chsiching.worddrill.data.ProgressResetter(
                db, db.bookDao(), settings,
            ),
            deckSequence = deckSequence,
        )
        composeRule.setContent {
            WordDrillTheme {
                Surface {
                    WordListScreen(
                        onBack = {},
                        hidePhonetic = hidePhonetic,
                        phoneticPreference = phoneticPreference,
                        viewModel = vm,
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    /** The production environment's ViewConfiguration expands every
     *  Modifier.clickable touch region to the 48dp minimum touch target; the
     *  Compose test environment's own default is zero, so a test that must
     *  reproduce on-device touch dispatch (the letter bar) has to opt in. */
    private class FortyEightDpTouchTargets(wrapped: androidx.compose.ui.platform.ViewConfiguration) :
        androidx.compose.ui.platform.ViewConfiguration by wrapped {
        override val minimumTouchTargetSize: androidx.compose.ui.unit.DpSize
            get() = androidx.compose.ui.unit.DpSize(48.dp, 48.dp)
    }

    private fun setContentForWithProductionTouchTargets(bookId: Long) {
        val vm = WordListViewModel(
            savedStateHandle = androidx.lifecycle.SavedStateHandle(
                mapOf("bookId" to bookId.toString())
            ).also { },
            db = db,
            wordDao = db.wordDao(),
            bookDao = db.bookDao(),
            dictionaryDao = db.dictionaryDao(),
            settings = settings,
            progressResetter = com.github.chsiching.worddrill.data.ProgressResetter(
                db, db.bookDao(), settings,
            ),
            deckSequence = deckSequence,
        )
        composeRule.setContent {
            WordDrillTheme {
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalViewConfiguration provides
                        FortyEightDpTouchTargets(
                            androidx.compose.ui.platform.LocalViewConfiguration.current
                        )
                ) {
                    Surface {
                        WordListScreen(
                            onBack = {},
                            viewModel = vm,
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun customBook_showsWords_andAddEntry() {
        setContentFor(customBookId)
        composeRule.onNodeWithText("apple").assertIsDisplayed()
        composeRule.onNodeWithText("苹果").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("新增词条").assertIsDisplayed()
    }

    @Test
    fun addWord_appearsInListAfterSubmit() {
        setContentFor(customBookId)
        composeRule.onNodeWithContentDescription("新增词条").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("单词").performTextInput("balance")
        selectPosFromDropdown("n.")
        composeRule.onNodeWithText("释义").performTextInput("平衡")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("确定").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("balance").assertIsDisplayed()
        composeRule.onNodeWithText("平衡").assertIsDisplayed()
        val words = runBlocking { db.wordDao().getWordsWithSensesByBook(customBookId) }
        assertThat(words.any { it.word.text == "balance" }).isTrue()
    }

    @Test
    fun addWord_reusesGlobalWordPool() {
        setContentFor(customBookId)
        composeRule.onNodeWithContentDescription("新增词条").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("单词").performTextInput("apple")
        selectPosFromDropdown("v.")
        composeRule.onNodeWithText("释义").performTextInput("囤积")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("确定").performClick()
        composeRule.waitForIdle()

        val appleCount = runBlocking {
            db.wordDao().getByText("apple")?.let { 1 } ?: 0
        }
        assertThat(appleCount).isEqualTo(1)
        val senses = runBlocking {
            db.wordDao().getByText("apple")?.let { db.wordDao().getSensesForWord(it.wordId) } ?: emptyList()
        }
        assertThat(senses).hasSize(2)
    }

    private fun selectPosFromDropdown(pos: String) {
        composeRule.onNodeWithText("词性").performClick()
        composeRule.waitForIdle()
        val candidates = composeRule.onAllNodes(
            androidx.compose.ui.test.hasText(pos, substring = false)
        )
        candidates[candidates.fetchSemanticsNodes().size - 1].performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun editSense_updatesPosAndMeaning_inListAndDb() {
        setContentFor(customBookId)
        composeRule.onNodeWithText("苹果").performClick()
        composeRule.waitForIdle()
        // Target by label, not by hasSetTextAction index: the screen's search bar
        // is also a text field and shifts positional indexes.
        composeRule.onNodeWithText("词性").performTextReplacement("v.")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("释义").performTextReplacement("囤积")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("确定").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("囤积").assertIsDisplayed()
        composeRule.onNodeWithText("苹果").assertDoesNotExist()
        val sense = runBlocking {
            db.wordDao().getByText("apple")!!.let { db.wordDao().getSensesForWord(it.wordId).single() }
        }
        assertThat(sense.pos).isEqualTo("v.")
        assertThat(sense.meaning).isEqualTo("囤积")
        Unit
    }

    @Test
    fun deleteWord_opensConfirmDialog_thenSoftDeletesOnConfirm() {
        setContentFor(customBookId)
        composeRule.onNodeWithContentDescription("删除").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("删除词条").assertIsDisplayed()
        composeRule.onNodeWithText("可从回收站恢复").assertIsDisplayed()

        composeRule.onAllNodes(androidx.compose.ui.test.hasText("删除", substring = false)).onFirst().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("apple").assertDoesNotExist()
        val stillThere = runBlocking { db.wordDao().getByText("apple") != null }
        assertThat(stillThere).isTrue()
        val deleted = runBlocking { db.bookDao().getDeleted(customBookId, 1L) }
        assertThat(deleted).isTrue()
    }

    @Test
    fun deleteWord_cancelDoesNotSoftDelete() {
        setContentFor(customBookId)
        composeRule.onNodeWithContentDescription("删除").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("取消").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("apple").assertIsDisplayed()
        val deleted = runBlocking { db.bookDao().getDeleted(customBookId, 1L) }
        assertThat(deleted).isFalse()
    }

    @Test
    fun addWord_sameWordAgain_keepsTheDialogAndSaysItIsAlreadyInTheBook() {
        setContentFor(customBookId)
        composeRule.onNodeWithContentDescription("新增词条").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("单词").performTextInput("apple")
        selectPosFromDropdown("n.")
        composeRule.onNodeWithText("释义").performTextInput("苹果")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("确定").performClick()

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(androidx.compose.ui.test.hasText("该单词已在本词书中"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        // The dialog stays open and the book is not changed a second time.
        composeRule.onNodeWithText("新增词条").assertIsDisplayed()
        composeRule.onNodeWithText("确定").assertIsNotEnabled()
        assertThat(runBlocking { db.bookDao().countWordsInBook(customBookId) }).isEqualTo(1)
    }

    @Test
    fun addWord_wordRemovedFromTheBookEarlier_comesBack() {
        setContentFor(customBookId)
        composeRule.onNodeWithContentDescription("删除").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(androidx.compose.ui.test.hasText("删除", substring = false)).onFirst().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("apple").assertDoesNotExist()

        composeRule.onNodeWithContentDescription("新增词条").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("单词").performTextInput("apple")
        selectPosFromDropdown("n.")
        composeRule.onNodeWithText("释义").performTextInput("苹果")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("确定").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("apple").assertIsDisplayed()
        assertThat(runBlocking { db.bookDao().getDeleted(customBookId, 1L) }).isFalse()
    }

    @Test
    fun addDialog_wordTheDictionaryKnows_keepsPosAndMeaningReadOnly() {
        runBlocking {
            db.dictionaryDao().insertAll(
                listOf(
                    com.github.chsiching.worddrill.data.local.entity.DictionaryEntry(
                        word = "dog", pos = "n.", meaning = "狗",
                    ),
                )
            )
        }
        setContentFor(customBookId)
        composeRule.onNodeWithContentDescription("新增词条").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("单词").performTextInput("dog")
        // The dictionary fills the two fields after its short debounce.
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(androidx.compose.ui.test.hasText("狗")).fetchSemanticsNodes().isNotEmpty()
        }

        // A dictionary word takes the dictionary's senses. The form says so and does not
        // offer a combination of its own that would not be saved.
        composeRule.onNodeWithText("词典已收录，加入后采用词典的全部释义").assertIsDisplayed()
        composeRule.onNode(androidx.compose.ui.test.hasText("词性") and isEnabled().not()).assertIsDisplayed()
        composeRule.onNode(androidx.compose.ui.test.hasText("释义") and isEnabled().not()).assertIsDisplayed()

        composeRule.onNodeWithText("确定").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("dog").assertIsDisplayed()
        composeRule.onNodeWithText("狗").assertIsDisplayed()
    }

    @Test
    fun addDialog_fastTyping_keepsEveryCharacterInOrder() {
        setContentFor(customBookId)
        composeRule.onNodeWithContentDescription("新增词条").performClick()
        composeRule.waitForIdle()
        // One commit per character, the way a soft keyboard sends text, with no frame in between.
        "qwertyuiopa".forEach { composeRule.onNodeWithText("单词").performTextInput(it.toString()) }
        "testmeaning".forEach { composeRule.onNodeWithText("释义").performTextInput(it.toString()) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("qwertyuiopa").assertIsDisplayed()
        composeRule.onNodeWithText("testmeaning").assertIsDisplayed()
    }

    @Test
    fun emptyCustomBook_saysHowToAddTheFirstWord() {
        val emptyBookId = runBlocking { db.bookDao().insert(Book(name = "空词书", isPreset = false)) }
        setContentFor(emptyBookId)
        composeRule.onNodeWithText("还没有单词，点右上角的加号添加").assertIsDisplayed()
    }

    @Test
    fun emptyReviewBook_saysThereIsNothingToReview() {
        val reviewBookId = runBlocking { db.bookDao().insert(Book(name = "复习", isPreset = true)) }
        setContentFor(reviewBookId)
        composeRule.onNodeWithText("还没有要复习的单词").assertIsDisplayed()
    }

    @Test
    fun presetBook_isReadOnly_noAddEditRemoveEntries() {
        setContentFor(presetBookId)
        composeRule.onNodeWithContentDescription("新增词条").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("编辑释义").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("删除").assertDoesNotExist()
        composeRule.onNodeWithText("CET-4").assertIsDisplayed()
    }

    @Test
    fun addDialog_posField_isDropdownWithOptions() {
        setContentFor(customBookId)
        composeRule.onNodeWithContentDescription("新增词条").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("词性").performClick()
        composeRule.waitForIdle()
        for (pos in WORD_LIST_POS_OPTIONS) {
            val matches = composeRule.onAllNodes(androidx.compose.ui.test.hasText(pos, substring = false))
            assertThat(matches.fetchSemanticsNodes().size).isAtLeast(1)
        }
    }

    @Test
    fun addDialog_halfFilled_eachBlankFieldReportsItsOwnGap() {
        setContentFor(customBookId)
        composeRule.onNodeWithContentDescription("新增词条").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("单词").performTextInput("zzqq")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("词性不能为空").assertIsDisplayed()
        composeRule.onNodeWithText("释义不能为空").assertIsDisplayed()
        composeRule.onNodeWithText("单词不能为空").assertDoesNotExist()

        selectPosFromDropdown("n.")
        composeRule.onNodeWithText("词性不能为空").assertDoesNotExist()
        composeRule.onNodeWithText("释义不能为空").assertIsDisplayed()

        composeRule.onNodeWithText("释义").performTextInput("测试")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("释义不能为空").assertDoesNotExist()
    }

    @Test
    fun editDialog_clearedPos_reportsOnlyThePosGap() {
        setContentFor(customBookId)
        composeRule.onNodeWithText("苹果").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("词性").performTextReplacement("")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("词性不能为空").assertIsDisplayed()
        composeRule.onNodeWithText("释义不能为空").assertDoesNotExist()
    }

    @Test
    fun wordList_ordersMixedCase_interleaved() {
        seedOneWord(customBookId, "Zebra", "n.", "斑马")
        seedOneWord(customBookId, "core", "n.", "核心")
        seedOneWord(customBookId, "Apple", "n.", "苹果树")
        setContentFor(customBookId)

        val yApple = composeRule.onNodeWithText("Apple", substring = false).fetchSemanticsNode().positionInRoot.y
        val yAppleLower = composeRule.onNodeWithText("apple", substring = false).fetchSemanticsNode().positionInRoot.y
        val yCore = composeRule.onNodeWithText("core", substring = false).fetchSemanticsNode().positionInRoot.y
        val yZebra = composeRule.onNodeWithText("Zebra", substring = false).fetchSemanticsNode().positionInRoot.y
        assertThat(yApple).isLessThan(yAppleLower)
        assertThat(yAppleLower).isLessThan(yCore)
        assertThat(yCore).isLessThan(yZebra)
    }

    @Test
    fun search_filtersCaseInsensitively_live() {
        seedOneWord(customBookId, "Zebra", "n.", "斑马")
        seedOneWord(customBookId, "core", "n.", "核心")
        setContentFor(customBookId)

        composeRule.onNodeWithText("搜索单词").performTextInput("COR")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("core").assertIsDisplayed()
        composeRule.onNodeWithText("apple", substring = false).assertDoesNotExist()
        composeRule.onNodeWithText("Zebra").assertDoesNotExist()

        composeRule.onNodeWithText("COR", substring = false).performTextReplacement("zeb")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Zebra").assertIsDisplayed()
        composeRule.onNodeWithText("core").assertDoesNotExist()
    }

    @Test
    fun search_noMatch_showsEmptyResultState() {
        setContentFor(customBookId)

        composeRule.onNodeWithText("搜索单词").performTextInput("zzz")
        composeRule.waitForIdle()

        composeRule.onNodeWithText("没有匹配的单词").assertIsDisplayed()
        composeRule.onNodeWithText("apple", substring = false).assertDoesNotExist()
    }

    @Test
    fun search_afterScrollingDown_showsFirstMatchAtTop() {
        // E2e defect: a query typed while the list was scrolled down kept the stale
        // scroll index, clamped it to the shorter result and showed the LAST
        // matches instead of starting at the first one.
        val bookId = runBlocking {
            db.bookDao().insert(Book(name = "搜索定位词书", isPreset = false))
        }
        seedOneWord(bookId, "aaa", "n.", "首词")
        for (i in 1..15) seedOneWord(bookId, "abo%02d".format(i), "n.", "匹配词")
        for (i in 1..40) seedOneWord(bookId, "zz%02d".format(i), "n.", "填充词")
        setContentFor(bookId)

        composeRule.onNodeWithText("Z", substring = false).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("zz01", substring = false).assertIsDisplayed()

        composeRule.onNodeWithText("搜索单词").performTextInput("abo")
        composeRule.waitForIdle()

        composeRule.onNodeWithText("abo01", substring = false).assertIsDisplayed()
    }

    // --- Progress header and letter index bar (#60) ---

    @Test
    fun progressHeader_showsCompletionCount_resumePosition_deckSize() {
        val bookId = runBlocking {
            db.bookDao().insert(Book(name = "进度词书", isPreset = false, completionCount = 3))
        }
        seedOneWord(bookId, "apple", "n.", "苹果")
        seedOneWord(bookId, "banana", "n.", "香蕉")
        seedOneWord(bookId, "cherry", "n.", "樱桃")
        runBlocking { settings.setResumeWordId(bookId, db.wordDao().getByText("banana")!!.wordId) }
        setContentFor(bookId)

        composeRule.onNodeWithText("刷过 3 遍", substring = false).assertIsDisplayed()
        composeRule.onNodeWithText("2 / 3 词", substring = false).assertIsDisplayed()
    }

    @Test
    fun progressHeader_updatesLive_onResumeWriteAndCompletionIncrement() {
        val bookId = runBlocking {
            db.bookDao().insert(Book(name = "进度直播词书", isPreset = false, completionCount = 1))
        }
        seedOneWord(bookId, "apple", "n.", "苹果")
        seedOneWord(bookId, "banana", "n.", "香蕉")
        runBlocking { settings.setResumeWordId(bookId, db.wordDao().getByText("apple")!!.wordId) }
        setContentFor(bookId)

        composeRule.onNodeWithText("刷过 1 遍", substring = false).assertIsDisplayed()
        composeRule.onNodeWithText("1 / 2 词", substring = false).assertIsDisplayed()
        runBlocking {
            settings.setResumeWordId(bookId, db.wordDao().getByText("banana")!!.wordId)
            db.bookDao().incrementCompletionCount(bookId)
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(
                androidx.compose.ui.test.hasText("刷过 2 遍", substring = false)
            ).fetchSemanticsNodes().size == 1 &&
                composeRule.onAllNodes(
                    androidx.compose.ui.test.hasText("2 / 2 词", substring = false)
                ).fetchSemanticsNodes().size == 1
        }
    }

    @Test
    fun letterBar_tap_jumpsToLetterSection() {
        val bookId = runBlocking {
            db.bookDao().insert(Book(name = "字母条词书", isPreset = false))
        }
        seedOneWord(bookId, "apple", "n.", "苹果")
        seedOneWord(bookId, "banana", "n.", "香蕉")
        seedOneWord(bookId, "cherry", "n.", "樱桃")
        for (i in 1..30) seedOneWord(bookId, "m%02d".format(i), "n.", "词条")
        seedOneWord(bookId, "water", "n.", "水")
        setContentFor(bookId)

        // 'water' sits far below the fold: not composed before the jump.
        composeRule.onNodeWithText("water").assertDoesNotExist()
        composeRule.onNodeWithText("W", substring = false).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("water").assertIsDisplayed()
    }

    @Test
    fun letterBar_tap_landsOnTappedLetterSection_notOneAbove() {
        // E2e defect: Modifier.clickable silently expands each letter's touch
        // region to the 48dp minimum touch target, which spans the two cells
        // below it, so a tap on a letter fired the letter ABOVE and the jump
        // landed one section early. A real touch must land on the tapped
        // letter's own section.
        val bookId = runBlocking {
            db.bookDao().insert(Book(name = "字母跳转词书", isPreset = false))
        }
        for (i in 1..20) seedOneWord(bookId, "a%02d".format(i), "n.", "甲词")
        for (i in 1..20) seedOneWord(bookId, "b%02d".format(i), "n.", "乙词")
        setContentForWithProductionTouchTargets(bookId)

        // 'b01' sits far below the fold: not composed before the jump.
        composeRule.onNodeWithText("b01", substring = false).assertDoesNotExist()
        composeRule.onNodeWithText("B", substring = false)
            .performTouchInput { click() }

        // Landing on B's section: b01 at the top of the viewport, and the
        // second a-word (still on screen when the jump lands one section high)
        // scrolled off above.
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(
                androidx.compose.ui.test.hasTextExactly("b01")
            ).fetchSemanticsNodes().size == 1
        }
        composeRule.onNodeWithText("b01", substring = false).assertIsDisplayed()
        composeRule.onNodeWithText("a02", substring = false).assertDoesNotExist()
    }

    @Test
    fun letterBar_hiddenInShuffleMode_visibleInAlphabetical() {
        setContentFor(customBookId)
        // No deal published this session: the list falls back to alphabetical,
        // so sections are meaningful and the bar shows.
        composeRule.onNodeWithText("A", substring = false).assertIsDisplayed()

        val appleId = runBlocking { db.wordDao().getByText("apple")!!.wordId }
        runBlocking {
            deckSequence.publish(customBookId, listOf(appleId), DeckOrdering.SHUFFLED)
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(
                androidx.compose.ui.test.hasText("A", substring = false)
            ).fetchSemanticsNodes().isEmpty()
        }

        runBlocking {
            deckSequence.publish(customBookId, listOf(appleId), DeckOrdering.ALPHABETICAL)
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(
                androidx.compose.ui.test.hasText("A", substring = false)
            ).fetchSemanticsNodes().size == 1
        }
    }

    @Test
    fun letterBar_overFilteredResults_lettersWithoutMatchesAreInert_emptyResultsHideBar() {
        seedOneWord(customBookId, "banana", "n.", "香蕉")
        seedOneWord(customBookId, "cherry", "n.", "樱桃")
        setContentFor(customBookId)

        // Search keeps the bar over the filtered list: B stays anchored, C has
        // no match left and neither jumps nor disappears.
        composeRule.onNodeWithText("搜索单词").performTextInput("an")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("B", substring = false).assertIsDisplayed()
            .assertHasClickAction()
        composeRule.onNodeWithText("C", substring = false).assertIsDisplayed()
            .assertHasNoClickAction()

        // No results at all: nothing to navigate, the bar goes away.
        composeRule.onNodeWithText("an").performTextReplacement("zzz")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("没有匹配的单词").assertIsDisplayed()
        composeRule.onNodeWithText("A", substring = false).assertDoesNotExist()
    }

    // --- Variant A rows: two-line anatomy, phonetics on line 1 ---

    @Test
    fun wordRow_twoLines_allSensesStackAsBlocks() {
        runBlocking {
            val appleId = db.wordDao().getByText("apple")!!.wordId
            db.wordDao().insertSense(Sense(wordId = appleId, pos = "v.", meaning = "囤积"))
        }
        setContentFor(customBookId)

        // Every sense renders in the list, each starting with its own pos label;
        // the meaning sits in the column after its label (hanging indent).
        composeRule.onNodeWithText("n.").assertIsDisplayed()
        composeRule.onNodeWithText("苹果").assertIsDisplayed()
        composeRule.onNodeWithText("v.").assertIsDisplayed()
        composeRule.onNodeWithText("囤积").assertIsDisplayed()

        val wordY = composeRule.onNodeWithText("apple", substring = false)
            .fetchSemanticsNode().positionInRoot.y
        val firstBlockY = composeRule.onNodeWithText("n.", substring = false)
            .fetchSemanticsNode().positionInRoot.y
        val firstMeaningX = composeRule.onNodeWithText("苹果")
            .fetchSemanticsNode().positionInRoot.x
        val firstMeaningY = composeRule.onNodeWithText("苹果")
            .fetchSemanticsNode().positionInRoot.y
        val secondBlockY = composeRule.onNodeWithText("v.", substring = false)
            .fetchSemanticsNode().positionInRoot.y
        val firstPosX = composeRule.onNodeWithText("n.", substring = false)
            .fetchSemanticsNode().positionInRoot.x

        // Sense blocks sit below the word line and stack downward.
        assertThat(firstBlockY).isGreaterThan(wordY)
        assertThat(secondBlockY).isGreaterThan(firstMeaningY)
        // The meaning column starts after the pos label, not at the row edge.
        assertThat(firstMeaningX).isGreaterThan(firstPosX)
        Unit
    }

    private suspend fun seedAppleDictionaryPhonetics() {
        db.dictionaryDao().insertAll(
            listOf(
                com.github.chsiching.worddrill.data.local.entity.DictionaryEntry(
                    word = "apple", phonetic = "/uk/", phoneticUs = "/us/",
                    pos = "n.", meaning = "苹果",
                ),
            )
        )
    }

    @Test
    fun wordRow_phonetic_sharesWordLine_resolvesUSPreference() {
        runBlocking { seedAppleDictionaryPhonetics() }
        setContentFor(customBookId, phoneticPreference = PhoneticPreference.US)
        composeRule.onNodeWithText("/us/", substring = false).assertIsDisplayed()
        composeRule.onNodeWithText("/uk/", substring = false).assertDoesNotExist()

        // Same line: the smaller phonetic sits inside the word's line box
        // (baseline-shared, not stacked below it).
        val wordNode = composeRule.onNodeWithText("apple", substring = false).fetchSemanticsNode()
        val phoneticY = composeRule.onNodeWithText("/us/", substring = false)
            .fetchSemanticsNode().positionInRoot.y
        assertThat(phoneticY).isAtLeast(wordNode.positionInRoot.y)
        assertThat(phoneticY).isAtMost(wordNode.positionInRoot.y + wordNode.size.height)
        Unit
    }

    @Test
    fun wordRow_phonetic_resolvesUKPreference() {
        runBlocking { seedAppleDictionaryPhonetics() }
        setContentFor(customBookId, phoneticPreference = PhoneticPreference.UK)
        composeRule.onNodeWithText("/uk/", substring = false).assertIsDisplayed()
        composeRule.onNodeWithText("/us/", substring = false).assertDoesNotExist()
        // One phonetic carries no label.
        composeRule.onNodeWithText("英", substring = false).assertDoesNotExist()
        composeRule.onNodeWithText("美", substring = false).assertDoesNotExist()
        Unit
    }

    @Test
    fun wordRow_phonetic_bothPreference_labelsEachVariant_onTheWordLine() {
        runBlocking { seedAppleDictionaryPhonetics() }
        setContentFor(customBookId, phoneticPreference = PhoneticPreference.BOTH)

        // UK first, each variant right after its label, all after the word on one line.
        val word = composeRule.onNodeWithText("apple", substring = false).fetchSemanticsNode()
        val ukLabel = composeRule.onNodeWithText("英", substring = false).fetchSemanticsNode()
        val uk = composeRule.onNodeWithText("/uk/", substring = false).fetchSemanticsNode()
        val usLabel = composeRule.onNodeWithText("美", substring = false).fetchSemanticsNode()
        val us = composeRule.onNodeWithText("/us/", substring = false).fetchSemanticsNode()
        assertThat(ukLabel.positionInRoot.x).isAtLeast(word.positionInRoot.x + word.size.width)
        assertThat(uk.positionInRoot.x).isGreaterThan(ukLabel.positionInRoot.x)
        assertThat(usLabel.positionInRoot.x).isGreaterThan(uk.positionInRoot.x)
        assertThat(us.positionInRoot.x).isGreaterThan(usLabel.positionInRoot.x)
        assertThat(ukLabel.positionInRoot.y).isAtMost(word.positionInRoot.y + word.size.height)
        assertThat(us.positionInRoot.y).isAtMost(word.positionInRoot.y + word.size.height)
    }

    @Test
    fun wordRow_phonetic_bothPreference_identicalForms_showOnceWithoutLabel() {
        runBlocking {
            db.dictionaryDao().insertAll(
                listOf(
                    com.github.chsiching.worddrill.data.local.entity.DictionaryEntry(
                        word = "apple", phonetic = "/ˈæpəl/", phoneticUs = "/ˈæpəl/",
                        pos = "n.", meaning = "苹果",
                    ),
                )
            )
        }
        setContentFor(customBookId, phoneticPreference = PhoneticPreference.BOTH)
        composeRule.onNodeWithText("/ˈæpəl/", substring = false).assertIsDisplayed()
        composeRule.onNodeWithText("英", substring = false).assertDoesNotExist()
        composeRule.onNodeWithText("美", substring = false).assertDoesNotExist()
        Unit
    }

    @Test
    fun wordRow_phonetic_hideToggleOutranksPreference() {
        runBlocking { seedAppleDictionaryPhonetics() }
        setContentFor(customBookId, hidePhonetic = true, phoneticPreference = PhoneticPreference.BOTH)
        composeRule.onNodeWithText("/uk/", substring = false).assertDoesNotExist()
        composeRule.onNodeWithText("/us/", substring = false).assertDoesNotExist()
        composeRule.onNodeWithText("apple", substring = false).assertIsDisplayed()
        Unit
    }

    @Test
    fun wordRow_phonetic_resolvesForWordAddedMidSession() {
        runBlocking {
            db.dictionaryDao().insertAll(
                listOf(
                    com.github.chsiching.worddrill.data.local.entity.DictionaryEntry(
                        word = "balance", phonetic = "/ˈbæləns/", phoneticUs = "/ˈbæləns/",
                        pos = "n.", meaning = "平衡",
                    ),
                )
            )
        }
        setContentFor(customBookId)
        composeRule.onNodeWithContentDescription("新增词条").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("单词").performTextInput("balance")
        // The dictionary knows the word, so it fills 词性 and 释义 after its short debounce
        // and the form keeps the two fields read-only.
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(androidx.compose.ui.test.hasText("平衡")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("确定").performClick()

        // The phonetic map refreshes with the word set: no reopen needed.
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(
                androidx.compose.ui.test.hasText("/ˈbæləns/", substring = false)
            ).fetchSemanticsNodes().size == 1
        }
    }
}
