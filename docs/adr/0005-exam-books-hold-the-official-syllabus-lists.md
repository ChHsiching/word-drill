# ADR 0005: Exam books hold exactly the official syllabus lists

## Status

Accepted (owner decision of 2026-11-18; the 考研 source became the official table on 2026-11-29)

## Context

The first preset lists were of unclear origin and their sizes did not match the official syllabi (ADR 0001). The v0.3 spec planned the 考研 list as a community transcription checked against a second source, and until 2026-11-29 the book held a union of two such transcriptions. The owner ruled that every exam book equals its official syllabus list. A disputed word is settled by the syllabus page itself.

## Decision

- Each exam book's words are its official syllabus list. CET-4 and CET-6 come from the 2016 CET syllabus published by 教育部教育考试院, and 考研 comes from the word table of the 2025 考研英语（一）syllabus.
- One entry per spelling. The syllabi print a spelling under two rows or two headwords, and the book keeps it once, so the book's count differs slightly from the official number. The About dialog says so.
- Every spelling the syllabus prints as a full word is a word of the book, including the second spelling of a variant pair such as `check/cheque` (owner decision of 2026-11-22). Case-only repeats and suffix abbreviations are the same word and are not counted twice.
- The reference tables that follow the 考研 word table are not vocabulary and are not in the book.
- Senses and phonetics come from the dictionary (ADR 0001, ADR 0003). The syllabi print no meanings.
- `docs/preset-books-provenance.md` records how each list was produced and verified.

## Consequences

- The 考研 syllabus is sold on paper and exists as an image-only scan, so its 5,533 entries were typed by hand and read a second time. The typed table is committed under `tools/data/` because no script can read the scan.
- A new syllabus edition means a new list, a new preset version, and an in-place refresh of every install at its next launch.
- A report of a missing or extra word is checked against the page image of the syllabus, never against another list.
