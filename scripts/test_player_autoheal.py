"""The robot (row 1202): it takes back only its own entries and only on a proven FAIL, signs what it writes, speaks Spanish.
No network: git, the checks and Telegram are fakes; signing uses a throwaway key made here."""
import base64
import json
import os
import shutil
import subprocess
import tempfile
import unittest

import player_autoheal as ah
import player_check as pc
import player_publish as pp

BOT = ah.BOT_EMAIL
OLD = {"hash": "11111111", "signatureTimestamp": 1, "sigJsExpression": "a(INPUT)", "nJsExpression": "b(INPUT)"}
LIVE = {"hash": "abcdef12", "signatureTimestamp": 2, "sigJsExpression": "c(INPUT)", "nJsExpression": "d(INPUT)"}


def fake_git(email, message):
    def git_fn(args):
        assert args[0] == "log" and args[1].startswith("-S") and args[-1] == "player_configs.json", args
        return f"deadbeef\x1f{email}\x1f{message}\x1e\n" if email else ""
    return git_fn


class Tmp(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.mkdtemp()
        self.configs = os.path.join(self.dir, "player_configs.json")

    def tearDown(self):
        shutil.rmtree(self.dir)

    def write(self, entries):
        with open(self.configs, "w", encoding="utf-8") as f:
            f.write(pp.render(entries))

    def read(self):
        with open(self.configs, encoding="utf-8") as f:
            return json.load(f)


class WhoseEntryTest(unittest.TestCase):
    def test_the_line_searched_is_the_line_the_file_has(self):
        self.assertIn("  " + ah.entry_line(LIVE), pp.render([LIVE, OLD]).splitlines()[1])

    def test_only_the_bot_with_its_trailer_owns_an_entry(self):
        msg = ah.publish_commit_message("abcdef12", "PASS")
        self.assertTrue(ah.is_robot_entry(LIVE, fake_git(BOT, msg)))
        self.assertFalse(ah.is_robot_entry(LIVE, fake_git("cursoragent@cursor.com", msg)), "a person copying the trailer")
        self.assertFalse(ah.is_robot_entry(LIVE, fake_git(BOT, "Player config for abcdef12, built and run through the verifier (Publicar)")))
        self.assertFalse(ah.is_robot_entry(LIVE, fake_git(BOT, ah.publish_commit_message("99999999", "PASS"))), "another hash")
        self.assertFalse(ah.is_robot_entry(LIVE, fake_git("", "")), "not in history")

    def test_commit_messages_carry_the_trailers(self):
        self.assertIn("Autoheal-Published: abcdef12", ah.publish_commit_message("abcdef12", "x").splitlines())
        self.assertIn("Autoheal-Removed: abcdef12", ah.remove_commit_message("abcdef12", "x").splitlines())


def check_returning(verdict):
    return lambda js, entry, inputs, lib, core: (verdict, f"verdict {verdict}", None, None)


class RecheckTest(unittest.TestCase):
    def test_only_a_proven_fail_of_the_robot_s_own_entry_removes_it(self):
        robot, person = (lambda e: True), (lambda e: False)
        self.assertEqual(ah.recheck("abcdef12", "js", LIVE, "l", "c", robot, check_returning(pc.PASS))[0], "ok")
        self.assertEqual(ah.recheck("abcdef12", "js", LIVE, "l", "c", robot, check_returning(pc.INCONCLUSIVE))[0], "recheck_inconclusive")
        self.assertEqual(ah.recheck("abcdef12", "js", LIVE, "l", "c", robot, check_returning(pc.FAIL))[0], "removed")
        self.assertEqual(ah.recheck("abcdef12", "js", LIVE, "l", "c", person, check_returning(pc.FAIL))[0], "manual_fail")


class RunTest(Tmp):
    def go(self, **kw):
        base = dict(configs=self.configs, player_dir=self.dir, find=lambda: ("abcdef12", "url"), fetch=lambda u: "PLAYERJS",
                    solver=lambda: ("lib", "core"), kotlin_known=set())
        base.update(kw)
        return ah.run(**base)

    def test_a_failing_robot_entry_is_removed_and_nothing_else_moves(self):
        self.write([LIVE, OLD])
        out = self.go(recheck_fn=lambda h, js, e, l, c: ("removed", "differs"))
        self.assertEqual(out[0], "removed")
        self.assertEqual(self.read(), [OLD])

    def test_a_failing_hand_made_entry_stays(self):
        self.write([LIVE, OLD])
        self.assertEqual(self.go(recheck_fn=lambda h, js, e, l, c: ("manual_fail", "differs"))[0], "manual_fail")
        self.assertEqual(self.read(), [LIVE, OLD])

    def test_a_new_player_is_written_first_only_when_the_check_says_publish(self):
        self.write([OLD])
        cand = dict(LIVE)
        self.assertEqual(self.go(attempt=lambda *a: ("held", "stream INCONCLUSIVE", None))[0], "held")
        self.assertEqual(self.read(), [OLD])
        self.assertEqual(self.go(attempt=lambda *a: ("refused", "(b) FAIL", None))[0], "refused")
        self.assertEqual(self.read(), [OLD])
        self.assertEqual(self.go(attempt=lambda *a: ("publish", "(b) PASS; stream PASS", cand))[0], "published")
        self.assertEqual(self.read(), [cand, OLD])
        with open(os.path.join(self.dir, "player-abcdef12.js"), encoding="utf-8") as f:
            self.assertEqual(f.read(), "PLAYERJS", "kept for the post-publish re-check")

    def test_known_to_the_app_s_table_or_unreadable_youtube(self):
        self.write([OLD])
        self.assertEqual(self.go(kotlin_known={"abcdef12"})[0], "covered")
        self.assertEqual(self.go(find=lambda: (_ for _ in ()).throw(OSError("down")))[0], "error")
        self.assertEqual(self.read(), [OLD])


class PostcheckTest(Tmp):
    def go(self, text, verdict, robot=True):
        return ah.postcheck("abcdef12", "js", "o/r", "sha1", configs=self.configs, solver=lambda: ("l", "c"),
                            fetch_raw=lambda repo, sha: text, check=check_returning(verdict), is_robot=lambda e: robot)

    def test_the_live_file_is_read_by_sha(self):
        seen = []

        class Resp:
            def __enter__(self):
                return self

            def __exit__(self, *a):
                return False

            def read(self):
                return b"[]"

        def opener(req, timeout):
            seen.append(req.full_url)
            return Resp()
        self.assertEqual(ah.raw_at_sha("hck0n3/Aura-Hi-Res-v2", "0123abc", opener=opener), "[]")
        self.assertEqual(seen, ["https://raw.githubusercontent.com/hck0n3/Aura-Hi-Res-v2/0123abc/player_configs.json"])

    def test_outcomes(self):
        self.write([LIVE, OLD])
        served = pp.render([LIVE, OLD])
        self.assertEqual(self.go(None, pc.FAIL)[0], "postcheck_inconclusive")
        self.assertEqual(self.go(served, pc.PASS)[0], "published")
        self.assertEqual(self.go(served, pc.INCONCLUSIVE)[0], "postcheck_inconclusive")
        self.assertEqual(self.go(served, pc.FAIL, robot=False)[0], "postcheck_inconclusive")
        self.assertEqual(self.read(), [LIVE, OLD], "nothing taken back so far")
        self.assertEqual(self.go(served, pc.FAIL)[0], "reverted")
        self.assertEqual(self.read(), [OLD])


@unittest.skipUnless(shutil.which("openssl"), "openssl not installed")
class SigningTest(Tmp):
    def key(self):
        kp = os.path.join(self.dir, "throwaway.pem")
        subprocess.run(["openssl", "genpkey", "-algorithm", "EC", "-pkeyopt", "ec_paramgen_curve:P-256", "-out", kp], check=True, capture_output=True)
        subprocess.run(["openssl", "pkey", "-in", kp, "-pubout", "-out", kp + ".pub"], check=True, capture_output=True)
        with open(kp, encoding="ascii") as f:
            return f.read(), kp + ".pub"

    def test_signs_the_exact_bytes_as_base64_der_that_openssl_verifies(self):
        self.write([LIVE])
        sig = self.configs + ".sig"
        pem, pub = self.key()
        self.assertTrue(pem.startswith("-----BEGIN PRIVATE KEY-----"), "PKCS8")
        self.assertEqual(ah.sign_or_drop(self.configs, sig, key_pem=pem), "signed")
        with open(sig, "rb") as f:
            raw = f.read()
        self.assertFalse(raw.endswith(b"\n"), "no trailing newline: base64 decoders on the phone are strict")
        der = os.path.join(self.dir, "sig.der")
        with open(der, "wb") as f:
            f.write(base64.b64decode(raw, validate=True))
        ok = subprocess.run(["openssl", "dgst", "-sha256", "-verify", pub, "-signature", der, self.configs], capture_output=True, text=True)
        self.assertEqual(ok.returncode, 0, ok.stdout + ok.stderr)
        with open(self.configs, "a", encoding="utf-8") as f:
            f.write(" ")
        bad = subprocess.run(["openssl", "dgst", "-sha256", "-verify", pub, "-signature", der, self.configs], capture_output=True)
        self.assertNotEqual(bad.returncode, 0, "one changed byte breaks it")

    def test_without_the_key_a_stale_signature_is_dropped(self):
        self.write([LIVE])
        sig = self.configs + ".sig"
        self.assertEqual(ah.sign_or_drop(self.configs, sig, key_pem=""), "unsigned")
        with open(sig, "w") as f:
            f.write("old")
        self.assertEqual(ah.sign_or_drop(self.configs, sig, key_pem=""), "dropped")
        self.assertFalse(os.path.exists(sig))


class TelegramTest(unittest.TestCase):
    def test_every_outcome_has_a_spanish_message_with_the_hash(self):
        for outcome in ("published", "held", "refused", "removed", "reverted", "manual_fail", "recheck_inconclusive", "postcheck_inconclusive"):
            text = ah.message(outcome, "abcdef12", "why", "https://run")
            self.assertIn("abcdef12", text, outcome)
            self.assertIn("Motivo: why", text)
            self.assertTrue(text.endswith("https://run"))
        self.assertIn("APAGADO", ah.message("disabled", "", "", ""))
        self.assertIn("NO publicado", ah.message("held", "h", "", ""))

    def test_one_off_events_always_speak_repeats_once_per_player(self):
        for o in ("published", "removed", "reverted", "postcheck_inconclusive"):
            self.assertEqual(ah.dedupe_key(o, "abcdef12"), "", o)
        self.assertEqual(ah.dedupe_key("held", "abcdef12"), "autoheal-note-held-abcdef12")
        self.assertEqual(ah.dedupe_key("error", "", today="2026-12-14"), "autoheal-note-error-2026-12-14")

    def test_send(self):
        sent = []

        class Resp:
            status = 200

            def __enter__(self):
                return self

            def __exit__(self, *a):
                return False

        def opener(req, timeout):
            sent.append((req.full_url, json.loads(req.data)))
            return Resp()
        self.assertFalse(ah.telegram("hola", "", "1", opener=opener))
        self.assertEqual(sent, [])
        self.assertTrue(ah.telegram("hola", "123:abc\n", " 42 ", opener=opener))
        self.assertEqual(sent, [("https://api.telegram.org/bot123:abc/sendMessage", {"chat_id": "42", "text": "hola"})])


class WorkflowPinTest(unittest.TestCase):
    def test_the_kill_switch_runs_first_and_gates_everything(self):
        with open(os.path.join(ah.ROOT, ".github", "workflows", "player-autoheal.yml"), encoding="utf-8") as f:
            wf = f.read()
        jobs = wf[wf.index("\njobs:\n"):]
        self.assertLess(jobs.index("\n  gate:\n"), jobs.index("\n  autoheal:\n"))
        self.assertIn("AUTOHEAL_ENABLED: ${{ vars.AUTOHEAL_ENABLED }}", wf)
        self.assertIn("    needs: gate\n    if: needs.gate.outputs.enabled != 'false'", wf)
        self.assertIn("AUTOHEAL_ALLOW_INCONCLUSIVE_STREAM: ${{ vars.AUTOHEAL_ALLOW_INCONCLUSIVE_STREAM }}", wf)
        self.assertIn("PLAYER_CONFIG_SIGNING_KEY: ${{ secrets.PLAYER_CONFIG_SIGNING_KEY }}", wf)
        self.assertNotIn("repository_dispatch", wf, "Contents: write token; the Worker uses workflow_dispatch")
        self.assertIn("\n  schedule:\n", wf)
        self.assertIn("\n  workflow_dispatch:\n", wf)


if __name__ == "__main__":
    unittest.main()
