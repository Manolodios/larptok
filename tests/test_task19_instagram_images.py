import unittest

MAIN_PY = "android/app/src/main/python/main.py"

SINGLE_IMAGE_HTML = '''
<html><body>
<meta property="og:image" content="https://scontent.cdninstagram.com/v/one.jpg">
<img class="EmbeddedMedia" src="https://scontent.cdninstagram.com/v/one.jpg?nc=cat">
</body></html>
'''

BLOCKED_VIDEO_HTML = '''
<html><body>
<meta property="og:image" content="https://scontent.cdninstagram.com/v/poster.jpg">
<script>var data = {"is_video":true};</script>
</body></html>
'''

SIDECAR_HTML = '''
<script>
window.__additionalData = {"data":
{"shortcode_media":{"__typename":"GraphSidecar",
"display_url":"https://scontent.cdninstagram.com/v/cover.jpg",
"edge_sidecar_to_children":{"edges":[
{"node":{"id":"1","is_video":false,"display_url":"https://scontent.cdninstagram.com/v/first.jpg?ig=1\\u00253D"}},
{"node":{"id":"2","is_video":false,"display_url":"https://scontent.cdninstagram.com/v/first.jpg?ig=1\\u00253D"}},
{"node":{"id":"3","is_video":false,"display_url":"https://scontent.cdninstagram.com/v/second.jpg"}},
{"node":{"id":"4","is_video":true,"display_url":"https://scontent.cdninstagram.com/v/third.mp4"}}
]}}}}
</script>
'''

NO_MEDIA_HTML = "<html><body>sin archivo</body></html>"


class TestInstagramImageExtractor(unittest.TestCase):
    """El extractor debe devolver todas las fotos publicas de un post."""

    @classmethod
    def setUpClass(cls):
        namespace = {"__name__": "larptok_main", "__file__": MAIN_PY}
        with open(MAIN_PY, "r", encoding="utf-8") as handle:
            source = handle.read()
        exec(compile(source, MAIN_PY, "exec"), namespace)
        cls.main = namespace

    def test_extracts_one_image_from_simple_post(self):
        urls = self.main["extract_image_media_urls"](SINGLE_IMAGE_HTML)
        self.assertEqual(
            ["https://scontent.cdninstagram.com/v/one.jpg"],
            urls,
            "Una foto debe devolver una URL, devolvio: %r" % urls,
        )

    def test_extracts_all_image_urls_from_carousel(self):
        urls = self.main["extract_image_media_urls"](SIDECAR_HTML)
        self.assertEqual(
            [
                "https://scontent.cdninstagram.com/v/first.jpg?ig=1%3D",
                "https://scontent.cdninstagram.com/v/second.jpg",
            ],
            urls,
            "El carrusel debe devolver todas las fotos y descartar videos: %r" % urls,
        )

    def test_removes_duplicated_carousel_images(self):
        html = SIDECAR_HTML.replace("second.jpg", "first.jpg")
        urls = self.main["extract_image_media_urls"](html)
        self.assertEqual(
            ["https://scontent.cdninstagram.com/v/first.jpg?ig=1%3D"],
            urls,
            "No debe repetir la misma imagen: %r" % urls,
        )

    def test_does_not_return_poster_for_blocked_video(self):
        self.assertEqual(
            [],
            self.main["extract_image_media_urls"](BLOCKED_VIDEO_HTML),
            "Un video bloqueado no debe devolver la portada como imagen",
        )

    def test_returns_empty_without_media(self):
        self.assertEqual([], self.main["extract_image_media_urls"](NO_MEDIA_HTML))
        self.assertEqual([], self.main["extract_image_media_urls"](""))
        self.assertEqual([], self.main["extract_image_media_urls"](None))

    def test_get_image_media_urls_reads_public_embed(self):
        # La red es dependencia externa: solo se simula el HTML publico.
        self.main["fetch_embed_html"] = lambda url: SIDECAR_HTML
        urls = self.main["get_image_media_urls"]("https://www.instagram.com/p/ABC123/")
        self.assertEqual(
            [
                "https://scontent.cdninstagram.com/v/first.jpg?ig=1%3D",
                "https://scontent.cdninstagram.com/v/second.jpg",
            ],
            urls,
            "get_image_media_urls debe devolver las fotos del embed, devolvio: %r" % urls,
        )

    def test_get_image_media_urls_ignores_non_instagram_posts(self):
        self.assertEqual(
            [],
            self.main["get_image_media_urls"]("https://www.tiktok.com/@usuario/video/1"),
        )


if __name__ == "__main__":
    unittest.main()