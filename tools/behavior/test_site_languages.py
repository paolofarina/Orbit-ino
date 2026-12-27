"""The guide site says the same things in every language."""
import json
import re
import unittest
from pathlib import Path

DOCS = Path(__file__).resolve().parents[2] / "docs"
LANGUAGES = ["en", "es", "fr", "de", "pt"]


class SiteLanguages(unittest.TestCase):
    def setUp(self):
        self.words = {l: json.loads((DOCS / f"sito/lingue/{l}.json").read_text("utf-8"))["words"] for l in LANGUAGES}
        self.page = re.sub(r"\s+", " ", (DOCS / "index.html").read_text("utf-8"))
        self.eyes = (DOCS / "sito/occhi.js").read_text("utf-8")
        self.picker = (DOCS / "sito/lingua.js").read_text("utf-8")

    def test_every_language_has_the_same_texts(self):
        for language, words in self.words.items():
            self.assertEqual(set(words), set(self.words["en"]), language)
            self.assertFalse([k for k, v in words.items() if not v.strip()], language)

    def test_translations_keep_links_and_bold(self):
        tags = lambda text: re.findall(r"</?\w+", text)
        for language, words in self.words.items():
            for italian, text in words.items():
                self.assertEqual(tags(italian), tags(text), f"{language}: {italian}")

    # A reader looks for these names in the app, so they must be the ones it shows
    def test_menu_names_are_the_ones_in_the_app(self):
        for language, words in self.words.items():
            menu = json.loads((DOCS / f"sito/lingue/{language}.json").read_text("utf-8"))["menu"]
            app = json.loads((DOCS.parent / f"app/src/main/assets/lang/{language}.json").read_text("utf-8"))
            for name in set(re.findall(r"\{([^}]+)\}", " ".join(words.values()))):
                self.assertIn(name, menu, language)
                self.assertEqual(menu[name], app.get(name, menu[name]), language)

    def test_no_translation_is_left_behind_when_the_italian_changes(self):
        everything = self.page + self.eyes + self.picker
        for italian in self.words["en"]:
            self.assertTrue(italian in everything or italian.replace("'", "\\'") in everything, italian)

    def test_every_paragraph_of_the_page_is_translated(self):
        for tag in ["h1", "h2", "h3", "summary", "p"]:
            for text in re.findall(rf"<{tag}(?: [^>]*)?>(.*?)</{tag}>", self.page):
                if text.strip():
                    self.assertIn(text.strip(), self.words["en"])


if __name__ == "__main__":
    unittest.main()
