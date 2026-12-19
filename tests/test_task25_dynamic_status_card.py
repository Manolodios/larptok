import unittest
from xml.etree import ElementTree as ET

LAYOUT_PATH = "android/app/src/main/res/layout/activity_main.xml"
STRINGS_PATH = "android/app/src/main/res/values/strings.xml"
ACTIVITY_PATH = "android/app/src/main/java/com/descargador/videos/MainActivity.java"
DRAWABLES = (
    "android/app/src/main/res/drawable/ic_check.xml",
    "android/app/src/main/res/drawable/bg_status_done.xml",
    "android/app/src/main/res/drawable/bg_status_error.xml",
)


def read(path):
    with open(path, "r", encoding="utf-8") as handle:
        return handle.read()


class TestTask25DynamicStatusCard(unittest.TestCase):
    def test_drawables_and_xml_parse(self):
        ET.parse(LAYOUT_PATH)
        ET.parse(STRINGS_PATH)
        for path in DRAWABLES:
            ET.parse(path)

    def test_layout_has_dynamic_card_views(self):
        layout = read(LAYOUT_PATH)
        for view_id in (
            "@+id/homeCardBadge",
            "@+id/homeCardIcon",
            "@+id/homeCardSpinner",
            "@+id/homeCardTitle",
            "@+id/homeCardSubtitle",
            "@+id/homeCardProgressBar",
            "@+id/homeCardActions",
            "@+id/homeCardActionHistory",
            "@+id/homeCardActionNew",
            "@+id/homeCardPlatforms",
        ):
            self.assertIn(view_id, layout, f"Falta {view_id} en activity_main.xml")

    def test_activity_tracks_download_lifecycle(self):
        activity = read(ACTIVITY_PATH)
        for token in (
            "enum CardState",
            "setHomeCardState",
            "ACTION_DOWNLOAD_COMPLETE",
            "COLUMN_BYTES_DOWNLOADED_SO_FAR",
            "COLUMN_TOTAL_SIZE_BYTES",
            "STATUS_SUCCESSFUL",
            "STATUS_FAILED",
            "startDownloadProgressPolling",
            "stopDownloadProgressPolling",
            "registerDownloadReceiver",
            "unregisterReceiver",
        ):
            self.assertIn(token, activity, f"Falta {token} en MainActivity.java")


if __name__ == "__main__":
    unittest.main()
