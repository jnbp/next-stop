#!/usr/bin/env python3
"""
rv145: tools/play_release.py without Google Play (no network):

    python3 -m unittest tools/test_play_release.py
"""

import base64
import json
import os
import shutil
import subprocess
import sys
import tempfile
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import play_release as pr  # noqa: E402


class VersionsTest(unittest.TestCase):
    def test_reads_name_and_code_with_underscores(self):
        text = 'defaultConfig {\n        versionCode = 1_000_006\n        versionName = "0.4.0"\n}'
        self.assertEqual(("0.4.0", 1000006), pr.read_versions(text))

    def test_the_project_files_are_read(self):
        (name, code), (wear_name, wear_code) = pr.project_versions()
        self.assertEqual(name, wear_name)
        # The watch's code is the phone's plus 1_000_000 (docs/play-release.md).
        self.assertEqual(wear_code, 1_000_000 + code)

    def test_a_file_without_versions_fails(self):
        with self.assertRaises(ValueError):
            pr.read_versions("android {}")


class NotesTest(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.mkdtemp()
        self.meta = os.path.join(self.dir, "meta")
        self.out = os.path.join(self.dir, "out")

    def tearDown(self):
        shutil.rmtree(self.dir)

    def write(self, locale, code, text):
        folder = os.path.join(self.meta, locale, "changelogs")
        os.makedirs(folder, exist_ok=True)
        with open(os.path.join(folder, f"{code}.txt"), "w", encoding="utf-8") as f:
            f.write(text)

    def test_writes_one_file_per_locale_in_the_names_of_the_action(self):
        self.write("de-DE", 7, "• Neu\n")
        self.write("en-US", 7, "• New\n")
        self.assertEqual(["de-DE", "en-US"], pr.whatsnew(7, self.meta, self.out))
        self.assertEqual(sorted(os.listdir(self.out)), ["whatsnew-de-DE", "whatsnew-en-US"])
        with open(os.path.join(self.out, "whatsnew-de-DE"), encoding="utf-8") as f:
            self.assertEqual("• Neu\n", f.read())

    def test_a_missing_language_fails_and_writes_nothing(self):
        self.write("de-DE", 7, "• Neu")
        with self.assertRaises(ValueError) as e:
            pr.whatsnew(7, self.meta, self.out)
        self.assertIn("en-US", str(e.exception))
        self.assertFalse(os.path.exists(self.out))

    def test_500_characters_are_the_limit_counted_as_characters(self):
        self.assertEqual([], pr.check_notes("de-DE", "ä" * 500))
        self.assertTrue(pr.check_notes("de-DE", "ä" * 501))

    def test_empty_notes_fail(self):
        self.assertTrue(pr.check_notes("en-US", "  \n"))

    def test_operator_names_fail_but_words_containing_them_do_not(self):
        self.assertTrue(pr.check_notes("de-DE", "Daten der BVG"))
        self.assertTrue(pr.check_notes("en-US", "Trains of Deutsche Bahn"))
        self.assertEqual([], pr.check_notes("de-DE", "Fernverkehr mit richtigen Zugnamen"))
        self.assertEqual([], pr.check_notes("de-DE", "ABVGX"))

    def test_the_changelogs_in_the_repository_pass(self):
        meta = os.path.join(pr.ROOT, "fastlane", "metadata", "android")
        for locale in pr.LOCALES:
            folder = os.path.join(meta, locale, "changelogs")
            for name in os.listdir(folder):
                with open(os.path.join(folder, name), encoding="utf-8") as f:
                    self.assertEqual([], pr.check_notes(locale, f.read().strip()), name)


class VersionCodesTest(unittest.TestCase):
    BUNDLES = {"bundles": [{"versionCode": 4, "sha256": "x"}, {"versionCode": 1000004}]}
    APKS = {"apks": [{"versionCode": 1}]}
    TRACKS = {"tracks": [
        {"track": "production", "releases": [{"status": "draft", "versionCodes": ["5"]}]},
        {"track": "wear:production", "releases": [{"status": "completed", "versionCodes": ["1000005"]}]},
        {"track": "internal", "releases": []},
    ]}

    def test_every_answer_counts(self):
        used = pr.used_version_codes(self.BUNDLES, self.APKS, self.TRACKS)
        self.assertEqual({1, 4, 5, 1000004, 1000005}, used)

    def test_empty_answers_mean_nothing_used(self):
        self.assertEqual(set(), pr.used_version_codes({}, {}, {}))
        self.assertEqual(set(), pr.used_version_codes(None, None, None))

    def test_a_reused_code_is_found(self):
        used = pr.used_version_codes(self.BUNDLES, self.APKS, self.TRACKS)
        self.assertEqual([5], pr.reused_codes(used, [5, 1000006]))
        self.assertEqual([], pr.reused_codes(used, [6, 1000006]))
        self.assertEqual([5, 1000005], pr.reused_codes(used, [1000005, 5]))

    def test_upload_plan_skips_what_an_earlier_run_uploaded(self):
        self.assertEqual((True, True), pr.upload_plan({6, 1000006}, 7, 1000007))
        # 0.4.0: the phone went up, the watch failed; the next run uploads only the watch.
        self.assertEqual((False, True), pr.upload_plan({6, 7, 1000006}, 7, 1000007))
        self.assertEqual((False, False), pr.upload_plan({7, 1000007}, 7, 1000007))

    def test_a_code_never_goes_backwards_per_device(self):
        used = pr.used_version_codes(self.BUNDLES, self.APKS, self.TRACKS)
        self.assertEqual([], pr.backwards_codes(used, 6, 1000006))
        # Unused but below the highest phone code on Play.
        self.assertEqual([("phone", 3, 5)], pr.backwards_codes(used, 3, 1000006))
        self.assertEqual([("watch", 1000002, 1000005)], pr.backwards_codes(used, 6, 1000002))
        # The watch's codes never count against the phone's and the other way round.
        self.assertEqual([], pr.backwards_codes({1000009}, 6, 1000010))
        self.assertEqual([], pr.backwards_codes({9}, 10, 1000006))
        self.assertEqual([], pr.backwards_codes(set(), 1, 1000001))


class WearTrackTest(unittest.TestCase):
    def test_the_form_factor_names_of_play(self):
        self.assertEqual("wear:production", pr.wear_track("production"))
        self.assertEqual("wear:beta", pr.wear_track("beta"))
        # Play offers wear:internal for the watch's internal test (the 0.4.0 upload: "wear:qa"
        # could not be found).
        self.assertEqual("wear:internal", pr.wear_track("internal"))
        self.assertEqual("wear:alpha", pr.wear_track("alpha"))
        self.assertEqual("wear:my-test", pr.wear_track(" my-test "))

    def test_no_track_name_fails(self):
        for bad in ["", "wear:production", "a b", "x;rm", "-x", "a" * 65]:
            with self.assertRaises(ValueError, msg=bad):
                pr.wear_track(bad)


@unittest.skipUnless(shutil.which("openssl"), "needs openssl")
class TokenRequestTest(unittest.TestCase):
    def test_the_assertion_is_signed_with_the_key_and_the_key_file_is_gone(self):
        folder = tempfile.mkdtemp()
        try:
            key = os.path.join(folder, "key.pem")
            pub = os.path.join(folder, "pub.pem")
            subprocess.run(["openssl", "genpkey", "-algorithm", "RSA", "-pkeyopt", "rsa_keygen_bits:2048", "-out", key],
                           check=True, capture_output=True)
            subprocess.run(["openssl", "pkey", "-in", key, "-pubout", "-out", pub], check=True, capture_output=True)
            with open(key) as f:
                pem = f.read()
            before = set(os.listdir(tempfile.gettempdir()))
            unsigned = pr.jwt_unsigned("robot@example.iam.gserviceaccount.com", 1_800_000_000)
            signature = pr._sign(unsigned, pem)
            self.assertEqual(before, set(os.listdir(tempfile.gettempdir())))
            raw = base64.urlsafe_b64decode(signature + "=" * (-len(signature) % 4))
            sig = os.path.join(folder, "sig")
            with open(sig, "wb") as f:
                f.write(raw)
            ok = subprocess.run(["openssl", "dgst", "-sha256", "-verify", pub, "-signature", sig],
                                input=unsigned.encode(), capture_output=True)
            self.assertEqual(0, ok.returncode, ok.stdout + ok.stderr)
            claims = json.loads(base64.urlsafe_b64decode(unsigned.split(".")[1] + "=="))
            self.assertEqual(pr.SCOPE, claims["scope"])
            self.assertEqual(pr.TOKEN_URL, claims["aud"])
            self.assertEqual(600, claims["exp"] - claims["iat"])
        finally:
            shutil.rmtree(folder)


class WorkflowTest(unittest.TestCase):
    """The release workflow as text (and as YAML where PyYAML is there): the safety rules of rv145."""

    def setUp(self):
        with open(os.path.join(pr.ROOT, ".github", "workflows", "release.yml"), encoding="utf-8") as f:
            self.text = f.read()

    def test_every_action_is_pinned_to_a_commit(self):
        import re
        uses = re.findall(r"uses:\s*(\S+)", self.text)
        self.assertTrue(len(uses) >= 6)
        for use in uses:
            self.assertRegex(use, r"^[\w.-]+/[\w./-]+@[0-9a-f]{40}$", use)

    def test_play_uploads_only_drafts(self):
        import re
        self.assertEqual(["draft", "draft"], re.findall(r"^\s*status:\s*(\S+)", self.text, re.M))
        self.assertNotIn("userFraction", self.text)
        self.assertNotIn("inProgress", self.text)
        self.assertNotIn("completed", self.text)

    def test_the_secrets_are_the_documented_ones(self):
        import re
        used = set(re.findall(r"secrets\.([A-Z0-9_]+)", self.text))
        with open(os.path.join(pr.ROOT, "docs", "play-upload.md"), encoding="utf-8") as f:
            documented = set(re.findall(r"^\| `([A-Z0-9_]+)` \|", f.read(), re.M))
        self.assertEqual(documented, used)

    def test_the_watch_goes_to_the_form_factor_track_of_play(self):
        self.assertIn("python3 tools/play_release.py wear-track \"$PLAY_TRACK\"", self.text)
        self.assertIn("track: ${{ steps.wear.outputs.track }}", self.text)
        self.assertNotIn("wear:${{", self.text)

    def test_drafts_go_to_the_internal_test_unless_the_variable_says_otherwise(self):
        self.assertIn("PLAY_TRACK: ${{ vars.PLAY_TRACK || 'internal' }}", self.text)
        self.assertNotIn("|| 'production'", self.text)

    def test_the_keystores_are_removed_also_after_a_failure(self):
        import re
        cleanups = re.findall(r"if: always\(\)\n\s*run: rm -f ([^\n]+)", self.text)
        self.assertEqual(2, len(cleanups), cleanups)
        self.assertIn("github-release.jks", cleanups[0])
        self.assertIn("play-upload.jks", cleanups[1])

    def test_no_keys_of_the_app_go_into_the_builds(self):
        self.assertNotIn("NEXTSTOP_", self.text.replace("No NEXTSTOP_* keys", ""))

    @unittest.skipUnless(__import__("importlib").util.find_spec("yaml"), "needs PyYAML")
    def test_permissions_are_minimal(self):
        import yaml
        flow = yaml.safe_load(self.text)
        self.assertEqual({}, flow["permissions"])
        jobs = flow["jobs"]
        self.assertEqual({"version", "github", "play-ready", "play"}, set(jobs))
        self.assertEqual({"contents": "write"}, jobs["github"]["permissions"])
        for name in ("version", "play"):
            self.assertEqual({"contents": "read"}, jobs[name]["permissions"])
        self.assertEqual({}, jobs["play-ready"]["permissions"])
        # The Play job only with its secrets; the GitHub job does not wait for it.
        self.assertEqual("needs.play-ready.outputs.ready == 'true'", jobs["play"]["if"])
        self.assertNotIn("play", str(jobs["github"].get("needs")))



class GithubNotesTest(unittest.TestCase):
    def test_changes_and_version_are_filled_in(self):
        body = pr.github_notes("0.4.0", "## Next Stop {{VERSION}}\n\n{{CHANGES}}\n`v{{VERSION}}`", "### Neu\n\n- A\n")
        self.assertEqual("## Next Stop 0.4.0\n\n### Neu\n\n- A\n`v0.4.0`", body)

    def test_the_leading_comment_of_the_template_is_dropped(self):
        body = pr.github_notes("1.0.0", "<!--\n  {{VERSION}} and {{CHANGES}}\n-->\n## Next Stop {{VERSION}}\n{{CHANGES}}", "- A")
        self.assertEqual("## Next Stop 1.0.0\n- A", body)

    def test_without_changes_a_placeholder_stays(self):
        self.assertIn(pr.NO_CHANGES, pr.github_notes("0.4.1", "{{CHANGES}}", ""))

    def test_the_template_has_both_slots(self):
        with open(os.path.join(pr.ROOT, "docs", "release-notes-template.md"), encoding="utf-8") as f:
            text = f.read()
        self.assertIn("{{CHANGES}}", text)
        self.assertIn("{{VERSION}}", text)

    def test_the_notes_of_the_project_version_are_in_english_only(self):
        # GitHub releases are in English; German release notes go to Google Play only.
        (name, _), _ = pr.project_versions()
        body = pr.github_notes_files(name, os.path.join(pr.ROOT, "docs"))
        if name == "0.4.0":
            self.assertNotIn(pr.NO_CHANGES, body)
            self.assertIn("### New", body)
            for german in ("Deutsch", "Neu\n", "Installieren", "Uhr", "Wechsel", "Quellcode", "Updates kommen"):
                self.assertNotIn(german, body)


if __name__ == "__main__":
    unittest.main()
