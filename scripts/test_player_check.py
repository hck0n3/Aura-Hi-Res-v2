"""The real check (row 1202): three outcomes, only the EJS comparison can FAIL, the stream check can only PASS or abstain.
No network and no node: every runner is a fake."""
import json
import os
import subprocess
import unittest

import player_check as pc

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
JS = "var p={signatureTimestamp:20795};"
ENTRY = {"hash": "abcdef12", "signatureTimestamp": 20795, "sigJsExpression": "A(1,2,B(3,4,INPUT))", "nJsExpression": "x(INPUT)"}


class FakeRun:
    """Stands in for subprocess.run: `node --version`, the EJS pipe (`node … -`) and player_verify.mjs."""

    def __init__(self, ejs=None, aura=None, load_error=None, ejs_fails=False, node="v22.1.0"):
        self.ejs, self.aura, self.load_error, self.ejs_fails, self.node = ejs, aura, load_error, ejs_fails, node
        self.calls = []

    def __call__(self, args, **kw):
        self.calls.append((args, kw))
        if args[:2] == ["node", "--version"]:
            return subprocess.CompletedProcess(args, 0, self.node + "\n", "")
        if args[-1] == "-":
            if self.ejs_fails:
                return subprocess.CompletedProcess(args, 1, "", "TypeError: a.addOnDisposeCallback is not a function\nNode.js v22")
            data = json.loads(kw["input"].rsplit("(typeof jsc === \"function\" ? jsc : jsc.default)(", 1)[1].rsplit(")));", 1)[0])
            out = {"type": "result", "responses": [
                {"type": "result", "data": {c: self.ejs["n"](c) for c in r["challenges"]}} if r["type"] == "n" and self.ejs.get("n")
                else {"type": "result", "data": {c: self.ejs["sig"](c) for c in r["challenges"]}} if r["type"] == "sig" and self.ejs.get("sig")
                else {"type": "error", "error": "Failed to extract"}
                for r in data["requests"]]}
            return subprocess.CompletedProcess(args, 0, json.dumps(out) + "\n", "")
        with open(args[4], encoding="utf-8") as f:
            inputs = json.load(f)
        answers = None if self.aura is None else {
            "n": {c: self.aura["n"](c) for c in inputs["n"]}, "sig": {c: self.aura["sig"](c) for c in inputs["sig"]}}
        line = {"hash": "abcdef12", "sig": "PASS", "n": "PASS", "loadError": self.load_error, "answers": answers}
        return subprocess.CompletedProcess(args, 0, json.dumps(line) + "\n", "")


REV = {"n": lambda c: c[::-1] + "x", "sig": lambda c: c[::-1]}


class InputsTest(unittest.TestCase):
    def test_inputs_are_many_deterministic_per_player_and_carry_the_real_challenges(self):
        a = pc.challenge_inputs("abcdef12", extra_n=["realN"], extra_sig=["realS", None])
        self.assertEqual(a, pc.challenge_inputs("abcdef12", extra_n=["realN"], extra_sig=["realS", None]))
        self.assertNotEqual(a, pc.challenge_inputs("12345678"))
        self.assertEqual(len(a["n"]), 25)
        self.assertEqual(len(a["sig"]), 13)
        self.assertIn("realN", a["n"])
        self.assertIn("realS", a["sig"])
        self.assertTrue(all(100 <= len(s) <= 112 for s in a["sig"][:12]))

    def test_the_ejs_script_is_the_one_yt_dlp_pipes_to_node_for_both_ejs_shapes(self):
        s = pc.ejs_stdin("var lib = {};", "var jsc = 1;", {"type": "player"})
        self.assertIn("function require(name)", s)
        self.assertIn("Object.assign(globalThis, lib?.lib ?? lib);", s)
        self.assertIn('(typeof jsc === "function" ? jsc : jsc.default)({"type": "player"})', s)
        self.assertLess(s.index("var lib"), s.index("var jsc"))

    def test_the_solver_runs_under_node_s_permission_model_like_yt_dlp(self):
        self.assertEqual(pc.node_permission_flags(FakeRun(node="v22.23.5")), ["--experimental-permission", "--no-warnings=ExperimentalWarning"])
        self.assertEqual(pc.node_permission_flags(FakeRun(node="v24.0.0")), ["--permission"])

    def test_ejs_output_is_read_per_kind(self):
        out, err = pc.parse_ejs_output(json.dumps({"responses": [{"type": "result", "data": {"a": "b"}}, {"type": "error", "error": "x"}]}))
        self.assertEqual(out, {"n": {"a": "b"}, "sig": None})
        self.assertIn("sig", err)
        self.assertEqual(pc.parse_ejs_output("garbage")[0], {"n": None, "sig": None})


