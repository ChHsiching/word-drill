#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Derive the 考研 word list (tools/data/kaoyan.txt) from the word table of the
official syllabus, 《2025年全国硕士研究生招生考试英语（一）考试大纲》, 附录1.

The syllabus is a paper book and its only digital copy is an image-only scan,
so the table has no text layer to parse. It was typed entry by entry from the
page images into tools/data/kaoyan_2025_table.txt. That file holds one printed
entry per line, with a "# page N" line before each page, left column before
right column. A second reading by OCR covered every page, and the two readings
were reconciled on the page images. The scan's URL and hash are recorded in
docs/preset-books-provenance.md.

The table prints bare word forms in two notations. The rules are the ones the
CET lists follow (tools/extract_cet_syllabus.py):

- A slash between full words ("a / an", "autumn / fall", "analyse / -yze").
  The first form is a headword. Every later form that is a full word of its
  own is a headword too (owner decision 2026-11-22, "a word not collected is
  a word not learned"). A suffix abbreviation after the slash is the same word
  and adds nothing. So is a later form that differs from the first only in
  case, accents, hyphens or spaces.
- Parenthesized letters are optional ("colo(u)r", "instal(l)",
  "accommodation(s)"). They are dropped, as in the CET lists.
- Case is kept as printed ("TV", "March", "I").

OVERRIDES holds the printed entries that need a reading of their own.

Usage: python tools/extract_kaoyan_syllabus.py
Writes tools/data/kaoyan.txt, one word per line in print order.
"""

import os
import re
import sys
import unicodedata

TOOLS_DIR = os.path.dirname(os.path.abspath(__file__))
TABLE_FILE = os.path.join(TOOLS_DIR, "data", "kaoyan_2025_table.txt")
OUT_FILE = os.path.join(TOOLS_DIR, "data", "kaoyan.txt")

# Printed entry -> headwords, each with the reason its reading differs from the rules.
OVERRIDES = {
    # Dropping the optional e gives story, which has its own line on page 146.
    "stor(e)y": ["storey"],
    # résumé differs from resume only by accents, but the table lists resume on
    # its own line right before, so résumé is a word of its own here.
    "resume / résumé": ["resume", "résumé"],
    # Youdao's headwords are plain ASCII and hyphenated, and the CET lists use
    # the same three headwords. One spelling per word keeps the word pool and
    # the learner's progress on these words whole across the books.
    "naïve": ["naive"],
    "air conditioning": ["air-conditioning"],
    "ice cream": ["ice-cream"],
    "living room": ["living-room"],
}


def load_table(path):
    """[(page, entry)] in print order from the typed table."""
    pages = []
    page = None
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.rstrip("\n")
            m = re.match(r"^# page (\d+)$", line)
            if m:
                page = int(m.group(1))
            elif line.strip():
                pages.append((page, line.strip()))
    return pages


def bare(form):
    """One printed form without its optional letters."""
    return re.sub(r"\([^)]*\)", "", form).strip()


def same_word(a, b):
    """True when two forms differ only in case, accents, hyphens or spaces."""
    def key(s):
        s = unicodedata.normalize("NFD", s.lower())
        s = "".join(c for c in s if unicodedata.category(c) != "Mn")
        return re.sub(r"[\-\s]", "", s)
    return key(a) == key(b)


def headwords(entry):
    """The headwords one printed entry stands for."""
    if entry in OVERRIDES:
        return list(OVERRIDES[entry])
    forms = [f.strip() for f in entry.split(" / ")]
    words = [bare(forms[0])]
    for form in forms[1:]:
        if form.startswith("-") or same_word(form, forms[0]):
            continue
        words.append(bare(form))
    return words


def extract(entries):
    """The distinct headwords in print order. The table lists fall, check and
    resume twice; a word is one headword however many lines print it."""
    words = {}
    for _, entry in entries:
        for word in headwords(entry):
            words.setdefault(word, True)
    return list(words)


def main():
    if len(sys.argv) != 1:
        sys.exit("usage: python tools/extract_kaoyan_syllabus.py")
    entries = load_table(TABLE_FILE)
    words = extract(entries)

    with open(OUT_FILE, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(words) + "\n")
    pages = {p for p, _ in entries}
    print(f"table: {len(entries)} entries on {len(pages)} pages ({min(pages)}-{max(pages)})")
    print(f"headwords incl. slash seconds: {sum(len(headwords(e)) for _, e in entries)}")
    print(f"distinct headwords: {len(words)}")
    print(f"wrote {OUT_FILE} ({len(words)} words)")


if __name__ == "__main__":
    main()
