# ADR 0004: Bundled books and dictionary content win over imported data

## Status

Accepted (owner ruling of 2026-11-30; the backup refresh landed on 2026-11-25, the custom-word refresh on 2026-12-01)

## Context

A backup file carries every table of the install, including the preset books and the senses of every word. The old-version walk before the v0.3.0 release restored a backup made before the dictionary rebuild, and the old exam books came back with it, with the old word lists and the old senses. The owner's ruling on 2026-11-30 was that updates are destructive, that old data is not considered, and that old data must not influence the new version.

A file import raises the same question. ADR 0003 allows one source for meanings, the dictionary, and word content is one row per spelling shared by every book, so one spelling cannot carry the dictionary's senses in one book and the user's in another.

## Decision

- A backup import replaces the user's data with the file's content and then brings two things back to the installed version. The preset books take the bundled word lists and senses. A word of a custom book that the dictionary knows takes the dictionary's entries, unless one of its senses already is a dictionary entry.
- A dictionary word carries the dictionary's phonetic and senses in every book and by every route. The add dialog shows the dictionary's content as read-only. A file import ignores the row's part-of-speech and meaning columns for that word. A backup import refreshes it.
- A word the dictionary does not know belongs to the user. Its senses come from the user and stay as the user gave them.
- The user's own data comes from the backup as it is. Custom books, skipped and removed entries, completion counts and swipe logs are restored.

## Consequences

- The import dialog says that the current data is replaced by the file's data. That holds for the user's data and not for shipped content, which is why the two refreshes run right after the restore.
- A backup made by an older version imports on any version. Its exam books and dictionary senses never come back. Only the user's data does.
- Preset books are refreshed in place. A word skipped in a preset book before the backup stays skipped after the import, and the book's completion count stays with it.
