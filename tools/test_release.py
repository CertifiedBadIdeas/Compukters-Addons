"""Offline release checks. No GitHub credentials or Gradle needed."""
import tempfile
import unittest
import zipfile
from pathlib import Path

import release


class ReleaseTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        module = self.root / "create"
        (module / "releases").mkdir(parents=True)
        (module / "gradle.properties").write_text("addonVersion=3.2\n")
        self.notes = module / "releases/3.2.md"
        self.notes.write_text("Create changes")
        self.build = module / "build"
        for name in ("libs", "devlibs", "compukters-addon"):
            (self.build / name).mkdir(parents=True)
        self.bundle = self.build / "compukters-addon/create.cagb"
        self.bundle.write_bytes(b"contract")
        self.output = self.root / "release"

    def jars(self, mod="compukters_create"):
        for name in ("libs/create.jar", "devlibs/compukters-create-development-mod.jar"):
            with zipfile.ZipFile(self.build / name, "w") as archive:
                archive.writestr("META-INF/neoforge.mods.toml",
                                 f'[[mods]]\nmodId="{mod}"\nversion="3.2"')
                archive.writestr("META-INF/compukters/addons/create.cagb", b"contract")
                if name.startswith("devlibs"):
                    archive.writestr("META-INF/MANIFEST.MF", "Fabric-Loom-Remap: false\r\n")

    def test_select(self):
        self.assertEqual(release.select("create/v3.2", self.root), ("create", "3.2", "Create changes"))
        for tag in ("v3.2", "create/v3.1", "unknown/v3.2", "../create/v3.2", "create/v03.2"):
            with self.subTest(tag=tag), self.assertRaises(ValueError):
                release.select(tag, self.root)
        self.notes.write_text(" ")
        with self.assertRaises(ValueError):
            release.select("create/v3.2", self.root)

    def test_wrong_module_or_stale_guest(self):
        self.jars("compukters_sable")
        with self.assertRaisesRegex(ValueError, "Wrong mod"):
            release.stage("create/v3.2", self.output, self.root)
        self.jars()
        self.bundle.write_bytes(b"different")
        with self.assertRaisesRegex(ValueError, "Guest contract"):
            release.stage("create/v3.2", self.output, self.root)
        self.assertFalse(self.output.exists())

    def test_staged_files(self):
        self.jars()
        release.stage("create/v3.2", self.output, self.root)
        self.assertEqual((self.output / "notes.md").read_text(), "Create changes\n")
        self.assertEqual(len((self.output / "checksums.sha256").read_text().splitlines()), 3)
        self.assertEqual((self.output / "compukters-create.cagb").read_bytes(), self.bundle.read_bytes())
