import unittest
from catalog import REPO, catalog


def release(n):
    tag = f"v2026.12.{n}"
    files = {k: dict(name=k + ext, bytes=123, sha256="a"*64)
             for k, ext in (("production", ".jar"), ("development", ".jar"), ("guest", ".cagb"))}
    assets = [dict(name=f["name"], size=123, digest="sha256:" + f["sha256"],
                   browser_download_url=f"https://github.com/{REPO}/releases/download/{tag}/{f['name']}")
              for f in files.values()]
    return dict(tag=tag, minecraft="1.21.1", compukters="0.7.0", sdk="9.0",
                addons=[dict(id="propulsion", version=f"4.{n}", files=files)]), assets


class CatalogTest(unittest.TestCase):
    def test_numeric_history_and_files(self):
        rows = catalog([release(2), release(10)])["addons"]
        self.assertEqual([r["version"] for r in rows], ["4.10", "4.2"])
        self.assertTrue(rows[0]["files"]["production"]["url"].endswith("/v2026.12.10/production.jar"))

    def test_reject_incomplete_or_invalid_data(self):
        for rows in ([], [release(1), release(1)]):
            with self.assertRaises(ValueError):
                catalog(rows)
        for field in ("size", "digest", "browser_download_url"):
            data, assets = release(1)
            assets[0][field] = "wrong"
            with self.assertRaises(ValueError):
                catalog([(data, assets)])
