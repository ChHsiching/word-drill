# ADR 0008: Deck phonetics are looked up by exact spelling first, then case-folded

## Status

Accepted (2026-12-02; ships in v0.3.3)

## Context

The drill card and the word list show the UK and US phonetics of the dictionary entry for each deck word (v0.3.0). One query served them. It joined the dictionary on `word = w.text COLLATE NOCASE`.

The dictionary's index covers (word, pos) with BINARY collation, so that join cannot use it. SQLite 3.45, which Android 16 and earlier ship, builds a transient index for the join, and the query returns in milliseconds. SQLite 3.50, which Android 17 ships, builds none. It reads the whole dictionary once per deck word: 114,045 rows for each of CET-4's 4,070 words. On the owner's phone, a Redmi K90 Pro Max on Android 17 since 2026-11-17, the query took 28.8 s. The drill tab waited that long on every cold start, a word list showed zeros until the query ended, and a book switch in the Library did not reach the drill. The released 0.3.1 and 0.3.2 behave the same on that phone.

## Decision

- `WordDao.getPhoneticsByBook` runs in two steps. It first joins every deck word to the entry spelled exactly like it, which the (word, pos) index serves. It then looks up the words that found no such entry once more with the case folded, in one pass over the dictionary per 500 words. 500 stays under SQLite's bind limit of 999, the lowest the app supports.
- An entry spelled like the word outranks one that differs only in case. polish takes /ˈpɒlɪʃ/ and never /ˈpəʊlɪʃ/ from Polish.
- The dictionary schema stays as it is. A NOCASE index or a folded column needs a migration of the 114,045-row table on every install and a new dictionary version. The two-step lookup measured 8 ms for the exact join and 11 ms for the folded pass on the owner's database under SQLite 3.50.6.
- A word the dictionary has no entry for keeps the phonetic of its word row as the UK value, as before.

## Consequences

- Two preset deck words change phonetics, and both changes correct a wrong value. am reads /æm; əm/ instead of the phonetic of AM. polish reads /ˈpɒlɪʃ/ instead of the phonetic of Polish.
- A deck costs one indexed join plus one dictionary scan per 500 words that missed the exact match. Every word of the three preset books has an entry spelled exactly like it, so a preset book costs the join alone. A custom book with words such as april, which the dictionary spells April, adds one scan.
- The regression test runs the lookup with `PRAGMA automatic_index = OFF`, which reproduces the Android 17 plan on any device. The old query took 1,687 ms there for 2,000 deck words against a 40,000-row dictionary. The test allows 1,000 ms.
- SQLite's plan for a join on an expression can change between versions. No query may depend on a transient index for its speed.
