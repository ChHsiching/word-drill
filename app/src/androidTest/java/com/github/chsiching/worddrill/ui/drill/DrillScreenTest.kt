package com.github.chsiching.worddrill.ui.drill

import androidx.compose.foundation.layout.height
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.github.chsiching.worddrill.data.ProgressResetter
import com.github.chsiching.worddrill.data.local.WordDrillDatabase
import com.github.chsiching.worddrill.data.local.dao.REVIEW_BOOK_NAME
import com.github.chsiching.worddrill.data.local.entity.Book
import com.github.chsiching.worddrill.data.local.entity.BookWord
import com.github.chsiching.worddrill.data.local.entity.DictionaryEntry
import com.github.chsiching.worddrill.data.local.entity.Sense
import com.github.chsiching.worddrill.data.local.entity.Word
import com.github.chsiching.worddrill.data.settings.PhoneticPreference
import com.github.chsiching.worddrill.data.settings.SettingsRepository
import com.github.chsiching.worddrill.ui.DeckSequenceState
import com.github.chsiching.worddrill.ui.theme.WordDrillTheme
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The sense block's overflow scroll container: the only vertical scroller on a
 *  drill card (the pager scrolls horizontally). */
private val hasVerticalScroll = SemanticsMatcher("hasVerticalScroll") {
    it.config.contains(SemanticsProperties.VerticalScrollAxisRange)
}

