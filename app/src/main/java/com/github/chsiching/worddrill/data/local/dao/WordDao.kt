package com.github.chsiching.worddrill.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.github.chsiching.worddrill.data.local.DeckPhoneticsLookup
import com.github.chsiching.worddrill.data.local.FoldedPhonetics
import com.github.chsiching.worddrill.data.local.WordPhonetics
import com.github.chsiching.worddrill.data.local.WordWithSenses
import com.github.chsiching.worddrill.data.local.entity.Sense
import com.github.chsiching.worddrill.data.local.entity.Word
import kotlinx.coroutines.flow.Flow

/** SQLite's per-statement bind limit is 999 on the oldest supported devices, so a folded
 *  lookup binds at most this many words at a time. */
private const val LOOKUP_CHUNK = 500

@Dao
interface WordDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(word: Word): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSense(sense: Sense): Long

    @Query("SELECT * FROM word WHERE wordId = :wordId")
    suspend fun getById(wordId: Long): Word?

    @Query("SELECT wordId FROM word WHERE text = :text LIMIT 1")
    suspend fun findIdByText(text: String): Long?

    suspend fun findOrInsertWord(text: String, phonetic: String?): Long =
        findIdByText(text)
            ?: insert(Word(text = text, phonetic = phonetic)).let { id ->
                if (id == -1L) findIdByText(text)!! else id
            }

    @Query("SELECT * FROM word WHERE text = :text LIMIT 1")
    suspend fun getByText(text: String): Word?

    /** Preset refresh path: word-table phonetic is app-managed (no user editing), so the
     *  bundled asset's value is authoritative. */
    @Query("UPDATE word SET phonetic = :phonetic WHERE wordId = :wordId")
    suspend fun updatePhonetic(wordId: Long, phonetic: String?)

    @Query("SELECT * FROM sense WHERE wordId = :wordId")
    suspend fun getSensesForWord(wordId: Long): List<Sense>

    @Transaction
    @Query(
        """
        SELECT w.* FROM word w
        INNER JOIN book_word bw ON w.wordId = bw.wordId
        WHERE bw.bookId = :bookId AND bw.skipped = 0 AND bw.deleted = 0
        ORDER BY w.text
        """
    )
    suspend fun getWordsWithSensesByBook(bookId: Long): List<WordWithSenses>

    @Transaction
    @Query(
        """
        SELECT w.* FROM word w
        INNER JOIN book_word bw ON w.wordId = bw.wordId
        WHERE bw.bookId = :bookId AND bw.skipped = 0 AND bw.deleted = 0
        ORDER BY w.text
        """
    )
    fun observeWordsWithSensesByBook(bookId: Long): Flow<List<WordWithSenses>>

    /** UK/US phonetic pair per deck word (issue #58), for render-time variant choice. The
     *  dictionary entry is the live source, and the word row's own phonetic backs UK up for
     *  words the dictionary does not carry. Same deck filter as the card query above.
     *
     *  The entry is looked up by exact spelling, which the dictionary's word index serves. The
     *  words that miss are looked up once more with the case folded, in one pass over the
     *  dictionary per [LOOKUP_CHUNK] words, the way DictionaryDao.findByWord folds. A
     *  fold on the join itself reads the whole dictionary once per deck word on SQLite 3.50
     *  (Android 17), which plans no transient index for it. A preset book took half a minute
     *  on the owner's phone that way. A deck word spelled like a dictionary entry takes that
     *  entry alone, so polish never borrows from Polish (ADR 0008). */
    suspend fun getPhoneticsByBook(bookId: Long): List<WordPhonetics> {
        val rows = getExactPhoneticsByBook(bookId)
        val missed = rows.filterNot { it.exact }
        val folded = HashMap<String, FoldedPhonetics>()
        missed.chunked(LOOKUP_CHUNK).forEach { chunk ->
            getFoldedPhonetics(chunk.map { it.text }).forEach { folded[it.foldedWord] = it }
        }
        return rows.map { row ->
            val entry = if (row.exact) null else folded[row.text.lowercase()]
            WordPhonetics(
                wordId = row.wordId,
                phoneticUk = entry?.phonetic ?: row.phoneticUk ?: row.wordPhonetic,
                phoneticUs = entry?.phoneticUs ?: row.phoneticUs,
            )
        }
    }

    @Query(
        """
        SELECT w.wordId AS wordId, w.text AS text, w.phonetic AS wordPhonetic,
               MAX(d.phonetic) AS phoneticUk, MAX(d.phoneticUs) AS phoneticUs,
               COUNT(d.word) > 0 AS exact
        FROM word w
        INNER JOIN book_word bw ON w.wordId = bw.wordId
        LEFT JOIN dictionary d ON d.word = w.text
        WHERE bw.bookId = :bookId AND bw.skipped = 0 AND bw.deleted = 0
        GROUP BY w.wordId
        """
    )
    suspend fun getExactPhoneticsByBook(bookId: Long): List<DeckPhoneticsLookup>

    /** The entries that match [words] once the case is folded, one pair per folded
     *  spelling. The fold bypasses the word index, so this reads the dictionary once. */
    @Query(
        """
        SELECT lower(word) AS foldedWord, MAX(phonetic) AS phonetic, MAX(phoneticUs) AS phoneticUs
        FROM dictionary
        WHERE word COLLATE NOCASE IN (:words)
        GROUP BY lower(word)
        """
    )
    suspend fun getFoldedPhonetics(words: List<String>): List<FoldedPhonetics>

    @Query("UPDATE sense SET pos = :pos, meaning = :meaning WHERE senseId = :senseId")
    suspend fun updateSense(senseId: Long, pos: String, meaning: String)

    @Query("DELETE FROM sense WHERE senseId = :senseId")
    suspend fun deleteSense(senseId: Long)

    @Query("DELETE FROM sense WHERE wordId = :wordId")
    suspend fun deleteSensesForWord(wordId: Long)

    /** Every word a custom book holds. */
    @Query(
        """
        SELECT DISTINCT w.* FROM word w
        INNER JOIN book_word bw ON bw.wordId = w.wordId
        INNER JOIN book b ON b.bookId = bw.bookId
        WHERE b.isPreset = 0 AND b.deleted = 0 AND bw.deleted = 0
        """
    )
    suspend fun getWordsInCustomBooks(): List<Word>

    @Query("DELETE FROM word WHERE wordId = :wordId")
    suspend fun deleteWord(wordId: Long)

    @Query("SELECT * FROM word")
    suspend fun getAll(): List<Word>

    @Query("SELECT * FROM sense")
    suspend fun getAllSenses(): List<Sense>

    @Query("DELETE FROM sense")
    suspend fun deleteAllSenses()

    @Query("DELETE FROM word")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(words: List<Word>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllSenses(senses: List<Sense>)
}
