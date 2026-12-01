# Glossary

Domain vocabulary for WordDrill. Keep this file free of implementation detail; it records what terms mean, not how they are stored.

- **Current book** — the book the drill tab is showing. Exactly one at a time; remembered across launches. The Library tab changes it.
- **Default book** — the first preset, non-review book in the library ordering (CET-4). Selected automatically on a fresh install; never a trap, because switching books stays one tap away.
- **Preset book**: one of the books that come with the app, the three exam books and the **review book**. Its word list and senses belong to the installed version. The user cannot rename, delete or edit it, and a **backup import** cannot replace its content.
- **Custom book**: a book the user creates and fills by adding words or by a **file import**. The user can rename, edit and delete it. A **dictionary word** in it carries the dictionary's content all the same.
- **Fresh install** — the first launch after install or data wipe: empty database, no persisted settings. The only state where default-book selection runs.
- **Cold start** — any process launch, including a fresh install. Do not use "cold start" when you mean "fresh install"; the fresh-install race (issue #30) only exists in the fresh-install state.
- **Resume position** — the word a book was last drilled at, remembered per book. Reopening a book lands on its resume position; when that word is no longer in the deck (skipped, deleted, restored away), the book opens at its first card instead.
- **Review book** — the preset book named 复习, a dynamic set of the words currently skipped in any book, deduplicated across books. Drilled like any other book; empty by default.
- **Skip**: hiding a word from one book's **deck**. The word joins the **review book**, and its other books are left alone. The review book has no skip; its action on a word is **restore**.
- **Restore**: the **review book**'s action on a word. The word leaves the review book, and the **skip** is undone in every book where the word was skipped.
- **Deck** — the cards a book currently offers: its words that are neither skipped nor deleted. The deck has a deck ordering. Skipping a word shrinks the deck, which is why positions are remembered by word, not by index.
- **Word**: one spelling, wherever it appears. A word is the same in every book and has one phonetic and one list of senses.
- **Entry**: a word's place in one book (词条). **Skip** and remove act on the entry, so a word can be skipped in one book and still drilled in another.
- **Deck ordering** — the mode governing the sequence of cards in a deck: alphabetical (case-insensitive) or shuffled. A global setting, not per-book. Shuffled order is re-randomized each time the book is opened, never persisted — this prevents memorizing a fixed shuffle pattern.
- **Swipe**: leaving a card for the next one, by hand or through **auto-advance**. A swipe is counted for the card that was left, and only when the move goes forward. Moving back to an earlier card counts nothing.
- **Swipe log**: the record of every **swipe** with its book, word and time. Today's swipe count, the total swipe count and **book progress** all come from it. A **progress reset**, a **restart** or deleting a book or word leaves it untouched.
- **Book progress**: how much of a book has been **swiped**. It is the number of the book's words swiped at least once over the size of its **deck**, and the Me tab shows it as a percentage. A **progress reset** does not change it, because it comes from the **swipe log**.
- **Lock**: a state of the drill tab that hides the navigation bar. The card, the counter and the skip or restore action stay. The lock ends when the user taps it again or leaves the drill tab, and the app does not remember it.
- **Auto-advance** — a drill-screen playback mode that advances to the next card after a chosen dwell time. Manual interaction repositions but does not stop it; leaving the drill screen or reaching the deck's end stops it.
- **Dwell time** — how long auto-advance stays on a card before advancing to the next; set in the Me tab, remembered across launches.
- **Completion card** — the virtual card after the last card of a deck, shown when the deck is finished. Displays the book name and completion count, and offers to restart the book or switch to another.
- **Completion count** — how many times a book's deck has been fully traversed to the completion card. Per book, cumulative. The Me tab and the word-list header show it as 刷过 N 遍, and the completion card names the finished pass as 第 N 遍.
- **Restart** — the completion card's 重新刷 action: reopen the current deck at its first card. Skipped words stay skipped, so the deck keeps its size and the review book is untouched; the completion count survives. Unlike the word-list page's progress reset, a restart does not un-skip the book's words.
- **Progress reset** — returning a book to its starting state: resume position set to the first card, all skipped words of that book un-skipped. Does not clear swipe logs or the completion count; those are cumulative history.
- **Backup**: a JSON file that holds every book, word, sense, **entry** and **swipe log** record of the install, plus an optional nickname. It moves data to another install. Settings and resume positions are not part of it.
- **Backup import**: replacing everything in the install with the content of a **backup**. It cannot be undone. Two things do not come from the file. **Preset books** take their word lists and senses from the installed version, and **dictionary words** in custom books take the dictionary's content again (ADR 0004).
- **File import**: building a new **custom book** from an xlsx, txt, csv or pdf table the user picks. A **dictionary word** takes the dictionary's content. Any other row needs a phonetic or a meaning, and a row with neither is left out and reported.
- **Recycle bin**: the place a deleted **custom book** or an **entry** removed from a custom book goes to. Its contents can be restored or deleted for good. **Preset books** and their entries cannot be deleted, so they never land there.
- **Self-built dictionary** — the app's built-in English-Chinese dictionary, built by crawling Youdao and packaged as app assets. Replaces ECDICT. Provides UK/US phonetics, domain-labeled senses, and clean punctuation.
- **Dictionary word**: a word the **self-built dictionary** has an entry for. It shows the dictionary's phonetic and senses in every book, whether it was added by hand, brought by a **file import** or restored by a **backup import**, and the user cannot edit its senses. A word the dictionary does not have belongs to the user, and its senses come from the user.
- **Phonetic preference** — the user's choice of which phonetic(s) to display on cards: UK, US, or both. A global setting in the Me tab.
- **Hide phonetics**: a setting that shows no phonetic on any card while it is on. It overrides the **phonetic preference**.
- **Navigation style**: the setting that chooses the bar for switching between the three tabs, a floating pill or a bar along the bottom edge.
- **Compact navigation**: a setting that hides the text labels of the navigation bar and leaves the icons.
- **Update check**: comparing the installed version with the newest release on the app's GitHub Releases page. It runs once per launch and on demand from the Me tab. When GitHub's API turns the request away because the IP address has used up its hourly quota for anonymous calls, the check reads the latest-release address instead and learns only the version number.
- **Update**: installing a newer release over the running app. The app downloads the file and the system installer asks for confirmation. Books, settings and records stay (ADR 0006).
