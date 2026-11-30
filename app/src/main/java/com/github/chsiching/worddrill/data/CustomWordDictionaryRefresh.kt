package com.github.chsiching.worddrill.data

import androidx.room.withTransaction
import com.github.chsiching.worddrill.data.local.WordDrillDatabase
import com.github.chsiching.worddrill.data.local.dao.DictionaryDao
import com.github.chsiching.worddrill.data.local.dao.WordDao
import com.github.chsiching.worddrill.data.local.entity.Sense
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runs after a backup is restored. A word of a custom book that the dictionary knows shows
 * the dictionary's entries, unless one of its senses already is a dictionary entry: a
 * backup from an earlier version carried the old dictionary's text for such words, and
 * that text must not come back with the user's own data. A word the dictionary does not
 * know is the user's and stays as restored. Preset books take the bundled lists through
 * [PresetImportOrchestrator.refreshPresets].
 */
@Singleton
class CustomWordDictionaryRefresh @Inject constructor(
    private val db: WordDrillDatabase,
    private val wordDao: WordDao,
    private val dictionaryDao: DictionaryDao,
) {
    suspend fun refresh() {
        db.withTransaction {
            for (word in wordDao.getWordsInCustomBooks()) {
                val entries = dictionaryDao.findByWord(word.text.lowercase())
                if (entries.isEmpty()) continue
                val senses = wordDao.getSensesForWord(word.wordId)
                if (senses.any { sense -> entries.any { it.pos == sense.pos && it.meaning == sense.meaning } }) {
                    continue
                }
                wordDao.deleteSensesForWord(word.wordId)
                entries.forEach {
                    wordDao.insertSense(Sense(wordId = word.wordId, pos = it.pos, meaning = it.meaning))
                }
            }
        }
    }
}