class CompareTest(unittest.TestCase):
    EJS = {"n": {"a": "1"}, "sig": {"s": "2"}}

    def test_equal_answers_pass(self):
        self.assertEqual(pc.compare({"n": {"a": "1"}, "sig": {"s": "2"}}, None, self.EJS)[0], pc.PASS)

    def test_a_different_answer_fails_and_so_does_an_expression_that_threw(self):
        self.assertEqual(pc.compare({"n": {"a": "1"}, "sig": {"s": "3"}}, None, self.EJS)[0], pc.FAIL)
        self.assertEqual(pc.compare({"n": {"a": None}, "sig": {"s": "2"}}, None, self.EJS)[0], pc.FAIL)

    def test_nothing_compared_is_inconclusive_never_fail(self):
        self.assertEqual(pc.compare({"n": {"a": "9"}, "sig": {"s": "9"}}, None, {"n": None, "sig": None})[0], pc.INCONCLUSIVE)
        self.assertEqual(pc.compare(None, "SyntaxError", self.EJS)[0], pc.INCONCLUSIVE)

    def test_a_proven_difference_wins_over_an_unchecked_kind(self):
        self.assertEqual(pc.compare({"n": {"a": "x"}, "sig": {"s": "2"}}, None, {"n": {"a": "1"}, "sig": None})[0], pc.FAIL)

    def test_the_b6fad11a_incident_an_entry_from_another_build_disagrees_with_ejs(self):
        """2026-12-11: the entry came from player_es6 while phones load player_ias; on the ias file its answers are not EJS's."""
        run = FakeRun(ejs=REV, aura={"n": lambda c: c + "es6", "sig": lambda c: c[1:] + c[0]})
        verdict, why, _, _ = pc.deterministic_check(JS, ENTRY, pc.challenge_inputs("abcdef12"), __file__, __file__, run=run)
        self.assertEqual(verdict, pc.FAIL, why)


class DeterministicTest(unittest.TestCase):
    def test_the_signature_timestamp_must_be_the_player_s_own(self):
        run = FakeRun(ejs=REV, aura=REV)
        verdict, why, _, _ = pc.deterministic_check(JS, dict(ENTRY, signatureTimestamp=20794), pc.challenge_inputs("x"), __file__, __file__, run=run)
        self.assertEqual(verdict, pc.FAIL)
        self.assertIn("20795", why)
        self.assertEqual(run.calls, [], "decided before running anything")
        verdict, why, _, _ = pc.deterministic_check("no timestamp here", ENTRY, pc.challenge_inputs("x"), __file__, __file__, run=FakeRun(ejs=REV, aura=REV))
        self.assertEqual(verdict, pc.INCONCLUSIVE, why)

    def test_pass_when_the_entry_answers_exactly_like_ejs(self):
        verdict, why, aura, ejs = pc.deterministic_check(JS, ENTRY, pc.challenge_inputs("abcdef12"), __file__, __file__, run=FakeRun(ejs=REV, aura=REV))
        self.assertEqual(verdict, pc.PASS, why)
        self.assertEqual(aura, ejs)

    def test_ejs_that_cannot_solve_the_player_is_inconclusive(self):
        verdict, why, _, _ = pc.deterministic_check(JS, ENTRY, pc.challenge_inputs("x"), __file__, __file__, run=FakeRun(ejs_fails=True, aura=REV))
        self.assertEqual(verdict, pc.INCONCLUSIVE)
        self.assertIn("addOnDisposeCallback", why)

    def test_a_player_that_does_not_load_in_the_verifier_is_inconclusive(self):
        verdict, _, _, _ = pc.deterministic_check(JS, ENTRY, pc.challenge_inputs("x"), __file__, __file__, run=FakeRun(ejs=REV, aura=None, load_error="boom"))
        self.assertEqual(verdict, pc.INCONCLUSIVE)


