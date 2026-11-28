import unittest

ACTIVITY = "android/app/src/main/java/com/descargador/videos/MainActivity.java"
LAYOUT = "android/app/src/main/res/layout/activity_main.xml"
ITEM_LAYOUT = "android/app/src/main/res/layout/item_image_picker.xml"
STRINGS = "android/app/src/main/res/values/strings.xml"


class TestInstagramImagePicker(unittest.TestCase):
    """El flujo de fotos debe tener selector real antes de descargar."""

    @classmethod
    def setUpClass(cls):
        with open(ACTIVITY, "r", encoding="utf-8") as handle:
            cls.activity = handle.read()
        with open(LAYOUT, "r", encoding="utf-8") as handle:
            cls.layout = handle.read()
        with open(STRINGS, "r", encoding="utf-8") as handle:
            cls.strings = handle.read()

    def test_processing_asks_python_for_image_urls(self):
        body = self.activity[self.activity.index("btnProcesar.setOnClickListener"):]
        self.assertIn(
            "get_image_media_urls",
            body,
            "Al procesar un link primero hay que pedir las fotos a Python",
        )

    def test_multiple_images_open_picker(self):
        self.assertIn(
            "showImagePicker(",
            self.activity,
            "MainActivity debe abrir el selector cuando hay varias fotos",
        )

    def test_picker_downloads_selected_images(self):
        self.assertIn(
            "downloadSelectedImages(",
            self.activity,
            "Falta el metodo que descarga las imagenes marcadas",
        )

    def test_activity_has_picker_click_listener(self):
        self.assertIn(
            "imagePickerDownload",
            self.activity,
            "Falta el boton para descargar las fotos seleccionadas",
        )

    def test_activity_loads_thumbnails_without_libraries(self):
        for token in ("loadImagePickerThumbnails", "downloadThumbnail", "setImageBitmap"):
            self.assertIn(
                token,
                self.activity,
                "El selector debe pintar miniaturas reales, falta: %s" % token,
            )

    def test_activity_video_capture_still_mp4_only(self):
        body = self.activity[self.activity.index("private boolean isVideoUrl"):]
        self.assertIn('".mp4"', body, "La captura pasiva debe seguir aceptando solo MP4")

    def test_layout_has_hidden_picker_with_track(self):
        for token in (
            "imagePickerOverlay",
            "imagePickerTrack",
            "imagePickerDownload",
            "imagePickerCancel",
        ):
            self.assertIn(
                'android:id="@+id/%s"' % token,
                self.layout,
                "El layout necesita el selector, falta: %s" % token,
            )

    def test_strings_have_picker_labels(self):
        for name in (
            "image_picker_title",
            "image_picker_download",
            "image_picker_cancel",
            "image_picker_queued",
        ):
            self.assertIn(
                '"%s"' % name,
                self.strings,
                "Falta el texto del selector: %s" % name,
            )


class TestImagePickerItem(unittest.TestCase):
    """Cada miniatura debe ser seleccionable."""

    def test_item_has_thumbnail_and_checkbox(self):
        with open(ITEM_LAYOUT, "r", encoding="utf-8") as handle:
            layout = handle.read()
        self.assertIn('android:id="@+id/imagePickerThumb"', layout)
        self.assertIn('android:id="@+id/imagePickerCheck"', layout)


if __name__ == "__main__":
    unittest.main()