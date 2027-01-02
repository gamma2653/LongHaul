import contextlib
import io
import shutil
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

import gen_assets

SOURCE = gen_assets.RESOURCES


class GenAssetsTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        resources = Path(folder.name) / "resources"
        shutil.copytree(SOURCE, resources)
        self.assets = resources / "assets/longhaul"
        for name, path in {"RESOURCES": resources, "ASSETS": self.assets, "DATA": resources / "data/longhaul"}.items():
            patch = mock.patch.object(gen_assets, name, path)
            patch.start()
            self.addCleanup(patch.stop)

    def run_tool(self, *args):
        """What it prints, and whether it fails."""
        out = io.StringIO()
        with mock.patch.object(sys, "argv", ["gen_assets.py", *args]), contextlib.redirect_stdout(out):
            try:
                gen_assets.main()
            except SystemExit:
                return out.getvalue(), True
        return out.getvalue(), False

    def test_the_real_ones_are_up_to_date(self):
        out, failed = self.run_tool("--check")
        self.assertFalse(failed, out)

    def test_missing_file(self):
        (self.assets / "textures/item/sack.png").unlink()
        out, failed = self.run_tool("--check")
        self.assertTrue(failed)
        self.assertIn("sack.png", out)
        self.run_tool()
        self.assertFalse(self.run_tool("--check")[1])

    def test_leftover_file(self):
        shutil.copy(self.assets / "textures/item/sack.png", self.assets / "textures/item/old_sack.png")
        out, failed = self.run_tool("--check")
        self.assertTrue(failed)
        self.assertIn("old_sack.png", out)
        out, failed = self.run_tool()
        self.assertFalse(failed)
        self.assertIn("old_sack.png", out)
        self.assertTrue((self.assets / "textures/item/old_sack.png").exists(), "deleting is up to you")


if __name__ == "__main__":
    unittest.main()