CIPHER = "s=SIGNATURE&sp=sig&url=https%3A%2F%2Frr1.googlevideo.com%2Fvideoplayback%3Fitag%3D140%26n%3DNNNN%26c%3DTVHTML5"
PLAYER_RESP = {"playabilityStatus": {"status": "OK"}, "streamingData": {"adaptiveFormats": [
    {"mimeType": "video/mp4", "signatureCipher": CIPHER},
    {"mimeType": "audio/mp4; codecs=\"mp4a.40.2\"", "signatureCipher": CIPHER},
]}}


class StreamTest(unittest.TestCase):
    def test_reads_the_cipher_of_an_audio_format(self):
        f = pc.cipher_audio_format(PLAYER_RESP)
        self.assertEqual((f["s"], f["sp"], f["n"]), ("SIGNATURE", "sig", "NNNN"))
        self.assertIsNone(pc.cipher_audio_format({"streamingData": {"adaptiveFormats": [{"mimeType": "audio/mp4", "url": "u"}]}}))

    def test_the_answers_go_where_the_app_puts_them(self):
        ch = {"url": "https://h/videoplayback?itag=140&n=NNNN&c=TVHTML5", "s": "S", "sp": "sig", "n": "NNNN"}
        url = pc.build_url(ch, "DECIPHERED", "NEWN")
        self.assertIn("n=NEWN", url)
        self.assertNotIn("n=NNNN", url)
        self.assertTrue(url.endswith("&sig=DECIPHERED"))

    def test_audio_means_206_and_audio_bytes(self):
        self.assertTrue(pc.is_audio(206, "audio/mp4", b"\x00\x00\x00\x18ftypdash"))
        self.assertTrue(pc.is_audio(206, "application/octet-stream", b"\x1aE\xdf\xa3...."))
        self.assertFalse(pc.is_audio(200, "audio/mp4", b"\x00\x00\x00\x18ftyp"))
        self.assertFalse(pc.is_audio(403, "", b""))
        self.assertFalse(pc.is_audio(206, "text/html", b"<html>"))

    def test_challenges_skip_unplayable_videos_and_notes_carry_no_titles(self):
        def request(vid, sts, client):
            if vid == "bad":
                return {"playabilityStatus": {"status": "LOGIN_REQUIRED", "reason": "Sign in"}}
            if vid == "down":
                raise OSError("x")
            return PLAYER_RESP
        found, notes = pc.stream_challenges(20795, {}, videos=("ok", "bad", "down"), request=request)
        self.assertEqual([c["video"] for c in found], ["ok"])
        self.assertEqual(notes, ["bad: no ciphered audio (status LOGIN_REQUIRED)", "down: player request failed (OSError)"])

    def _ch(self, vid):
        return {"video": vid, "url": "https://h/videoplayback?n=N" + vid, "s": "S" + vid, "sp": "sig", "n": "N" + vid}

    def _answers(self, vids, suffix=""):
        return {"n": {"N" + v: "n" + v + suffix for v in vids}, "sig": {"S" + v: "s" + v + suffix for v in vids}}

    def test_two_songs_that_play_pass(self):
        vids = ["a", "b", "c"]
        got = []
        def get(url, ua):
            got.append(url)
            return 206, "audio/webm", b"\x1aE\xdf\xa3"
        verdict, why = pc.stream_check([self._ch(v) for v in vids], self._answers(vids), self._answers(vids), "UA", get=get)
        self.assertEqual(verdict, pc.PASS, why)
        self.assertEqual(len(got), 2, "stops once two songs played")

    def test_a_runner_youtube_refuses_is_inconclusive_never_fail(self):
        vids = ["a", "b"]
        verdict, why = pc.stream_check([self._ch(v) for v in vids], self._answers(vids), self._answers(vids), "UA", get=lambda u, ua: (403, "", b""))
        self.assertEqual(verdict, pc.INCONCLUSIVE)
        self.assertIn("control failed too", why)

    def test_the_entry_refused_while_the_ejs_control_plays_is_still_not_a_stream_fail(self):
        vids = ["a", "b"]
        def get(url, ua):
            return (206, "audio/mp4", b"\x00\x00\x00\x18ftyp") if "ejs" in url else (403, "", b"")
        verdict, why = pc.stream_check([self._ch(v) for v in vids], self._answers(vids), self._answers(vids, "ejs"), "UA", get=get)
        self.assertEqual(verdict, pc.INCONCLUSIVE)
        self.assertIn("EJS control played", why)


