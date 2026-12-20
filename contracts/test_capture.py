"""Run with python3 -m unittest discover contracts (requires jsonschema >= 4)."""
import json
import unittest
from pathlib import Path

from jsonschema import Draft202012Validator, FormatChecker

ROOT = Path(__file__).parent


def read(name):
    return json.loads((ROOT / name).read_text())


class CaptureSchemaTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        schema = read("capture.schema.json")
        Draft202012Validator.check_schema(schema)
        cls.validator = Draft202012Validator(schema, format_checker=FormatChecker())

    def test_camera_and_gallery_samples_are_valid(self):
        for name in ("camera", "gallery"):
            with self.subTest(name=name):
                self.validator.validate(read(f"fixtures/{name}.json"))

    def test_clocks_fit_native_signed_64_bit_integers(self):
        for field, low in (("capture_monotonic_ns", 0), ("media_pts_us", -(2**63))):
            for value in (low - 1, low, 2**63 - 1, 2**63):
                with self.subTest(field=field, value=value):
                    sample = read("fixtures/camera.json")
                    sample["frame"][field] = value
                    self.assertEqual(low <= value < 2**63, self.validator.is_valid(sample))

    def test_missing_time_raw_buffers_and_invented_evidence_are_rejected(self):
        for section, change in [
            ("frame", {"capture_monotonic_ns": None}),
            ("frame", {"pixels": "raw"}),
            ("frame", {"rotation_degrees": 13}),
            ("frame", {"session_id": "invalid"}),
            ("observation", {"confidence": 0}),
            ("observation", {"track_id": "player"}),
            ("observation", {"visibility": "VISIBLE"}),
            ("observation", {"schema_version": 2}),
        ]:
            with self.subTest(change=change):
                sample = read("fixtures/camera.json")
                sample[section].update(change)
                self.assertFalse(self.validator.is_valid(sample))
