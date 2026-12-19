import unittest
from xml.etree import ElementTree as ET

LAYOUT_PATH = "android/app/src/main/res/layout/activity_main.xml"
ITEM_LAYOUT_PATH = "android/app/src/main/res/layout/item_history.xml"
STRINGS_PATH = "android/app/src/main/res/values/strings.xml"
ACTIVITY_PATH = "android/app/src/main/java/com/descargador/videos/MainActivity.java"


def read(path):
    with open(path, "r", encoding="utf-8") as handle:
        return handle.read()


class TestTask24DownloadHistory(unittest.TestCase):
    def test_xml_files_are_valid(self):
        ET.parse(LAYOUT_PATH)
        ET.parse(ITEM_LAYOUT_PATH)
        ET.parse(STRINGS_PATH)

    def test_history_panel_has_list_and_controls(self):
        layout = read(LAYOUT_PATH)
        for view_id in (
            "@+id/tvHistoryCount",
            "@+id/actionClearHistory",
            "@+id/historyEmptyState",
            "@+id/historyScroll",
            "@+id/historyList",
        ):
            self.assertIn(view_id, layout, f"Falta {view_id} en activity_main.xml")

    def test_history_item_layout_has_actions(self):
        item = read(ITEM_LAYOUT_PATH)
        for view_id in (
            "@+id/historyItemPlatform",
            "@+id/historyItemDate",
            "@+id/historyItemUrl",
            "@+id/historyItemFile",
            "@+id/historyItemRepeat",
            "@+id/historyItemCopy",
            "@+id/historyItemDelete",
        ):
            self.assertIn(view_id, item, f"Falta {view_id} en item_history.xml")

    def test_activity_persists_and_renders_history(self):
        activity = read(ACTIVITY_PATH)
        for token in (
            "PREF_HISTORY_JSON",
            "MAX_HISTORY_ITEMS",
            "loadHistory",
            "saveHistory",
            "addHistoryEntry",
            "removeHistoryEntry",
            "confirmClearHistory",
            "renderHistory",
            "detectPlatformLabel",
            "R.layout.item_history",
            "R.string.history_copied",
        ):
            self.assertIn(token, activity, f"Falta {token} en MainActivity.java")


if __name__ == "__main__":
    unittest.main()