class DecisionTest(unittest.TestCase):
    def test_both_must_pass_unless_the_owner_accepts_ejs_alone(self):
        self.assertEqual(pc.decide(pc.PASS, pc.PASS), "publish")
        self.assertEqual(pc.decide(pc.PASS, pc.INCONCLUSIVE), "held")
        self.assertEqual(pc.decide(pc.PASS, pc.INCONCLUSIVE, allow_inconclusive_stream=True), "publish")
        self.assertEqual(pc.decide(pc.FAIL, pc.PASS, True), "refused")
        self.assertEqual(pc.decide(pc.INCONCLUSIVE, pc.PASS, True), "held")

    def test_full_check_feeds_the_real_challenges_to_ejs_and_never_streams_after_a_fail(self):
        run = FakeRun(ejs=REV, aura={"n": lambda c: "wrong", "sig": REV["sig"]})
        streamed = []
        ch = [{"video": "a", "url": "https://h/v?n=REALN", "s": "REALS", "sp": "sig", "n": "REALN"}]
        res = pc.full_check("abcdef12", JS, ENTRY, __file__, __file__, client={"userAgent": "UA"},
                            challenges_fn=lambda sts, client: (ch, []), run=run, get=lambda u, ua: streamed.append(u))
        self.assertEqual(res[:2], ("refused", pc.FAIL))
        self.assertEqual(streamed, [])
        ejs_input = next(kw["input"] for args, kw in run.calls if args[-1] == "-")
        self.assertIn("REALN", ejs_input)
        self.assertIn("REALS", ejs_input)

    def test_full_check_holds_when_no_song_can_be_tried(self):
        res = pc.full_check("abcdef12", JS, ENTRY, __file__, __file__, client={"userAgent": "UA"},
                            challenges_fn=lambda sts, client: ([], ["a: player request failed (URLError)"]), run=FakeRun(ejs=REV, aura=REV))
        self.assertEqual(res[0], "held")
        self.assertEqual(res[1], pc.PASS)
        self.assertEqual(res[3], pc.INCONCLUSIVE)


class NeverGuessedTest(unittest.TestCase):
    def test_the_stream_client_is_the_app_s_own_persona(self):
        c = pc.client_from_kotlin()
        self.assertEqual(c["clientName"], "TVHTML5")
        for k in ("clientVersion", "clientId", "userAgent", "osName", "deviceMake", "deviceModel"):
            self.assertTrue(c.get(k), k)

    def test_the_videos_are_ids_this_repository_s_tests_already_use(self):
        corpus = []
        for base in (os.path.join(ROOT, "app", "src", "test"),):
            for d, _, files in os.walk(base):
                for n in files:
                    with open(os.path.join(d, n), encoding="utf-8", errors="replace") as f:
                        corpus.append(f.read())
        text = "\n".join(corpus)
        for vid in pc.STREAM_VIDEOS:
            self.assertIn(vid, text, vid)
        self.assertGreaterEqual(len(pc.STREAM_VIDEOS), pc.STREAM_PASSES_NEEDED)

    def test_the_reference_ejs_is_pinned_by_hash(self):
        with open(os.path.join(ROOT, "scripts", "verify", "ejs-reference.txt"), encoding="utf-8") as f:
            pins = [l for l in f.read().splitlines() if l.strip() and not l.startswith("#")]
        self.assertEqual(len(pins), 1)
        self.assertRegex(pins[0], r"^yt-dlp-ejs==\d+\.\d+\.\d+ --hash=sha256:[0-9a-f]{64}$")


if __name__ == "__main__":
    unittest.main()
