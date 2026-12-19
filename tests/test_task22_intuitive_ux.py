import unittest
from xml.etree import ElementTree as ET

MANIFEST_PATH = "android/app/src/main/AndroidManifest.xml"
LAYOUT_PATH = "android/app/src/main/res/layout/activity_main.xml"
STRINGS_PATH = "android/app/src/main/res/values/strings.xml"
ACTIVITY_PATH = "android/app/src/main/java/com/descargador/videos/MainActivity.java"


def read(path):
    with open(path, "r", encoding="utf-8") as f:
        return f.read()


class TestTask22IntuitiveUx(unittest.TestCase):
    def test_manifest_supports_share_intent(self):
        manifest = read(MANIFEST_PATH)
        self.assertIn("android.intent.action.SEND", manifest)
        self.assertIn('android:mimeType="text/plain"', manifest)
        self.assertIn('android:launchMode="singleTop"', manifest)

    def test_layout_has_intuitive_home_controls(self):
        layout = read(LAYOUT_PATH)
        for view_id in [
            "@+id/btnPasteOrClear",
            "@+id/chipClipboard",
            "@+id/progressBar",
            "@+id/tvStatusAction",
            "@+id/homeEmptyState",
            "@+id/imagePickerSelectAll",
        ]:
            self.assertIn(view_id, layout, f"Falta {view_id} en activity_main.xml")

    def test_layout_and_strings_parse_as_valid_xml(self):
        ET.parse(MANIFEST_PATH)
        ET.parse(LAYOUT_PATH)
        ET.parse(STRINGS_PATH)

    def test_activity_wires_paste_share_and_shortcuts(self):
        activity = read(ACTIVITY_PATH)
        for token in [
            "pasteFromClipboard",
            "checkClipboardSuggestion",
            "handleShareIntent",
            "extractFirstUrl",
            "IME_ACTION_GO",
            "toggleSelectAllImages",
            "showStatusAction",
            "setLoading",
            "homeEmptyState",
            "R.string.action_go_settings",
            "R.string.action_view_downloads",
            "Toast.makeText",
        ]:
            self.assertIn(token, activity, f"Falta {token} en MainActivity.java")

    def test_back_press_dismisses_image_picker(self):
        activity = read(ACTIVITY_PATH)
        self.assertIn("imagePickerOverlay.getVisibility() == View.VISIBLE", activity)
        self.assertIn("hideImagePicker()", activity)


if __name__ == "__main__":
    unittest.main()
