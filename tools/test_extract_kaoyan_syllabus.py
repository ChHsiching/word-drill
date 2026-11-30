# -*- coding: utf-8 -*-
"""
Tests for extract_kaoyan_syllabus: the printed notations of the official
2025 考研 word table become headwords by the rules the CET lists follow, and
the committed typed table has the shape the scan shows (page count, entries
per page, alphabetical order).
"""

import os
import re
import sys
import unicodedata

import pytest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from extract_kaoyan_syllabus import (  # noqa: E402
    TABLE_FILE, bare, extract, headwords, load_table, same_word,
)


class TestHeadwords:
    def test_slash_between_full_words_gives_each_word(self):
        assert headwords("a / an") == ["a", "an"]
        assert headwords("autumn / fall") == ["autumn", "fall"]
        assert headwords("chairman / chairwoman / chairperson") == [
            "chairman", "chairwoman", "chairperson"]

    def test_suffix_abbreviation_adds_nothing(self):
        assert headwords("analyse / -yze") == ["analyse"]
        assert headwords("theatre / -ter") == ["theatre"]
        assert headwords("mathematics / math(s)") == ["mathematics", "math"]

    def test_second_form_that_is_the_same_word_adds_nothing(self):
        assert headwords("Internet / internet") == ["Internet"]
        assert headwords("cafe / café") == ["cafe"]
        assert headwords("email / e-mail") == ["email"]
        assert headwords("percent / per cent") == ["percent"]

    def test_optional_letters_are_dropped(self):
        assert bare("colo(u)r") == "color"
        assert bare("instal(l)ment") == "instalment"
        assert bare("accommodation(s)") == "accommodation"
        assert bare("(a)esthetic") == "esthetic"
        assert headwords("hono(u)rable") == ["honorable"]

    def test_case_is_kept(self):
        assert headwords("TV") == ["TV"]
        assert headwords("okay / OK") == ["okay", "OK"]
        assert headwords("March") == ["March"]

    def test_overrides(self):
        assert headwords("stor(e)y") == ["storey"]
        assert headwords("resume / résumé") == ["resume", "résumé"]
        # The dictionary's headwords, which the CET lists share.
        assert headwords("naïve") == ["naive"]
        assert headwords("air conditioning") == ["air-conditioning"]
        assert headwords("ice cream") == ["ice-cream"]
        assert headwords("living room") == ["living-room"]

    def test_same_word_ignores_case_accents_hyphens_and_spaces(self):
        assert same_word("café", "cafe")
        assert same_word("e-mail", "email")
        assert same_word("Internet", "internet")
        assert not same_word("autumn", "fall")
        # Same word by this key. The override in headwords() keeps résumé.
        assert same_word("resume", "résumé")


@pytest.fixture
def entries():
    return load_table(TABLE_FILE)


def order_key(entry):
    """The first form with its optional letters printed, accents folded, and
    apostrophes and spaces left out."""
    first = re.sub(r"\(([^s][^)]*)\)", r"\1", entry.split(" / ")[0])
    first = unicodedata.normalize("NFD", first.replace("(s)", ""))
    first = "".join(c for c in first if unicodedata.category(c) != "Mn")
    return re.sub(r"[' ]", "", first).lower()


class TestTypedTable:
    def test_pages_42_to_163_without_a_gap(self, entries):
        pages = sorted({p for p, _ in entries})
        assert pages == list(range(42, 164))

    def test_entries_per_page(self, entries):
        # Full pages hold two columns of 23. The table starts in the right
        # column of page 42, page 144 wraps one entry onto a second line, and
        # page 163 is the last one.
        per_page = {}
        for p, _ in entries:
            per_page[p] = per_page.get(p, 0) + 1
        assert {p: per_page[p] for p in (42, 43, 144, 163)} == {42: 18, 43: 18, 144: 45, 163: 24}
        assert all(per_page[p] == 46 for p in range(44, 163) if p != 144)
        assert len(entries) == 5533

    def test_printed_entries_use_only_the_two_notations(self, entries):
        for _, entry in entries:
            assert re.match(r"^[\wÀ-ÿ'()/ \-]+$", entry), entry

    def test_first_forms_are_in_alphabetical_order(self, entries):
        # A mistyped word almost always lands outside the order. Two places
        # are printed out of that order in the scan itself.
        printed = [("instal(l)ment", "installation"), ("upstairs", "up-to-date")]
        breaks = [(a, b) for (_, a), (_, b) in zip(entries, entries[1:]) if order_key(a) > order_key(b)]
        assert breaks == printed

    def test_distinct_headwords(self, entries):
        words = extract(entries)
        assert len(words) == 5589
        # The scan lists these words on two lines each.
        assert words.count("fall") == 1 and words.count("check") == 1 and words.count("resume") == 1
        assert {"analyse", "color", "storey", "story", "four", "our", "naive", "résumé"} <= set(words)
        assert {"air-conditioning", "ice-cream", "living-room"} <= set(words)
        # Not in the 2025 table, though older transcriptions and the list
        # built from them carry them.
        assert not {"analyze", "colour", "comfortable", "building", "practice"} & set(words)


if __name__ == "__main__":
    sys.exit(pytest.main([__file__, "-v"]))
