import unittest
from xml.etree import ElementTree as ET

ACTIVITY = "android/app/src/main/java/com/descargador/videos/MainActivity.java"
UPDATER = "android/app/src/main/java/com/descargador/videos/UpdateChecker.java"
STRINGS = "android/app/src/main/res/values/strings.xml"


def read(path):
    with open(path, "r", encoding="utf-8") as handle:
        return handle.read()


class TestTask23UpdateDialog(unittest.TestCase):
    def test_strings_have_dialog_texts(self):
        ET.parse(STRINGS)
        strings = read(STRINGS)
        for name in (
            "update_dialog_title",
            "update_dialog_message",
            "update_dialog_github",
            "update_dialog_later",
        ):
            self.assertIn(f'name="{name}"', strings)
        self.assertIn("Nueva versión disponible", strings)
        self.assertIn("Ir a GitHub", strings)

    def test_updater_opens_github_releases_page(self):
        updater = read(UPDATER)
        self.assertIn("RELEASES_PAGE_URL", updater)
        self.assertIn("https://github.com/Manolodios/larptok/releases", updater)
        self.assertIn("openReleasesPage", updater)
        self.assertIn("Intent.ACTION_VIEW", updater)

    def test_activity_shows_in_app_update_dialog(self):
        activity = read(ACTIVITY)
        for token in (
            "AlertDialog",
            "showUpdateDialog",
            "updateDialogShown",
            "R.string.update_dialog_title",
            "R.string.update_dialog_message",
            "R.string.update_dialog_github",
            "R.string.update_dialog_later",
            "UpdateChecker.openReleasesPage",
        ):
            self.assertIn(token, activity, f"Falta {token} en MainActivity.java")

    def test_settings_has_manual_update_check(self):
        layout = read("android/app/src/main/res/layout/activity_main.xml")
        strings = read(STRINGS)
        activity = read(ACTIVITY)
        self.assertIn('@+id/actionCheckUpdates', layout)
        self.assertIn('@+id/tvUpdateStatus', layout)
        self.assertIn('name="update_check_button"', strings)
        self.assertIn('name="update_checking"', strings)
        self.assertIn('name="update_up_to_date"', strings)
        self.assertIn("checkUpdatesManually", activity)
        self.assertIn("R.id.actionCheckUpdates", activity)
        self.assertIn("R.id.tvUpdateStatus", activity)

    def test_updater_ignores_test_and_prerelease_tags(self):
        updater = read(UPDATER)
        self.assertIn("isTestTag", updater)
        self.assertIn('"-test"', updater)
        self.assertIn('"prerelease"', updater)
        self.assertIn('"draft"', updater)


if __name__ == "__main__":
    unittest.main()
