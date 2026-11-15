import unittest

JAVA_PATH = "android/app/src/main/java/com/descargador/videos/MainActivity.java"


def read(path):
    with open(path, "r", encoding="utf-8") as f:
        return f.read()


class TestTask16NetworkCapture(unittest.TestCase):
    """La captura pasiva solo debe bajar videos tras pulsar Procesar.

    Antes cualquier imagen del CDN (avatares, sprites, posters) se descargaba
    con solo abrir un perfil en el WebView.
    """

    def intercept_block(self):
        java = read(JAVA_PATH)
        return java[
            java.index("shouldInterceptRequest"):
            java.index("setDownloadListener")
        ]

    def test_capture_requires_user_initiated_processing(self):
        block = self.intercept_block()
        condition = block[:block.index("startDownload")]
        self.assertIn("networkCaptureEnabled", condition,
                      "La captura de red debe activarse solo al pulsar Procesar")

    def test_capture_is_initialised_disabled(self):
        java = read(JAVA_PATH)
        self.assertIn("private boolean networkCaptureEnabled = false;", java,
                      "La captura pasiva no puede arrancar encendida")

    def test_processing_enables_capture(self):
        java = read(JAVA_PATH)
        button = java[java.index("btnProcesar.setOnClickListener"):]
        self.assertIn("networkCaptureEnabled = true", button,
                      "Pulsar Procesar debe habilitar la captura de red")

    def test_interceptor_only_captures_video_files(self):
        block = self.intercept_block()
        condition = block[:block.index("startDownload")]
        self.assertIn("isVideoUrl(url)", condition,
                      "La captura pasiva debe limitarse a videos")
        self.assertNotIn("isMediaUrl(url)", condition,
                         "No debe capturar imagenes sueltas del CDN")

    def test_capture_stops_after_starting_a_download(self):
        java = read(JAVA_PATH)
        start = java.index("private void startDownload")
        method = java[start:java.index("private String buildFileName", start)]
        self.assertIn("networkCaptureEnabled = false", method,
                      "La captura pasiva debe bajar como maximo un video")
        self.assertIn("awaitingEmbedCapture = false", method,
                      "El DOM no debe volver a bajar el mismo video")

    def test_video_helper_excludes_images(self):
        java = read(JAVA_PATH)
        start = java.index("private boolean isVideoUrl")
        method = java[start:java.index("}", start)]
        self.assertIn(".mp4", method)
        for image in (".jpg", ".jpeg", ".png", ".webp"):
            self.assertNotIn(image, method,
                             "isVideoUrl no debe aceptar imagenes: " + image)


if __name__ == "__main__":
    unittest.main()
