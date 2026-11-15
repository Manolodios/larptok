import unittest

MANIFEST_PATH = "android/app/src/main/AndroidManifest.xml"


def read(path):
    with open(path, "r", encoding="utf-8") as f:
        return f.read()


class TestTask15ChaquopyInit(unittest.TestCase):
    """Chaquopy debe arrancar con AndroidPlatform antes de Python.getInstance()."""

    def test_manifest_registers_py_application(self):
        manifest = read(MANIFEST_PATH)
        self.assertIn(
            'android:name="com.chaquo.python.android.PyApplication"',
            manifest,
            "Falta PyApplication: Python.getInstance() usaria GenericPlatform "
            "y lanzaria RuntimeException en Android.",
        )


if __name__ == "__main__":
    unittest.main()
