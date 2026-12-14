#!/usr/bin/env python3
"""
The bounding box of a region south of the equator (or west of Greenwich) starts with a minus;
argparse takes "-34.0,…" given as a separate argument for an option of its own. The commands
that build_packs.py and build_world_packs.py hand on must give it as "--bbox=…":

    python3 -m unittest tools/test_bbox_argv.py
"""

import argparse
import os
import sys
import tempfile
import unittest
from unittest import mock

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import build_packs as bp  # noqa: E402
import build_world_packs as bwp  # noqa: E402

# Cape Town and around: south, west, north, east.
SOUTH_BOX = (-34.5, 18.0, -33.0, 19.5)
SOUTH_TEXT = "-34.50000,18.00000,-33.00000,19.50000"


def bbox_args(command):
    """The arguments of [command] that give the box, and whether one stands alone."""
    joined = [c for c in command if c.startswith("--bbox=")]
    alone = "--bbox" in command
    return joined, alone


class SouthernBoxTest(unittest.TestCase):

    def test_argparse_needs_the_joined_form(self):
        parser = argparse.ArgumentParser()
        parser.add_argument("--bbox", type=bp.parse_box)
        with mock.patch("sys.stderr"), self.assertRaises(SystemExit):
            parser.parse_args(["--bbox", SOUTH_TEXT])
        self.assertEqual(parser.parse_args(["--bbox=" + SOUTH_TEXT]).bbox, SOUTH_BOX)

    def test_world_packs_hands_the_box_joined(self):
        row = {"url": "https://download.example/africa/south-africa-latest.osm.pbf", "box": SOUTH_BOX, "options": {}}
        args = argparse.Namespace(out="/tmp/out")
        seen = []
        with mock.patch.object(bwp, "run_logged", side_effect=lambda command, log, region_id: (seen.append(command), (0, []))[1]):
            self.assertEqual(bwp.build_region("south-africa", row, "/tmp/x.osm.pbf", args, "/tmp/work", print), "ok")
        joined, alone = bbox_args(seen[0])
        self.assertEqual(joined, ["--bbox=" + SOUTH_TEXT])
        self.assertFalse(alone)

    def test_packs_hand_the_box_joined_to_every_step(self):
        commands = []
        with tempfile.TemporaryDirectory() as out:
            pbf = os.path.join(out, "south-africa-latest.osm.pbf")
            open(pbf, "w").close()
            args = argparse.Namespace(out=out, work=None, dry=False, bbox=None, force=True, generic_boarding=False,
                                      no_walks=True, data_date="2026-12-01")
            with mock.patch.object(bp, "header_of", return_value=(SOUTH_BOX, "2026-12-01")), \
                    mock.patch.object(bp, "run", side_effect=lambda step, command, *rest, **kw: commands.append((step, command))), \
                    mock.patch.object(bp.rg, "pack_region", return_value={"en": "South Africa", "state": None}), \
                    mock.patch("sys.stdout"):
                bp.build("south-africa", pbf, None, args)
        steps = dict(commands)
        for step in ("stations", "pack"):
            joined, alone = bbox_args(steps[step])
            self.assertEqual(joined, ["--bbox=" + SOUTH_TEXT], step)
            self.assertFalse(alone, step)


if __name__ == "__main__":
    unittest.main()
