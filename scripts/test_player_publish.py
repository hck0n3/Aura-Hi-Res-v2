import contextlib
import hashlib
import io
import json
import os
import shutil
import tempfile
import unittest
import zipfile

import player_publish as pp

CONFIGS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "player_configs.json")


class PlayerPublishTest(unittest.TestCase):
    def test_writing_the_file_back_changes_nothing_but_the_new_entry(self):
        """The button must never reformat the file the app reads live: an untouched file round-trips byte for byte."""
        with open(CONFIGS, encoding="utf-8") as f:
            text = f.read()
        self.assertEqual(pp.render(json.loads(text)), text)

    def test_the_new_entry_goes_first(self):
        old = [{"hash": "11111111"}]
        out = json.loads(pp.render([{"hash": "22222222"}] + old))
        self.assertEqual([e["hash"] for e in out], ["22222222", "11111111"])



class OnlyTheOwnerTest(unittest.TestCase):
    """Row 1202, review 2: a dispatch can name any ref, and old refs carry player-publish.yml / player-autoheal.yml without
    the owner guard, but every one of them runs MAIN's copy of this script. So the script itself refuses."""

    def setUp(self):
        self.tmp = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, self.tmp)
        self.out = os.path.join(self.tmp, "out")
        open(self.out, "w").close()
        self.env = dict(os.environ)
        self.addCleanup(lambda: (os.environ.clear(), os.environ.update(self.env)))
        self.calls = []
        orig = (pp.pw.find_current_player, pp.pc.reference_solver)
        pp.pw.find_current_player = lambda: self.calls.append("find") or ("abcdef12", "u")
        self.addCleanup(lambda: setattr(pp.pw, "find_current_player", orig[0]) or setattr(pp.pc, "reference_solver", orig[1]))

    def run_main(self, **env):
        os.environ.pop("GITHUB_ACTIONS", None)
        os.environ.update(env, GITHUB_OUTPUT=self.out)
        code = pp.main()
        with open(self.out, encoding="utf-8") as f:
            return code, f.read()

    def test_the_rule(self):
        actions = {"GITHUB_ACTIONS": "true", "GITHUB_REPOSITORY_OWNER": "hck0n3"}
        self.assertIsNone(pp.actor_refusal({}), "local runs are the owner's own")
        self.assertIsNone(pp.actor_refusal(dict(actions, GITHUB_TRIGGERING_ACTOR="hck0n3")))
        self.assertIsNone(pp.actor_refusal(dict(actions, GITHUB_TRIGGERING_ACTOR=" HCK0N3 ")), "GitHub logins ignore case")
        for actor in ("aura-autoheal[bot]", "github-actions[bot]", "someone", "", None):
            env = dict(actions)
            if actor is not None:
                env["GITHUB_TRIGGERING_ACTOR"] = actor
            self.assertIn("only the repository owner", pp.actor_refusal(env), actor)
        self.assertIsNotNone(pp.actor_refusal({"GITHUB_ACTIONS": "true", "GITHUB_TRIGGERING_ACTOR": "x"}), "no owner known: refuse")

    def test_an_app_dispatch_through_an_old_ref_writes_nothing_and_prints_no_published_line(self):
        """Old workflows push only when the output has a `PUBLISHED <hash>` line."""
        with open(CONFIGS, encoding="utf-8") as f:
            before = f.read()
        buf = io.StringIO()
        with contextlib.redirect_stdout(buf):
            code, out = self.run_main(GITHUB_ACTIONS="true", GITHUB_REPOSITORY_OWNER="hck0n3",
                                      GITHUB_TRIGGERING_ACTOR="aura-autoheal[bot]")
        self.assertEqual(code, 1)
        self.assertNotIn("PUBLISHED", buf.getvalue())
        self.assertIn("outcome=manual_refused", out)
        self.assertEqual(self.calls, [], "refused before even looking at YouTube")
        with open(CONFIGS, encoding="utf-8") as f:
            self.assertEqual(f.read(), before)

    def test_without_the_pinned_reference_nothing_is_judged(self):
        """Old player-publish.yml does not download the pinned yt-dlp wheel; the app's bundled solver is never the reference."""
        os.environ.pop("EJS_WHEEL_DIR", None)
        buf = io.StringIO()
        with contextlib.redirect_stdout(buf):
            code, out = self.run_main(GITHUB_ACTIONS="true", GITHUB_REPOSITORY_OWNER="hck0n3", GITHUB_TRIGGERING_ACTOR="hck0n3")
        self.assertEqual(code, 1)
        self.assertIn("REFUSED the pinned yt-dlp reference is not available", buf.getvalue())
        self.assertNotIn("PUBLISHED", buf.getvalue())
        self.assertEqual(self.calls, [])

    def test_the_reference_must_be_the_pinned_wheel(self):
        with self.assertRaises(pp.pc.NoReference):
            pp.pc.reference_solver("")
        wheels = os.path.join(self.tmp, "w")
        os.makedirs(wheels)
        with zipfile.ZipFile(os.path.join(wheels, "yt_dlp_ejs-0.9.0-py3-none-any.whl"), "w") as z:
            z.writestr("yt_dlp_ejs/yt/solver/lib.min.js", "L")
            z.writestr("yt_dlp_ejs/yt/solver/core.min.js", "C")
        with self.assertRaises(pp.pc.NoReference, msg="a wheel that is not the pinned one"):
            pp.pc.reference_solver(wheels)
        with open(os.path.join(wheels, "yt_dlp_ejs-0.9.0-py3-none-any.whl"), "rb") as f:
            digest = hashlib.sha256(f.read()).hexdigest()
        pin = os.path.join(self.tmp, "pin.txt")
        with open(pin, "w", encoding="utf-8") as f:
            f.write(f"# comment\nyt-dlp-ejs==0.9.0 --hash=sha256:{digest}\n")
        lib, core = pp.pc.reference_solver(wheels, pin=pin)
        with open(core, encoding="utf-8") as f:
            self.assertEqual(f.read(), "C")
        self.assertFalse(lib.startswith(os.path.join(pp.ROOT, "app")), "never the bundled solver")


if __name__ == "__main__":
    unittest.main()
