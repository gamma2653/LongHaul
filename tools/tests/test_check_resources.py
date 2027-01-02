"""Breaks a copy of the resources in one place at a time, and sees whether the check notices."""
import json
import shutil
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

import check_resources

SOURCE = check_resources.ROOT / "src"


class CheckResourcesTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        root = Path(folder.name)
        shutil.copytree(SOURCE, root / "src")
        resources = root / "src/main/resources"
        self.lang = resources / "assets/longhaul/lang/en_us.json"
        self.data = resources / "data/longhaul"
        for name, path in {"ROOT": root, "RESOURCES": resources, "ASSETS": resources / "assets/longhaul", "DATA": self.data}.items():
            patch = mock.patch.object(check_resources, name, path)
            patch.start()
            self.addCleanup(patch.stop)

    def edit(self, path, change):
        value = json.loads(path.read_text(encoding="utf-8"))
        change(value)
        path.write_text(json.dumps(value), encoding="utf-8")

    def assert_found(self, *parts):
        found = check_resources.main()
        self.assertTrue(any(all(part in problem for part in parts) for problem in found), f"{parts} not in {found}")

    def test_the_real_ones_are_fine(self):
        self.assertEqual([], check_resources.main())

    def test_key_twice(self):
        text = self.lang.read_text(encoding="utf-8")
        self.lang.write_text(text.replace("{", '{"item.longhaul.sack": "Bag",', 1), encoding="utf-8")
        self.assert_found("en_us.json", "item.longhaul.sack", "twice")

    def test_gap_in_numbered_text(self):
        self.edit(self.lang, lambda lang: lang.pop("road.longhaul.tobin.offer.2"))
        self.assert_found("road.longhaul.tobin.offer.2")

    def test_missing_text(self):
        for key in ("button.longhaul.send", "key.longhaul.vent", "item.longhaul.bridge_kit"):
            with self.subTest(key):
                before = self.lang.read_text(encoding="utf-8")
                self.edit(self.lang, lambda lang: lang.pop(key))
                self.assert_found(key.split(".")[-1])
                self.lang.write_text(before, encoding="utf-8")

    def test_unused_text(self):
        gone = [f"{kind}.longhaul.gone" for kind in ("cargo", "order", "advancement", "subtitles", "item", "block")] + ["road.longhaul.gone.name"]
        self.edit(self.lang, lambda lang: lang.update({key: "Gone" for key in gone}))
        for key in gone:
            self.assert_found(f"Unused translation {key}")

    def test_unknown_items(self):
        stop = self.data / "road/tobin.json"
        for part in ("gifts", "rewards", "bonus"):
            with self.subTest(part):
                before = stop.read_text(encoding="utf-8")
                self.edit(stop, lambda value: value[part][0].update(item="longhaul:sakc"))
                self.assert_found("tobin", "longhaul:sakc")
                stop.write_text(before, encoding="utf-8")
        self.edit(self.data / "recipe/sack.json", lambda value: value["result"].update(id="longhaul:sakc"))
        self.assert_found("sack.json", "longhaul:sakc")

    def test_cloth_may_be_left_out(self):
        self.edit(self.data / "lands/coast.json", lambda land: land["look"].pop("cloth"))
        self.assertEqual([], check_resources.main())


if __name__ == "__main__":
    unittest.main()
