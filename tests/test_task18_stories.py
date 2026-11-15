import unittest

JAVA_PATH = "android/app/src/main/java/com/descargador/videos/MainActivity.java"
STRINGS_PATH = "android/app/src/main/res/values/strings.xml"
PYTHON_PATH = "android/app/src/main/python/main.py"


def read(path):
    with open(path, "r", encoding="utf-8") as f:
        return f.read()


def load_main():
    namespace = {"__name__": "larptok_main", "__file__": PYTHON_PATH}
    with open(PYTHON_PATH, "r", encoding="utf-8") as f:
        exec(compile(f.read(), PYTHON_PATH, "exec"), namespace)
    return namespace


class TestStoriesRequireCookies(unittest.TestCase):
    """Una historia no es un post publico: sin cookies yt-dlp exige login."""

    def test_detects_story_and_highlight_urls(self):
        java = read(JAVA_PATH)
        self.assertIn("isInstagramStoriesUrl", java,
                      "Falta detectar links de historias de Instagram")
        self.assertIn("instagram\\\\.com/stories/", java,
                      "El patron debe cubrir /stories/ y /stories/highlights/")

    def test_stories_without_cookies_show_an_explicit_message(self):
        java = read(JAVA_PATH)
        button = java[java.index("btnProcesar.setOnClickListener"):]
        self.assertIn("stories_require_cookies", button,
                      "Sin cookies hay que explicar por que no se puede bajar")
        self.assertLess(button.index("stories_require_cookies"),
                        button.index("new Thread"),
                        "El aviso debe mostrarse antes de intentar yt-dlp")

    def test_message_mentions_cookies_and_settings(self):
        strings = read(STRINGS_PATH)
        start = strings.index('name="stories_require_cookies"')
        message = strings[start:strings.index("</string>", start)].lower()
        self.assertIn("cookies", message)
        self.assertIn("ajustes", message)

    def test_story_links_are_not_converted_to_post_embeds(self):
        main = load_main()
        for link in (
            "https://www.instagram.com/stories/natgeo/123456789/",
            "https://www.instagram.com/stories/highlights/17890000000000000/",
        ):
            self.assertEqual("", main["build_embed_url"](link),
                             "Una historia no tiene embed de post: %s" % link)


if __name__ == "__main__":
    unittest.main()
