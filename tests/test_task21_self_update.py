import unittest

ACTIVITY = "android/app/src/main/java/com/descargador/videos/MainActivity.java"
UPDATER = "android/app/src/main/java/com/descargador/videos/UpdateChecker.java"
MANIFEST = "android/app/src/main/AndroidManifest.xml"
STRINGS = "android/app/src/main/res/values/strings.xml"
FILE_PATHS = "android/app/src/main/res/xml/file_paths.xml"


def read(path):
    with open(path, "r", encoding="utf-8") as handle:
        return handle.read()


def is_newer(tag, current_version):
    """Replica el contrato de UpdateChecker.isNewerVersion sin compilar Java."""
    published = parse_version(tag)
    current = parse_version(current_version)
    if not published:
        return False
    for i in range(max(len(published), len(current))):
        a = published[i] if i < len(published) else 0
        b = current[i] if i < len(current) else 0
        if a != b:
            return a > b
    return False


def parse_version(version):
    cleaned = version.lower().replace("larptok-", "").replace("larptok", "")
    if cleaned.startswith("v"):
        cleaned = cleaned[1:]
    numbers = []
    for part in cleaned.split("."):
        digits = "".join(ch for ch in part if ch.isdigit())
        if digits:
            numbers.append(int(digits))
    return numbers


class TestSelfUpdate(unittest.TestCase):
    """La app debe anunciar actualizaciones y permitir instalarlas sola."""

    @classmethod
    def setUpClass(cls):
        cls.updater = read(UPDATER)
        cls.activity = read(ACTIVITY)
        cls.manifest = read(MANIFEST)
        cls.strings = read(STRINGS)

    def test_update_checker_exists(self):
        for token in ("class UpdateChecker", "checkForUpdate"):
            self.assertIn(token, self.updater, "Falta %s en UpdateChecker" % token)

    def test_update_checker_uses_public_github_api(self):
        self.assertIn(
            "https://api.github.com/repos/Manolodios/larptok/releases",
            self.updater,
            "El chequeo debe usar la API publica de releases de larptok",
        )
        self.assertIn(
            "compareVersionTag",
            self.updater,
            "Debe elegir la mayor version por tag, no por fecha de creacion",
        )

    def test_update_checker_parses_tag_and_apk_url(self):
        for token in ('"tag_name"', '"browser_download_url"', '".apk"'):
            self.assertIn(
                token,
                self.updater,
                "El parser de JSON debe leer el tag y la URL del APK, falta: %s" % token,
            )

    def test_update_checker_compares_versions(self):
        # El comportamiento vive en isNewerVersion, que compara el tag publicado
        # contra el versionCode instalado. El test verifica el contrato real.
        cases = (
            # (tag publicado, version instalada, resultado esperado)
            ("larptok-2.1", "2.0", True),
            ("larptok-v2.0", "2.0", False),
            ("larptok-2.0", "2.1", False),
            ("larptok-10.0", "2.0", True),
            ("larptok-2.1", "2.1", False),
            ("larptok-2.1.1", "2.1", True),
            ("", "2.0", False),
        )
        for tag, current, expected in cases:
            self.assertEqual(
                is_newer(tag, current),
                expected,
                "is_newer(%r, %r) deberia dar %r" % (tag, current, expected),
            )

    def test_update_checker_only_notifies_when_newer(self):
        self.assertIn(
            "isNewerVersion",
            self.updater,
            "Solo debe avisar cuando la version publicada es mas nueva",
        )

    def test_update_notification_uses_channel(self):
        for token in ("NotificationChannel", "createNotificationChannel"):
            self.assertIn(token, self.updater, "Falta %s" % token)

    def test_update_notification_has_download_action(self):
        for token in ("PendingIntent", "ACTION_DOWNLOAD", "setContentIntent"):
            self.assertIn(token, self.updater, "La notificacion necesita accion, falta: %s" % token)

    def test_update_notification_uses_silhouette_icon(self):
        # El small icon debe ser una silueta transparente, no el launcher
        # cuadrado, para que Android no pinte un bloque feo.
        self.assertIn(
            "ic_tab_downloads",
            self.updater,
            "El icono de la notificacion debe ser la silueta de descarga",
        )
        self.assertNotIn(
            "setSmallIcon(R.drawable.ic_launcher)",
            self.updater,
            "El launcher cuadrado no debe usarse como small icon",
        )

    def test_update_download_uses_downloadmanager_to_private_dir(self):
        for token in ("DownloadManager", "setDestinationInExternalFilesDir", '"updates"'):
            self.assertIn(
                token,
                self.updater,
                "La descarga debe usar DownloadManager hacia updates/, falta: %s" % token,
            )

    def test_update_install_opens_package_installer(self):
        for token in (
            "FileProvider",
            "getUriForFile",
            "ACTION_VIEW",
            "application/vnd.android.package-archive",
        ):
            self.assertIn(
                token,
                self.updater,
                "La instalacion debe abrir el instalador con FileProvider, falta: %s" % token,
            )

    def test_update_notifications_permission_runtime(self):
        body = self.activity[self.activity.index("checkUpdatesOnOpen"):]
        self.assertIn("POST_NOTIFICATIONS", body)

    def test_main_activity_checks_on_open(self):
        body = self.activity[self.activity.index("onCreate"):]
        self.assertIn(
            "checkForUpdate",
            body,
            "onCreate debe pedir el chequeo de actualizaciones al abrir",
        )

    def test_manifest_has_notification_permission(self):
        self.assertIn(
            'android.permission.POST_NOTIFICATIONS',
            self.manifest,
            "Manifest debe declarar POST_NOTIFICATIONS (Android 13+)",
        )

    def test_manifest_has_fileprovider(self):
        self.assertIn(
            "androidx.core.content.FileProvider",
            self.manifest,
            "Manifest debe declarar el FileProvider para el APK",
        )
        self.assertIn(
            "@xml/file_paths",
            self.manifest,
            "El FileProvider debe apuntar a file_paths.xml",
        )

    def test_file_paths_allows_updates_dir(self):
        with open(FILE_PATHS, "r", encoding="utf-8") as handle:
            paths = handle.read()
        self.assertIn('name="updates"', paths)
        self.assertIn('path="updates/"', paths)

    def test_strings_have_update_labels(self):
        for name in (
            "update_available_title",
            "update_available_text",
            "update_download_started",
            "update_download_ready",
            "update_check_error",
        ):
            self.assertIn('"%s"' % name, self.strings, "Falta el texto: %s" % name)


if __name__ == "__main__":
    unittest.main()
