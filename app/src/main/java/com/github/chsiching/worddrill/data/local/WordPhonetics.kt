package com.github.chsiching.worddrill.data.local

/** Phonetic variants of one word for drill-card display (GLOSSARY.md, phonetic
 *  preference): the dictionary entry's UK/US pair, with the word row's own
 *  phonetic as the UK fallback for words the dictionary does not carry. */
data class WordPhonetics(
    val wordId: Long,
    val phoneticUk: String?,
    val phoneticUs: String?,
)

/** One deck word after the dictionary lookup by exact spelling. [phoneticUk] and
 *  [phoneticUs] are null when no entry is spelled that way; [exact] tells the two apart. */
data class DeckPhoneticsLookup(
    val wordId: Long,
    val text: String,
    val wordPhonetic: String?,
    val phoneticUk: String?,
    val phoneticUs: String?,
    val exact: Boolean,
)

/** The dictionary entries that share a spelling once the case is folded, as one pair. */
data class FoldedPhonetics(
    val foldedWord: String,
    val phonetic: String?,
    val phoneticUs: String?,
)