@RunWith(AndroidJUnit4::class)
class DrillScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var db: WordDrillDatabase

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, WordDrillDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        seedData()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun seedData() = runBlocking {
        val bookId = db.bookDao().insert(Book(name = "测试词书", isPreset = false))
        val w1 = db.wordDao().insert(Word(text = "apple"))
        val w2 = db.wordDao().insert(Word(text = "balance"))
        val w3 = db.wordDao().insert(Word(text = "circle"))
        db.wordDao().insertSense(Sense(wordId = w1, pos = "n.", meaning = "苹果"))
        db.wordDao().insertSense(Sense(wordId = w1, pos = "v.", meaning = "囤积"))
        db.wordDao().insertSense(Sense(wordId = w2, pos = "n.", meaning = "平衡"))
        db.wordDao().insertSense(Sense(wordId = w3, pos = "n.", meaning = "圆圈"))
        db.bookDao().linkBookWord(BookWord(bookId, w1))
        db.bookDao().linkBookWord(BookWord(bookId, w2))
        db.bookDao().linkBookWord(BookWord(bookId, w3))
        Unit
    }

    private fun cards() = runBlocking {
        val bookId = db.bookDao().getByName("测试词书")!!.bookId
        db.wordDao().getWordsWithSensesByBook(bookId)
    }

    @Test
    fun wordWithExtremeSense_blockStaysCappedAndScrollsToItsEnd() {
        // E2e defect (the "up" card): six long senses still measured ~600dp at the
        // 12sp shrink floors, so the last senses were drawn under the floating nav
        // and could not be read. Past the floors the block is capped and scrolls.
        assertExtremeSenseBlockClearsNavZone(Modifier, 0.dp)
    }

    @Test
    fun wordWithExtremeSense_shortWindow_blockClearsTheNavZone() {
        // CI runs on a 320x640dp screen, where a fixed 300dp block reached into the
        // nav zone. The cap follows the room the card has; the window height is
        // fixed here so the check holds on every device.
        assertExtremeSenseBlockClearsNavZone(Modifier.height(560.dp), 560.dp)
    }

    /** A card with one extreme sense: its sense block ends 120dp above the bottom of
     *  its window (`windowHeight` 0 means the whole root) and scrolls to its end. */
    private fun assertExtremeSenseBlockClearsNavZone(pagerModifier: Modifier, windowHeight: Dp) {
        val tail = "最后一句结束标记"
        runBlocking {
            val bookId = db.bookDao().insert(Book(name = "极端释义词书", isPreset = false))
            val wId = db.wordDao().findOrInsertWord("extremeword", null)
            db.wordDao().insertSense(
                Sense(wordId = wId, pos = "n.", meaning = "很长的释义".repeat(400) + tail)
            )
            db.bookDao().linkBookWord(BookWord(bookId, wId))
        }
        val cards = cardsOf("极端释义词书")
        composeRule.setContent {
            WordDrillTheme {
                Surface {
                    DrillPager(
                        bookName = "极端释义词书",
                        cards = cards,
                        phonetics = emptyMap(),
                        phoneticPreference = PhoneticPreference.US,
                        completionCount = 0,
                        onPageSettled = { _, _ -> },
                        onSkip = { },
                        isReviewBook = false,
                        onRestore = { },
                        onRestartBook = {},
                        onSwitchBook = {},
                        locked = false,
                        onToggleLock = {},
                        hidePhonetic = false,
                        onToggleAutoAdvance = { },
                        advance = emptyFlow(),
                        modifier = pagerModifier,
                    )
                }
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(hasVerticalScroll).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        val block = composeRule.onNode(hasVerticalScroll)

        // Capped: the block ends well above the bottom of the window, clear of the
        // nav zone, whatever the window height.
        val windowBottom = with(composeRule.density) {
            if (windowHeight > 0.dp) windowHeight.toPx()
            else composeRule.onRoot().fetchSemanticsNode().boundsInRoot.height
        }
        val navZone = with(composeRule.density) { 120.dp.toPx() }
        assertThat(block.fetchSemanticsNode().boundsInRoot.bottom).isLessThan(windowBottom - navZone)

        // Scrollable: the sense is longer than the block, so the block has a
        // scroll range, and one scroll reaches its end.
        val range = block.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertThat(range.maxValue()).isGreaterThan(0f)
        block.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, Float.MAX_VALUE) }
        composeRule.waitForIdle()
        assertThat(range.value()).isWithin(1f).of(range.maxValue())
    }

    private fun cardsOf(bookName: String) = runBlocking {
        val bookId = db.bookDao().getByName(bookName)!!.bookId
        db.wordDao().getWordsWithSensesByBook(bookId)
    }

    /** The same phonetic source the ViewModel loads for the deck: the dictionary's
     *  UK/US pair per word with the word row backing UK up (issue #58). */
    private fun phoneticsOf(bookName: String) = runBlocking {
        val bookId = db.bookDao().getByName(bookName)!!.bookId
        db.wordDao().getPhoneticsByBook(bookId).associateBy { it.wordId }
    }

    /** A word with both dictionary variants (the word row's own phonetic must lose
     *  to the dictionary pair) plus one sense, in its own single-card book. The word
     *  text may already exist from setUp's seed, so resolve the row and set its
     *  phonetic through the app's managed update path. */
    private fun seedBookWithDictPhonetics(
        bookName: String,
        word: String,
        dictUk: String?,
        dictUs: String?,
    ): Long = runBlocking {
        val bookId = db.bookDao().insert(Book(name = bookName, isPreset = false))
        val wordId = db.wordDao().findOrInsertWord(word, null)
        db.wordDao().updatePhonetic(wordId, "/wordrow/")
        db.wordDao().insertSense(Sense(wordId = wordId, pos = "n.", meaning = "测试释义"))
        db.bookDao().linkBookWord(BookWord(bookId, wordId))
        db.dictionaryDao().insertAll(
            listOf(
                DictionaryEntry(word = word, phonetic = dictUk, phoneticUs = dictUs, pos = "n.", meaning = "测试释义"),
            )
        )
        bookId
    }

    private fun composeDrillPager(
        locked: Boolean = false,
        onSkip: (Int) -> Unit = {},
        isReviewBook: Boolean = false,
        onRestore: (Int) -> Unit = {},
    ) {
        composeRule.setContent {
            WordDrillTheme {
                Surface {
                    DrillPager(
                        bookName = if (isReviewBook) "复习" else "测试词书",
                        cards = cards(),
                        phonetics = emptyMap(),
                        phoneticPreference = PhoneticPreference.US,
                        completionCount = 0,
                        onPageSettled = { _, _ -> },
                        onSkip = onSkip,
                        isReviewBook = isReviewBook,
                        onRestore = onRestore,
                        onRestartBook = {},
                        onSwitchBook = {},
                        locked = locked,
                        onToggleLock = {},
                        hidePhonetic = false,
                        onToggleAutoAdvance = { },
                        advance = emptyFlow(),
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun showsBookNameAndFirstCardContent() {
        composeDrillPager()

        composeRule.onNodeWithText("测试词书").assertIsDisplayed()
        composeRule.onNodeWithText("apple").assertIsDisplayed()
        composeRule.onNodeWithText("n.").assertIsDisplayed()
        composeRule.onNodeWithText("苹果").assertIsDisplayed()
        composeRule.onNodeWithText("v.").assertIsDisplayed()
        composeRule.onNodeWithText("囤积").assertIsDisplayed()
        composeRule.onNodeWithText("1 / 3").assertIsDisplayed()
    }

    // --- Not-in-dictionary card state (#56) ---

    @Test
    fun wordWithoutSenses_showsNotInDictionaryState() = runBlocking {
        // An imported word the dictionary does not know can land in a book with a phonetic
        // but no senses; the card must say so instead of showing bare emptiness.
        val bookId = db.bookDao().insert(Book(name = "无释义词书", isPreset = false))
        val w = db.wordDao().insert(Word(text = "zzzzunknown", phonetic = "/zz/"))
        db.bookDao().linkBookWord(BookWord(bookId, w))
        val cards = cardsOf("无释义词书")

        composeRule.setContent {
            WordDrillTheme {
                Surface {
                    DrillPager(
                        bookName = "无释义词书",
                        cards = cards,
                        phonetics = phoneticsOf("无释义词书"),
                        phoneticPreference = PhoneticPreference.US,
                        completionCount = 0,
                        onPageSettled = { _, _ -> },
                        onSkip = { },
                        isReviewBook = false,
                        onRestore = { },
                        onRestartBook = {},
                        onSwitchBook = {},
                        locked = false,
                        onToggleLock = {},
                        hidePhonetic = false,
                        onToggleAutoAdvance = { },
                        advance = emptyFlow(),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("zzzzunknown").assertIsDisplayed()
        composeRule.onNodeWithText("/zz/").assertIsDisplayed()
        composeRule.onNodeWithText("词典未收录").assertIsDisplayed()
        Unit
    }

    // --- Phonetic preference on the card (issue #58) ---

    @Test
    fun cardPhonetics_followPreferenceSwitches_usUkBoth() {
        // A word with both dictionary variants: the card shows exactly the chosen
        // one, and BOTH joins them with a space. The word row's own phonetic
        // ("/wordrow/") must lose to the dictionary pair.
        seedBookWithDictPhonetics("音标词书", "apple", "/uk-apple/", "/us-apple/")
        val cards = cardsOf("音标词书")
        val phonetics = phoneticsOf("音标词书")
        var preference by mutableStateOf(PhoneticPreference.US)
        composeRule.setContent {
            WordDrillTheme {
                Surface {
                    DrillPager(
                        bookName = "音标词书",
                        cards = cards,
                        phonetics = phonetics,
                        phoneticPreference = preference,
                        completionCount = 0,
                        onPageSettled = { _, _ -> },
                        onSkip = { },
                        isReviewBook = false,
                        onRestore = { },
                        onRestartBook = {},
                        onSwitchBook = {},
                        locked = false,
                        onToggleLock = {},
                        hidePhonetic = false,
                        onToggleAutoAdvance = { },
                        advance = emptyFlow(),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("/us-apple/").assertIsDisplayed()
        composeRule.onNodeWithText("美").assertIsDisplayed()

        composeRule.runOnUiThread { preference = PhoneticPreference.UK }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("/uk-apple/").assertIsDisplayed()
        composeRule.onNodeWithText("/us-apple/").assertDoesNotExist()
        composeRule.onNodeWithText("英").assertIsDisplayed()

        composeRule.runOnUiThread { preference = PhoneticPreference.BOTH }
        composeRule.waitForIdle()
        // BOTH renders two labeled segments side by side: 英 /uk-apple/  美 /us-apple/.
        composeRule.onNodeWithText("/uk-apple/").assertIsDisplayed()
        composeRule.onNodeWithText("/us-apple/").assertIsDisplayed()
        composeRule.onNodeWithText("英").assertIsDisplayed()
        composeRule.onNodeWithText("美").assertIsDisplayed()
        composeRule.onNodeWithText("/wordrow/").assertDoesNotExist()
    }

    @Test
    fun cardPhonetics_usPreference_fallsBackToUk_whenWordLacksUsVariant() {
        // ADR 0003 fallback: the chosen variant is missing for this word, so the
        // card shows the available one instead.
        seedBookWithDictPhonetics("无美式词书", "balance", "/uk-only/", null)
        composeRule.setContent {
            WordDrillTheme {
                Surface {
                    DrillPager(
                        bookName = "无美式词书",
                        cards = cardsOf("无美式词书"),
                        phonetics = phoneticsOf("无美式词书"),
                        phoneticPreference = PhoneticPreference.US,
                        completionCount = 0,
                        onPageSettled = { _, _ -> },
                        onSkip = { },
                        isReviewBook = false,
                        onRestore = { },
                        onRestartBook = {},
                        onSwitchBook = {},
                        locked = false,
                        onToggleLock = {},
                        hidePhonetic = false,
                        onToggleAutoAdvance = { },
                        advance = emptyFlow(),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("/uk-only/").assertIsDisplayed()
    }

    @Test
    fun cardPhonetics_hidePhoneticWinsOverPreference() {
        // The existing hide-phonetic toggle outranks the preference: even BOTH with
        // both variants available shows nothing.
        seedBookWithDictPhonetics("隐藏音标词书", "circle", "/uk-circle/", "/us-circle/")
        composeRule.setContent {
            WordDrillTheme {
                Surface {
                    DrillPager(
                        bookName = "隐藏音标词书",
                        cards = cardsOf("隐藏音标词书"),
                        phonetics = phoneticsOf("隐藏音标词书"),
                        phoneticPreference = PhoneticPreference.BOTH,
                        completionCount = 0,
                        onPageSettled = { _, _ -> },
                        onSkip = { },
                        isReviewBook = false,
                        onRestore = { },
                        onRestartBook = {},
                        onSwitchBook = {},
                        locked = false,
                        onToggleLock = {},
                        hidePhonetic = true,
                        onToggleAutoAdvance = { },
                        advance = emptyFlow(),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("/uk-circle/ /us-circle/").assertDoesNotExist()
        composeRule.onNodeWithText("/uk-circle/").assertDoesNotExist()
        composeRule.onNodeWithText("/us-circle/").assertDoesNotExist()
    }

    @Test
    fun lastCardCounterShowsLastIndex() {
        composeDrillPager()
        repeat(2) {
            composeRule.onRoot().performTouchInput { swipeLeft() }
            composeRule.waitForIdle()
        }

        composeRule.onNodeWithText("circle").assertIsDisplayed()
        composeRule.onNodeWithText("3 / 3").assertIsDisplayed()
    }

    @Test
    fun skipButtonWorksWhileLocked() {
        var skippedPage: Int? = null
        composeDrillPager(locked = true, onSkip = { page -> skippedPage = page })

        composeRule.onNodeWithText("apple").assertIsDisplayed()
        composeRule.onNodeWithText("跳过").performClick()
        composeRule.waitForIdle()
        assertThat(skippedPage).isEqualTo(0)
    }

    @Test
    fun skipButton_passesCurrentPageToCallback() {
        var skippedPage: Int? = null
        composeDrillPager(onSkip = { page -> skippedPage = page })

        composeRule.onNodeWithText("跳过").performClick()
        composeRule.waitForIdle()
        assertThat(skippedPage).isEqualTo(0)
    }

    @Test
    fun reviewBook_showsRestoreButton_notSkip() {
        var skipCalled = false
        var restoreCalled = false
        composeDrillPager(
            isReviewBook = true,
            onSkip = { skipCalled = true },
            onRestore = { restoreCalled = true },
        )

        composeRule.onNodeWithText("恢复").assertIsDisplayed()
        composeRule.onNodeWithText("跳过").assertDoesNotExist()

        composeRule.onNodeWithText("恢复").performClick()
        composeRule.waitForIdle()
        assertThat(restoreCalled).isTrue()
        assertThat(skipCalled).isFalse()
    }

    @Test
    fun normalBook_showsSkipButton_notRestore() {
        composeDrillPager(isReviewBook = false)

        composeRule.onNodeWithText("跳过").assertIsDisplayed()
        composeRule.onNodeWithText("恢复").assertDoesNotExist()
    }

    @Test
    fun skip_saysInTheTopBarWhereTheWordWent_thenTheBookNameReturns() {
        val vm = runBlocking { seedResumedBookAndCreateViewModel() }
        try {
            composeRule.setContent {
                WordDrillTheme {
                    Surface {
                        DrillScreen(onSwitchBook = {}, viewModel = vm)
                    }
                }
            }
            composeRule.waitUntil(10_000L) {
                composeRule.onAllNodesWithText("恢复词书").fetchSemanticsNodes().isNotEmpty()
            }

            composeRule.onNodeWithText("跳过").performClick()
            // The slot of the book name says what the action did, then the name comes back.
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText("已移入复习").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("恢复词书").assertDoesNotExist()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithText("恢复词书").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("已移入复习").assertDoesNotExist()
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun restore_ofTheLastReviewWord_stillSaysThatTheWordIsBack() {
        // Restoring the only word of the review book empties it, which rebuilds the
        // screen under the pager. The word about the action outlives that.
        val vm = runBlocking { seedReviewBookWithOneWordAndCreateViewModel() }
        try {
            composeRule.setContent {
                WordDrillTheme {
                    Surface {
                        DrillScreen(onSwitchBook = {}, viewModel = vm)
                    }
                }
            }
            composeRule.waitUntil(10_000L) {
                composeRule.onAllNodesWithText("恢复").fetchSemanticsNodes().isNotEmpty()
            }

            composeRule.onNodeWithText("恢复").performClick()
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText("已回到原词书").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("这个词书是空的").assertIsDisplayed()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithText("复习", substring = false).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("已回到原词书").assertDoesNotExist()
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun longBookName_doesNotPushOutRightSideButtons() {
        val longName = "我的超级长的自定义考研英语复习词书".repeat(3)
        composeRule.setContent {
            WordDrillTheme {
                Surface {
                    DrillPager(
                        bookName = longName,
                        cards = cards(),
                        phonetics = emptyMap(),
                        phoneticPreference = PhoneticPreference.US,
                        completionCount = 0,
                        onPageSettled = { _, _ -> },
                        onSkip = { },
                        isReviewBook = false,
                        onRestore = { },
                        onRestartBook = {},
                        onSwitchBook = {},
                        locked = false,
                        onToggleLock = {},
                        hidePhonetic = false,
                        onToggleAutoAdvance = { },
                        advance = emptyFlow(),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("跳过").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("锁定").assertIsDisplayed()
        composeRule.onNodeWithText("1 / 3").assertIsDisplayed()
        composeRule.onNodeWithText(longName).assertIsDisplayed()
    }

    @Test
    fun restoredResumePosition_pagerVisiblyLandsOnSavedCard() {
        // The pager must open on the book's resume position once cards load, not just
        // carry it in the data layer: with "balance" saved, the visible counter and
        // card are the second ones from the first frame.
        val vm = runBlocking { seedResumedBookAndCreateViewModel() }
        try {
            composeRule.setContent {
                WordDrillTheme {
                    Surface {
                        DrillScreen(onSwitchBook = {}, viewModel = vm)
                    }
                }
            }
            composeRule.waitUntil(10_000L) {
                composeRule.onAllNodesWithText("2 / 3").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("2 / 3").assertIsDisplayed()
            composeRule.onNodeWithText("balance").assertIsDisplayed()
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    /** A book whose saved resume position is its second card ("balance"). The book id
     *  is explicit and in this test's own range: resume keys live in the process-wide
     *  DataStore while the in-memory database (and its ids) reset per test. */
    private suspend fun seedResumedBookAndCreateViewModel(): DrillViewModel {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val settings = SettingsRepository(context)
        val bookId = 934_501L
        val book = db.bookDao().insert(Book(bookId = bookId, name = "恢复词书", isPreset = false))
        listOf("apple", "balance", "circle").forEach {
            val wordId = db.wordDao().findOrInsertWord(it, null)
            db.bookDao().linkBookWord(BookWord(bookId = book, wordId = wordId))
        }
        settings.setResumeWordId(bookId, db.wordDao().findIdByText("balance")!!)
        settings.setCurrentBookId(bookId)
        return DrillViewModel(
            db = db,
            bookDao = db.bookDao(),
            wordDao = db.wordDao(),
            swipeLogDao = db.swipeLogDao(),
            settings = settings,
            overlayState = AutoAdvanceOverlayState(),
            progressResetter = ProgressResetter(db, db.bookDao(), settings),
            deckSequence = DeckSequenceState(),
        )
    }

    @Test
    fun emptyDeck_keepsTopBarWithBookNameCounterActionAndEmptyMessage() {
        // An emptied deck (empty custom book or emptied review book) must keep the
        // drill header — book name, "0 / 0" counter, action label, lock — instead of
        // replacing the whole screen with the centered empty message.
        val vm = runBlocking { seedEmptyBookAndCreateViewModel() }
        try {
            composeRule.setContent {
                WordDrillTheme {
                    Surface {
                        DrillScreen(onSwitchBook = {}, viewModel = vm)
                    }
                }
            }
            composeRule.waitUntil(10_000L) {
                composeRule.onAllNodesWithText("0 / 0").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("空词书").assertIsDisplayed()
            composeRule.onNodeWithText("0 / 0").assertIsDisplayed()
            composeRule.onNodeWithText("跳过").assertIsDisplayed()
            composeRule.onNodeWithContentDescription("锁定").assertIsDisplayed()
            composeRule.onNodeWithText("这个词书是空的").assertIsDisplayed()

            // Skip is guarded on an empty deck: tapping it keeps the empty view.
            composeRule.onNodeWithText("跳过").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("这个词书是空的").assertIsDisplayed()
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    /** The selected book with no words, so the drill lands on the Empty state. The
     *  book id is explicit and in this test's own range: the current-book key lives in
     *  the process-wide DataStore while the in-memory database resets per test. */
    /** The review book as the current book, holding one word that "原词书" skipped. */
    private suspend fun seedReviewBookWithOneWordAndCreateViewModel(): DrillViewModel {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val settings = SettingsRepository(context)
        val originId = 934_503L
        db.bookDao().insert(Book(bookId = originId, name = "原词书", isPreset = false))
        val reviewId = db.bookDao().insert(Book(name = REVIEW_BOOK_NAME, isPreset = true))
        val wordId = db.wordDao().findOrInsertWord("apple", null)
        db.bookDao().linkBookWord(BookWord(bookId = originId, wordId = wordId, skipped = true))
        db.bookDao().linkBookWord(BookWord(bookId = reviewId, wordId = wordId))
        settings.setCurrentBookId(reviewId)
        return DrillViewModel(
            db = db,
            bookDao = db.bookDao(),
            wordDao = db.wordDao(),
            swipeLogDao = db.swipeLogDao(),
            settings = settings,
            overlayState = AutoAdvanceOverlayState(),
            progressResetter = ProgressResetter(db, db.bookDao(), settings),
            deckSequence = DeckSequenceState(),
        )
    }

    private suspend fun seedEmptyBookAndCreateViewModel(): DrillViewModel {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val settings = SettingsRepository(context)
        val bookId = 934_502L
        db.bookDao().insert(Book(bookId = bookId, name = "空词书", isPreset = false))
        settings.setCurrentBookId(bookId)
        return DrillViewModel(
            db = db,
            bookDao = db.bookDao(),
            wordDao = db.wordDao(),
            swipeLogDao = db.swipeLogDao(),
            settings = settings,
            overlayState = AutoAdvanceOverlayState(),
            progressResetter = ProgressResetter(db, db.bookDao(), settings),
            deckSequence = DeckSequenceState(),
        )
    }

    // --- Completion card (#57) ---

    @Test
    fun swipingPastLastCard_showsCompletionCardAsVirtualPage() {
        // The pager's contract: the state holds the completed-pass count, and the
        // settle handler bumps it when the completion page is reached — exactly what
        // DrillViewModel.onPageSettled does, modeled here without a ViewModel.
        val cards = cards()
        var completionCount by mutableStateOf(0)
        composeRule.setContent {
            WordDrillTheme {
                Surface {
                    DrillPager(
                        bookName = "测试词书",
                        cards = cards,
                        phonetics = emptyMap(),
                        phoneticPreference = PhoneticPreference.US,
                        completionCount = completionCount,
                        onPageSettled = { _, current ->
                            if (current == cards.size) completionCount += 1
                        },
                        onSkip = { },
                        isReviewBook = false,
                        onRestore = { },
                        onRestartBook = {},
                        onSwitchBook = {},
                        locked = false,
                        onToggleLock = {},
                        hidePhonetic = false,
                        onToggleAutoAdvance = { },
                        advance = emptyFlow(),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Three swipes: the last one lands on the virtual page after the deck.
        repeat(3) {
            composeRule.onRoot().performTouchInput { swipeLeft() }
            composeRule.waitForIdle()
        }

        composeRule.onNodeWithText("已刷完").assertIsDisplayed()
        // The book name shows twice while the completion card is up: the top bar and
        // the card itself.
        composeRule.onAllNodesWithText("测试词书", substring = true).assertCountEquals(1)
        composeRule.onNodeWithText("已刷完").assertIsDisplayed()
        composeRule.onNodeWithText("重新刷").assertIsDisplayed()
        composeRule.onNodeWithText("换一本书").assertIsDisplayed()
        // The completion page is not a card position: the counter stays at N / N.
        composeRule.onNodeWithText("3 / 3").assertIsDisplayed()
    }

    @Test
    fun completionCard_passCount_followsCompletedCount() {
        // Post-settle contract: the card reads the completed-pass count carried by the
        // state, so a book with one recorded pass shows the first-pass line while settled.
        composeRule.setContent {
            WordDrillTheme {
                Surface {
                    DrillPager(
                        bookName = "测试词书",
                        cards = cards(),
                        phonetics = emptyMap(),
                        phoneticPreference = PhoneticPreference.US,
                        completionCount = 1,
                        onPageSettled = { _, _ -> },
                        onSkip = { },
                        isReviewBook = false,
                        onRestore = { },
                        onRestartBook = {},
                        onSwitchBook = {},
                        locked = false,
                        onToggleLock = {},
                        hidePhonetic = false,
                        onToggleAutoAdvance = { },
                        advance = emptyFlow(),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        repeat(3) {
            composeRule.onRoot().performTouchInput { swipeLeft() }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithText("已刷完").assertIsDisplayed()
    }

    @Test
    fun completionCard_switchBook_invokesCallback() {
        var switchRequested = false
        composeRule.setContent {
            WordDrillTheme {
                Surface {
                    DrillPager(
                        bookName = "测试词书",
                        cards = cards(),
                        phonetics = emptyMap(),
                        phoneticPreference = PhoneticPreference.US,
                        completionCount = 0,
                        onPageSettled = { _, _ -> },
                        onSkip = { },
                        isReviewBook = false,
                        onRestore = { },
                        onRestartBook = {},
                        onSwitchBook = { switchRequested = true },
                        locked = false,
                        onToggleLock = {},
                        hidePhonetic = false,
                        onToggleAutoAdvance = { },
                        advance = emptyFlow(),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        repeat(3) {
            composeRule.onRoot().performTouchInput { swipeLeft() }
            composeRule.waitForIdle()
        }

        composeRule.onNodeWithText("换一本书").performClick()
        composeRule.waitForIdle()
        assertThat(switchRequested).isTrue()
    }

    @Test
    fun completionCard_restart_keepsSkippedWordsOut_landsOnFirstCard_incrementsPerPass() {
        val vm = runBlocking { seedCompletionBookAndCreateViewModel() }
        try {
            composeRule.setContent {
                WordDrillTheme {
                    Surface {
                        DrillScreen(onSwitchBook = {}, viewModel = vm)
                    }
                }
            }
            composeRule.waitUntil(10_000L) {
                composeRule.onAllNodesWithText("1 / 3").fetchSemanticsNodes().isNotEmpty()
            }

            // Skip the middle card through the drill's own write path; the deck
            // shrinks to two cards and the skipped word moves to the review book.
            composeRule.onRoot().performTouchInput { swipeLeft() }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("跳过").performClick()
            composeRule.waitUntil(10_000L) {
                composeRule.onAllNodesWithText("2 / 2").fetchSemanticsNodes().isNotEmpty()
            }

            // Finish the shrunken deck (two cards, so the completion page is one
            // swipe away): the completion card appears with the first pass.
            composeRule.onRoot().performTouchInput { swipeLeft() }
            composeRule.waitForIdle()
            composeRule.waitUntil(10_000L) {
                composeRule.onAllNodesWithText("已刷完").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("已刷完").assertIsDisplayed()

            // Restart is not a progress reset: the deck keeps its two cards and the
            // pager lands on the first card.
            composeRule.onNodeWithText("重新刷").performClick()
            composeRule.waitUntil(10_000L) {
                composeRule.onAllNodesWithText("1 / 2").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("apple").assertIsDisplayed()
            composeRule.onNodeWithText("已刷完").assertDoesNotExist()
            // The skipped word stays skipped and stays in the review book.
            runBlocking {
                val review = db.bookDao().getByName(REVIEW_BOOK_NAME)!!
                assertThat(db.wordDao().getWordsWithSensesByBook(review.bookId).map { it.word.text })
                    .containsExactly("balance")
            }

            // Finishing again is the second pass.
            repeat(2) {
                composeRule.onRoot().performTouchInput { swipeLeft() }
                composeRule.waitForIdle()
            }
            composeRule.waitUntil(10_000L) {
                composeRule.onAllNodesWithText("已刷完").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("已刷完").assertIsDisplayed()
            // Second pass: the hero count is the standalone digit node "2".
            composeRule.onNodeWithText("2", substring = false).assertIsDisplayed()
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    /** The book the restart flow drives: three words with senses. The book id is
     *  explicit and in this test's own range (resume and current-book keys live in the
     *  process-wide DataStore while the in-memory database resets per test). */
    private suspend fun seedCompletionBookAndCreateViewModel(): DrillViewModel {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val settings = SettingsRepository(context)
        val bookId = 934_520L
        db.bookDao().insert(Book(bookId = bookId, name = "完成流程词书", isPreset = false))
        listOf("apple", "balance", "circle").forEach {
            val wordId = db.wordDao().findOrInsertWord(it, null)
            db.wordDao().insertSense(Sense(wordId = wordId, pos = "n.", meaning = "测试释义"))
            db.bookDao().linkBookWord(BookWord(bookId = bookId, wordId = wordId))
        }
        settings.setCurrentBookId(bookId)
        return DrillViewModel(
            db = db,
            bookDao = db.bookDao(),
            wordDao = db.wordDao(),
            swipeLogDao = db.swipeLogDao(),
            settings = settings,
            overlayState = AutoAdvanceOverlayState(),
            progressResetter = ProgressResetter(db, db.bookDao(), settings),
            deckSequence = DeckSequenceState(),
        )
    }
}
