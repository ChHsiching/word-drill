package com.github.chsiching.worddrill.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.chsiching.worddrill.data.local.WordDrillDatabase
import com.github.chsiching.worddrill.data.local.entity.Book
import com.github.chsiching.worddrill.data.local.entity.BookWord
import com.github.chsiching.worddrill.data.local.entity.DictionaryEntry
import com.github.chsiching.worddrill.data.local.entity.Sense
import com.github.chsiching.worddrill.data.local.entity.Word
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CustomWordDictionaryRefreshTest {

    private lateinit var db: WordDrillDatabase
    private lateinit var refresh: CustomWordDictionaryRefresh

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, WordDrillDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        refresh = CustomWordDictionaryRefresh(db, db.wordDao(), db.dictionaryDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun customWordTheDictionaryKnows_takesTheDictionaryEntries() = runBlocking {
        dictionary("building", "n." to "建筑物；房子", "v." to "build的现在分词")
        val custom = book(isPreset = false)
        // What an earlier version wrote: the old dictionary's text.
        val building = word("building", "n." to "建筑物, 建筑")
        link(custom, building)

        refresh.refresh()

        assertThat(senses(building)).containsExactly("n." to "建筑物；房子", "v." to "build的现在分词")
        Unit
    }

    @Test
    fun customWordAlreadyCarryingADictionaryEntry_staysAsRestored() = runBlocking {
        dictionary("building", "n." to "建筑物；房子", "v." to "build的现在分词")
        val custom = book(isPreset = false)
        // How this version adds a word: the first dictionary entry alone.
        val building = word("building", "n." to "建筑物；房子")
        link(custom, building)

        refresh.refresh()

        assertThat(senses(building)).containsExactly("n." to "建筑物；房子")
        Unit
    }

    @Test
    fun customWordTheDictionaryDoesNotKnow_staysAsRestored() = runBlocking {
        val custom = book(isPreset = false)
        val own = word("foobar", "n." to "我自己的释义", "v." to "自己写的第二个")
        link(custom, own)

        refresh.refresh()

        assertThat(senses(own)).containsExactly("n." to "我自己的释义", "v." to "自己写的第二个")
        Unit
    }

    @Test
    fun wordOfAPresetBookOnly_isLeftToThePresetRefresh() = runBlocking {
        dictionary("core", "n." to "核心")
        val preset = book(isPreset = true)
        val core = word("core", "n." to "旧词典的释义")
        link(preset, core)

        refresh.refresh()

        assertThat(senses(core)).containsExactly("n." to "旧词典的释义")
        Unit
    }

    private suspend fun dictionary(word: String, vararg entries: Pair<String, String>) {
        db.dictionaryDao().insertAll(entries.map { DictionaryEntry(word = word, pos = it.first, meaning = it.second) })
    }

    private suspend fun book(isPreset: Boolean): Long =
        db.bookDao().insert(Book(name = if (isPreset) "预置词书" else "自建词书", isPreset = isPreset))

    private suspend fun word(text: String, vararg entries: Pair<String, String>): Long {
        val wordId = db.wordDao().insert(Word(text = text, phonetic = null))
        entries.forEach { db.wordDao().insertSense(Sense(wordId = wordId, pos = it.first, meaning = it.second)) }
        return wordId
    }

    private suspend fun link(bookId: Long, wordId: Long) {
        db.bookDao().linkBookWord(BookWord(bookId = bookId, wordId = wordId))
    }

    private suspend fun senses(wordId: Long): List<Pair<String, String>> =
        db.wordDao().getSensesForWord(wordId).map { it.pos to it.meaning }
}
