// node --test docs/worker/edge/test  (runs the Worker for real on workerd via Miniflare)
import { test, before, after } from "node:test";
import assert from "node:assert/strict";
import { Miniflare } from "miniflare";
import { webcrypto as c } from "node:crypto";
import { fileURLToPath } from "node:url";
import path from "node:path";
import worker, { triggerAutoheal, reportAutoheal, appJwt, appKeyPkcs8, extractPlayerId, sanitizeConfig, watchYoutube, sendAlert, artistTags, normalizeArtist, sanitizeCanvas, canvasGet, canvasPut, validCanvasKey, askGet, askPut, sanitizeAsk, validAskKey, backupPut, backupGet, backupList, backupDelete, sanitizeJudge, judgeMessages, parseJudge, judgeRun, aiText, FLAGS } from "../src/index.js";

const here = path.dirname(fileURLToPath(import.meta.url));
const b64 = (buf) => Buffer.from(buf).toString("base64");
let mf, pub, kv;
const ADMIN = "admin-token-for-tests";

before(async () => {
  const pair = await c.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, ["sign", "verify"]);
  pub = pair.publicKey;
  mf = new Miniflare({
    modules: true,
    scriptPath: path.join(here, "../src/index.js"),
    compatibilityDate: "2024-11-01",
    kvNamespaces: ["EDGE"],
    bindings: { SIGNING_KEY: b64(await c.subtle.exportKey("pkcs8", pair.privateKey)), ADMIN_TOKEN: ADMIN },
  });
  kv = await mf.getKVNamespace("EDGE");
});
after(async () => mf.dispose());

const put = (body, token = ADMIN) =>
  mf.dispatchFetch("http://x/v1/admin/config", { method: "PUT", headers: { authorization: "Bearer " + token }, body: JSON.stringify(body) });

test("no config yet → 404 (the app then keeps every default)", async () => {
  assert.equal((await mf.dispatchFetch("http://x/v1/config")).status, 404);
});

test("only the admin can set the config", async () => {
  assert.equal((await put({ flags: { letras: false } }, "wrong")).status, 403);
  assert.equal((await mf.dispatchFetch("http://x/v1/admin/config", { method: "PUT", body: "{}" })).status, 403);
});

test("the config is signed and the signature verifies with the public key (as the app does)", async () => {
  const r = await put({ flags: { letras: false, inventada: false, cola_inteligente: "no" }, notice: { id: "n1", titulo: "Hola", texto: "Mantenimiento", hasta: 0 } });
  assert.equal(r.status, 200);
  const got = await (await mf.dispatchFetch("http://x/v1/config")).json();
  const ok = await c.subtle.verify({ name: "ECDSA", hash: "SHA-256" }, pub, Buffer.from(got.sig, "base64"), new TextEncoder().encode(got.payload));
  assert.ok(ok, "signature verifies");
  const cfg = JSON.parse(got.payload);
  assert.deepEqual(cfg.flags, { letras: false }, "unknown flags and non-booleans are dropped");
  assert.equal(cfg.notice.id, "n1");
  const tampered = got.payload.replace("false", "true");
  assert.ok(!(await c.subtle.verify({ name: "ECDSA", hash: "SHA-256" }, pub, Buffer.from(got.sig, "base64"), new TextEncoder().encode(tampered))), "a changed payload fails");
});

test("ETag: an unchanged config answers 304", async () => {
  const first = await mf.dispatchFetch("http://x/v1/config");
  const etag = first.headers.get("etag");
  const again = await mf.dispatchFetch("http://x/v1/config", { headers: { "if-none-match": etag } });
  assert.equal(again.status, 304);
});

test("playback and the licence have no flag", () => {
  for (const f of FLAGS) assert.ok(!/reproduc|playback|licen|licens|play/.test(f), f);
  assert.deepEqual(sanitizeConfig({ flags: { playback: false, license: false } }).flags, {});
});

test("diag: stores a log, returns a code, only the admin reads it", async () => {
  const log = "10-30 06:28:33 I/App: something\n".repeat(5);
  const r = await mf.dispatchFetch("http://x/v1/diag", { method: "POST", body: log });
  assert.equal(r.status, 200);
  const { code } = await r.json();
  assert.match(code, /^[A-Z2-9]{8}$/);
  assert.equal((await mf.dispatchFetch("http://x/v1/diag/" + code)).status, 403);
  const read = await mf.dispatchFetch("http://x/v1/diag/" + code, { headers: { authorization: "Bearer " + ADMIN } });
  assert.equal(await read.text(), log);
});

test("diag: too big and too many are refused", async () => {
  const big = await mf.dispatchFetch("http://x/v1/diag", { method: "POST", body: "x".repeat(1024 * 1024 + 5) });
  assert.equal(big.status, 413);
  const codes = [];
  for (let i = 0; i < 8; i++) codes.push((await mf.dispatchFetch("http://x/v1/diag", { method: "POST", body: "log line number " + i })).status);
  assert.ok(codes.includes(429), "rate limit kicks in: " + codes);
});

test("watcher: first run stores, same id is silent, a new id alerts once", async () => {
  const env = { EDGE: { m: new Map(), async get(k) { return this.m.get(k) ?? null; }, async put(k, v) { this.m.set(k, v); } } };
  const page = (id) => ({ ok: true, text: async () => `x https://www.youtube.com/s/player/${id}/player_ias.vflset/en_US/base.js y` });
  let alerts = 0;
  const notify = async () => { alerts++; return true; };
  assert.equal(await watchYoutube(env, async () => page("aaaaaaaa"), notify), "first");
  assert.equal(await watchYoutube(env, async () => page("aaaaaaaa"), notify), "unchanged");
  assert.equal(await watchYoutube(env, async () => page("bbbbbbbb"), notify), "changed");
  assert.equal(await watchYoutube(env, async () => page("bbbbbbbb"), notify), "unchanged");
  assert.equal(alerts, 1);
});

test("watcher: a failed alert is retried, an unreachable page is not a change", async () => {
  const env = { EDGE: { m: new Map([["yt:player", "aaaaaaaa"]]), async get(k) { return this.m.get(k) ?? null; }, async put(k, v) { this.m.set(k, v); } } };
  const page = { ok: true, text: async () => "https://www.youtube.com/s/player/cccccccc/base.js" };
  assert.equal(await watchYoutube(env, async () => page, async () => false), "changed");
  assert.equal(env.EDGE.m.get("yt:player"), "aaaaaaaa", "kept so the next run alerts again");
  assert.equal(await watchYoutube(env, async () => { throw new Error("down"); }, async () => true), "unreachable");
  assert.equal(extractPlayerId("nothing"), null);
});

test("autoheal trigger: without GH_DISPATCH_TOKEN nothing is sent", async () => {
  let calls = 0;
  assert.equal(await triggerAutoheal({}, async () => { calls++; return { status: 204 }; }), "skipped");
  assert.equal(await triggerAutoheal({ GH_DISPATCH_TOKEN: "  \n" }, async () => { calls++; return { status: 204 }; }), "skipped");
  assert.equal(calls, 0);
});

test("autoheal trigger: workflow_dispatch of player-autoheal.yml on main, token trimmed, fixed input only", async () => {
  let seen;
  const fakeFetch = async (url, init) => { seen = { url, init, body: JSON.parse(init.body) }; return { status: 204 }; };
  assert.equal(await triggerAutoheal({ GH_DISPATCH_TOKEN: "github_pat_x\r\n" }, fakeFetch), "dispatched");
  assert.equal(seen.url, "https://api.github.com/repos/hck0n3/Aura-Hi-Res-v2/actions/workflows/player-autoheal.yml/dispatches");
  assert.equal(seen.init.method, "POST");
  assert.equal(seen.init.headers.authorization, "Bearer github_pat_x");
  assert.equal(seen.init.headers.accept, "application/vnd.github+json");
  assert.ok(seen.init.headers["user-agent"], "GitHub refuses API calls without a User-Agent");
  assert.deepEqual(seen.body, { ref: "main", inputs: { source: "cloudflare" } });
});

test("autoheal trigger: a refusal or a dead network is reported, never thrown", async () => {
  assert.equal(await triggerAutoheal({ GH_DISPATCH_TOKEN: "t" }, async () => ({ status: 403 })), "failed:403");
  assert.equal(await triggerAutoheal({ GH_DISPATCH_TOKEN: "t" }, async () => { throw new Error("down"); }), "failed:network");
});

// A throwaway RSA key made for the test only, in both PEM shapes GitHub and openssl produce.
const { generateKeyPairSync, createVerify } = await import("node:crypto");
const rsa = generateKeyPairSync("rsa", { modulusLength: 2048 });
const PKCS1 = rsa.privateKey.export({ type: "pkcs1", format: "pem" });
const PKCS8 = rsa.privateKey.export({ type: "pkcs8", format: "pem" });

function verifyJwt(jwt) {
  const [h, p, s] = jwt.split(".");
  const v = createVerify("RSA-SHA256");
  v.update(`${h}.${p}`);
  const fromUrl = (x) => Buffer.from(x.replace(/-/g, "+").replace(/_/g, "/"), "base64");
  return { ok: v.verify(rsa.publicKey, fromUrl(s)), header: JSON.parse(fromUrl(h)), payload: JSON.parse(fromUrl(p)) };
}

test("GitHub App: the JWT is RS256, verifies with the App's public key, lives under 10 minutes, PKCS#1 or PKCS#8", async () => {
  assert.deepEqual(Buffer.from(appKeyPkcs8(PKCS1)), rsa.privateKey.export({ type: "pkcs8", format: "der" }), "PKCS#1 wrapped exactly");
  for (const pem of [PKCS1, PKCS8, PKCS1.replace(/\n/g, "\\n"), `  ${PKCS8}\r\n`]) {
    const { ok, header, payload } = verifyJwt(await appJwt(" 123456 \n", pem, 1_800_000_000));
    assert.ok(ok, "signature verifies");
    assert.deepEqual(header, { alg: "RS256", typ: "JWT" });
    assert.deepEqual(payload, { iat: 1_800_000_000 - 60, exp: 1_800_000_000 + 540, iss: "123456" });
  }
  assert.throws(() => appKeyPkcs8("not a key"));
});

function githubApp({ installationStatus = 200, tokenStatus = 201, dispatchStatus = 204 } = {}) {
  const calls = [];
  const doFetch = async (url, init = {}) => {
    calls.push({ url, init });
    if (url.endsWith("/installation")) return { status: installationStatus, json: async () => ({ id: 777 }) };
    if (url.endsWith("/access_tokens")) return { status: tokenStatus, json: async () => ({ token: "ghs_minted" }) };
    return { status: dispatchStatus };
  };
  return { calls, doFetch };
}

test("GitHub App: mints a one-repo Actions-only token for this run, then dispatches with it (preferred over the PAT)", async () => {
  const { calls, doFetch } = githubApp();
  const env = { GH_APP_ID: "123456", GH_APP_PRIVATE_KEY: PKCS1, GH_DISPATCH_TOKEN: "github_pat_never_used" };
  assert.equal(await triggerAutoheal(env, doFetch), "dispatched");
  assert.deepEqual(calls.map((c) => c.url), [
    "https://api.github.com/repos/hck0n3/Aura-Hi-Res-v2/installation",
    "https://api.github.com/app/installations/777/access_tokens",
    "https://api.github.com/repos/hck0n3/Aura-Hi-Res-v2/actions/workflows/player-autoheal.yml/dispatches",
  ]);
  assert.ok(verifyJwt(calls[0].init.headers.authorization.slice(7)).ok, "the App authenticates with its JWT");
  assert.equal(calls[1].init.method, "POST");
  assert.deepEqual(JSON.parse(calls[1].init.body), { repositories: ["Aura-Hi-Res-v2"], permissions: { actions: "write" } });
  assert.equal(calls[2].init.headers.authorization, "Bearer ghs_minted");
  assert.deepEqual(JSON.parse(calls[2].init.body), { ref: "main", inputs: { source: "cloudflare" } });
  for (const c of calls) assert.ok(c.init.headers["user-agent"]);

  const known = githubApp();
  assert.equal(await triggerAutoheal({ ...env, GH_APP_INSTALLATION_ID: "42" }, known.doFetch), "dispatched");
  assert.equal(known.calls[0].url, "https://api.github.com/app/installations/42/access_tokens", "no lookup when the id is given");
});

test("GitHub App: every way it can fail is a result, never a throw", async () => {
  const env = { GH_APP_ID: "1", GH_APP_PRIVATE_KEY: PKCS8 };
  assert.equal(await triggerAutoheal({ ...env, GH_APP_PRIVATE_KEY: "garbage" }, githubApp().doFetch), "failed:app-key");
  assert.equal(await triggerAutoheal(env, githubApp({ installationStatus: 404 }).doFetch), "failed:app-404");
  assert.equal(await triggerAutoheal(env, githubApp({ tokenStatus: 401 }).doFetch), "failed:app-401");
  assert.equal(await triggerAutoheal(env, githubApp({ dispatchStatus: 403 }).doFetch), "failed:403");
  assert.equal(await triggerAutoheal(env, async () => { throw new Error("down"); }), "failed:network");
});

test("autoheal report: a failure is kept in KV, the owner hears once a day and only about what needs him", async () => {
  const env = memEnv();
  const sent = [];
  const notify = async (_env, subject, text) => { sent.push({ subject, text }); return true; };
  const day1 = Date.parse("2026-12-14T10:00:00Z");
  assert.equal(await reportAutoheal(env, "dispatched", notify, day1), "ok");
  assert.equal(await reportAutoheal(env, "skipped", notify, day1), "ok");
  assert.equal(env.EDGE.m.size, 0, "nothing written while all is well");
  assert.equal(await reportAutoheal(env, "failed:network", notify, day1), "recorded", "a network blip is not the owner's problem");
  assert.equal(await reportAutoheal(env, "failed:502", notify, day1), "recorded");
  assert.equal(sent.length, 0);
  assert.deepEqual(JSON.parse(env.EDGE.m.get("autoheal:last-failure")), { result: "failed:502", at: "2026-12-14T10:00:00.000Z" });
  assert.equal(await reportAutoheal(env, "failed:401", notify, day1), "alerted");
  assert.equal(await reportAutoheal(env, "failed:403", notify, day1 + 1800e3), "recorded", "once a day");
  assert.equal(await reportAutoheal(env, "failed:app-key", notify, day1 + 86400e3), "alerted", "next day again");
  assert.equal(sent.length, 2);
  assert.match(sent[0].text, /failed:401/);
  assert.doesNotMatch(sent.map((x) => x.text).join(" "), /ghs_|github_pat_|BEGIN/, "never a secret in the alert");

  const failing = memEnv();
  assert.equal(await reportAutoheal(failing, "failed:404", async () => false, day1), "recorded");
  assert.equal(failing.EDGE.m.get("autoheal:alerted:2026-12-14"), undefined, "a lost alert is retried by the next run");
  const broken = { EDGE: { async get() { throw new Error("kv"); }, async put() { throw new Error("kv"); } } };
  assert.equal(await reportAutoheal(broken, "failed:401", notify, day1), "recorded", "never throws");
});

test("autoheal trigger: the workflow it starts accepts exactly that dispatch (GitHub answers 422 to an unknown input)", async () => {
  const { readFileSync } = await import("node:fs");
  const wf = readFileSync(path.join(here, "../../../../.github/workflows/player-autoheal.yml"), "utf8");
  assert.match(wf, /\n  workflow_dispatch:\n    inputs:\n      source:\n/);
  assert.match(wf, /\n  schedule:\n/, "GitHub's own schedule stays as a backup");
});

test("cron: the YouTube watcher still runs, and the trigger runs next to it", async () => {
  const realFetch = globalThis.fetch;
  const urls = [];
  globalThis.fetch = async (url) => {
    urls.push(String(url));
    if (String(url).startsWith("https://api.github.com/")) return new Response(null, { status: 204 });
    return new Response("x https://www.youtube.com/s/player/aaaaaaaa/player_ias.vflset/en_US/base.js y", { status: 200 });
  };
  try {
    for (const [extra, github] of [[{}, 0], [{ GH_DISPATCH_TOKEN: "t" }, 1], [{ GH_APP_ID: "1", GH_APP_PRIVATE_KEY: "garbage" }, 0]]) {
      urls.length = 0;
      const env = memEnv(extra);
      const pending = [];
      await worker.scheduled({ cron: "*/30 * * * *" }, env, { waitUntil: (p) => pending.push(p) });
      await Promise.all(pending);
      assert.equal(env.EDGE.m.get("yt:player"), "aaaaaaaa", "watcher stored the player");
      assert.equal(urls.filter((u) => u.startsWith("https://api.github.com/")).length, github);
      assert.ok(urls.includes("https://www.youtube.com/iframe_api"));
    }
    // A refused dispatch is reported through the watcher's channel (Telegram here), and the cron still never throws.
    globalThis.fetch = async (url) => {
      urls.push(String(url));
      if (String(url).startsWith("https://api.github.com/")) return new Response(null, { status: 401 });
      if (String(url).startsWith("https://api.telegram.org/")) return new Response("{}", { status: 200 });
      return new Response("x https://www.youtube.com/s/player/aaaaaaaa/player_ias.vflset/en_US/base.js y", { status: 200 });
    };
    urls.length = 0;
    const env = memEnv({ GH_DISPATCH_TOKEN: "t", TELEGRAM_TOKEN: "1:a", TELEGRAM_CHAT: "2" });
    const pending = [];
    await worker.scheduled({ cron: "*/30 * * * *" }, env, { waitUntil: (p) => pending.push(p) });
    await Promise.all(pending);
    assert.equal(urls.filter((u) => u.startsWith("https://api.telegram.org/")).length, 1);
    assert.ok(env.EDGE.m.get("autoheal:last-failure"));
  } finally {
    globalThis.fetch = realFetch;
  }
});

test("/v1/pubkey returns exactly the public key that verifies the signatures", async () => {
  const { publicKey } = await (await mf.dispatchFetch("http://x/v1/pubkey")).json();
  assert.equal(publicKey, Buffer.from(await c.subtle.exportKey("spki", pub)).toString("base64"));
  await put({ flags: { letras: true } });
  const got = await (await mf.dispatchFetch("http://x/v1/config")).json();
  const key = await c.subtle.importKey("spki", Buffer.from(publicKey, "base64"), { name: "ECDSA", namedCurve: "P-256" }, false, ["verify"]);
  assert.ok(await c.subtle.verify({ name: "ECDSA", hash: "SHA-256" }, key, Buffer.from(got.sig, "base64"), new TextEncoder().encode(got.payload)));
});

test("alert through ntfy: topic in the URL, e-mail header, ASCII title; nothing configured = false", async () => {
  let seen;
  const fakeFetch = async (url, init) => { seen = { url, init }; return { ok: true }; };
  assert.equal(await sendAlert({}, "YouTube cambió su reproductor", "x", fakeFetch), false);
  assert.equal(await sendAlert({ NTFY_TOPIC: "secreto-largo" }, "YouTube cambió su reproductor", "Antes: a", fakeFetch), true);
  assert.equal(seen.url, "https://ntfy.sh/secreto-largo");
  assert.equal(seen.init.headers.Email, "aurahires@gmail.com");
  assert.equal(seen.init.headers.Title, "YouTube cambio su reproductor");
  assert.equal(await sendAlert({ NTFY_TOPIC: "t" }, "s", "x", async () => ({ ok: false })), false);
});

test("the test-alert route is admin only", async () => {
  assert.equal((await mf.dispatchFetch("http://x/v1/admin/test-alert", { method: "POST" })).status, 403);
  const r = await mf.dispatchFetch("http://x/v1/admin/test-alert", { method: "POST", headers: { authorization: "Bearer " + ADMIN } });
  assert.deepEqual(await r.json(), { sent: false, telegramSet: false, ntfyTopicSet: false, emailBindingSet: false });
});

test("alert through Telegram: bot URL, chat id, text; it wins over ntfy", async () => {
  let seen;
  const fakeFetch = async (url, init) => { seen = { url, body: JSON.parse(init.body) }; return { ok: true, status: 200 }; };
  const info = {};
  assert.equal(await sendAlert({ TELEGRAM_TOKEN: "123:abc", TELEGRAM_CHAT: "42", NTFY_TOPIC: "t" }, "Asunto", "Cuerpo", fakeFetch, info), true);
  assert.equal(seen.url, "https://api.telegram.org/bot123:abc/sendMessage");
  assert.equal(seen.body.chat_id, "42");
  assert.match(seen.body.text, /Asunto/);
  assert.equal(info.telegramStatus, 200);
  assert.equal(await sendAlert({ TELEGRAM_TOKEN: "x", TELEGRAM_CHAT: "1" }, "s", "b", async () => ({ ok: false, status: 401 })), false);
});

test("secrets with a trailing line break (PowerShell pipe) still build a clean URL", async () => {
  let seen;
  const fakeFetch = async (url, init) => { seen = { url, body: JSON.parse(init.body) }; return { ok: true, status: 200 }; };
  assert.equal(await sendAlert({ TELEGRAM_TOKEN: "123:abc\r\n", TELEGRAM_CHAT: "42\r\n" }, "A", "B", fakeFetch), true);
  assert.equal(seen.url, "https://api.telegram.org/bot123:abc/sendMessage");
  assert.equal(seen.body.chat_id, "42");
});

function memEnv(extra = {}) {
  const m = new Map();
  return { EDGE: { m, async get(k) { return m.get(k) ?? null; }, async put(k, v) { m.set(k, v); } }, LASTFM_KEY: "k", ...extra };
}
const lastfm = (tags) => async () => ({ status: 200, json: async () => ({ toptags: { tag: tags } }) });

test("tags: one Last.fm lookup per artist for everyone, then straight from KV", async () => {
  const env = memEnv();
  let calls = 0;
  const f = async (...a) => { calls++; return lastfm([{ name: "cumbia", count: 100 }, { name: "latin", count: "55" }])(...a); };
  const first = await artistTags(env, "  Los  Ángeles Azules ", f);
  assert.equal(first.status, 200);
  assert.deepEqual(first.body.tags, [["cumbia", 100], ["latin", 55]]);
  const again = await artistTags(env, "los ángeles azules", f);
  assert.deepEqual(again.body, first.body);
  assert.equal(calls, 1);
  assert.equal(normalizeArtist("  A   B "), "a b");
});

test("tags: a definitive miss is stored, a failure is not, no key / no name are refused", async () => {
  const env = memEnv();
  const notFound = async () => ({ status: 200, json: async () => ({ error: 6, message: "not found" }) });
  assert.deepEqual((await artistTags(env, "nadie", notFound)).body, { tags: [] });
  assert.ok(env.EDGE.m.has("tags:nadie"));
  const outage = async () => ({ status: 503, json: async () => ({}) });
  assert.equal((await artistTags(env, "otro", outage)).status, 502);
  assert.ok(!env.EDGE.m.has("tags:otro"));
  const transient = async () => ({ status: 200, json: async () => ({ error: 29 }) });
  assert.equal((await artistTags(env, "otro", transient)).status, 502);
  assert.equal((await artistTags(memEnv({ LASTFM_KEY: undefined }), "x", outage)).status, 503);
  assert.equal((await artistTags(env, "   ", outage)).status, 400);
});

test("tags: the hourly budget of lookups protects Last.fm and the KV writes", async () => {
  const env = memEnv();
  const f = lastfm([{ name: "rock", count: 1 }]);
  let last;
  for (let i = 0; i < 205; i++) last = await artistTags(env, "artista " + i, f);
  assert.equal(last.status, 429);
});

test("tags route answers JSON and never leaks the key", async () => {
  const r = await mf.dispatchFetch("http://x/v1/tags?artist=");
  assert.equal(r.status, 400);
  const body = await (await mf.dispatchFetch("http://x/v1/tags?artist=abc")).text();
  assert.ok(!/api_key|LASTFM/i.test(body));
});

const goodArt = { name: "Abbey Road", artist: "The Beatles", albumName: "Abbey Road", animated: "https://mvod.itunes.apple.com/x/y.m3u8", static: "https://is1-ssl.mzstatic.com/a.jpg" };
const goodKey = "al|thebeatles|abbeyroad";

test("canvas: a cover about the key, on a known host, is shared once and served to others", async () => {
  const env = memEnv();
  assert.equal((await canvasGet(env, goodKey)).status, 404);
  assert.deepEqual((await canvasPut(env, goodKey, goodArt)).body, { stored: true });
  assert.deepEqual((await canvasPut(env, goodKey, { ...goodArt, animated: "https://a.mzstatic.com/other.m3u8" })).body, { stored: false });
  const got = await canvasGet(env, goodKey);
  assert.equal(got.status, 200);
  assert.equal(got.body.artwork.animated, goodArt.animated);
});

test("canvas: nothing is shared that could hurt the next listener", () => {
  assert.ok(sanitizeCanvas(goodKey, goodArt));
  assert.equal(sanitizeCanvas(goodKey, { ...goodArt, animated: "http://mvod.itunes.apple.com/x.m3u8" }), null, "plain http");
  assert.equal(sanitizeCanvas(goodKey, { ...goodArt, animated: "https://evil.example.com/x.mp4" }), null, "unknown host");
  assert.equal(sanitizeCanvas(goodKey, { ...goodArt, animated: "https://apple.com.evil.io/x.mp4" }), null, "look-alike host");
  assert.equal(sanitizeCanvas(goodKey, { ...goodArt, artist: "Someone Else" }), null, "another artist's cover under this key");
  assert.equal(sanitizeCanvas(goodKey, { ...goodArt, albumName: "Let It Be", name: "Let It Be" }), null, "another album's cover");
  assert.equal(sanitizeCanvas(goodKey, { ...goodArt, animated: undefined }), null, "nothing animated to share");
  assert.equal(sanitizeCanvas("al|x", goodArt), null);
  assert.ok(!validCanvasKey("al|" + "a".repeat(200) + "|b"));
});

test("canvas: routes answer, refuse junk and respect the write budget", async () => {
  const miss = await mf.dispatchFetch("http://x/v1/canvas?k=" + encodeURIComponent("al|nadie|nada"));
  assert.equal(miss.status, 404);
  const bad = await mf.dispatchFetch("http://x/v1/canvas", { method: "PUT", body: JSON.stringify({ k: goodKey, artwork: { ...goodArt, animated: "https://evil.example.com/x" } }) });
  assert.equal(bad.status, 400);
  const env = memEnv();
  let last;
  for (let i = 0; i < 305; i++) last = await canvasPut(env, `al|artista${i}|album${i}`, { artist: "artista" + i, albumName: "album" + i, animated: "https://a.mzstatic.com/" + i + ".m3u8" });
  assert.equal(last.status, 429);
});

const bkId = "a".repeat(64);
const bkBytes = (tag) => new TextEncoder().encode("AURAB1" + tag.padEnd(60, "x")).buffer;
function r2Mock() {
  const m = new Map();
  return { m, async put(k, v) { m.set(k, v); }, async get(k) { return m.has(k) ? { arrayBuffer: async () => m.get(k) } : null; }, async delete(k) { m.delete(k); } };
}
function kvEnv() {
  const env = memEnv();
  const raw = env.EDGE;
  raw.get = async (k, type) => raw.m.get(k) ?? null; // arrayBuffer reads come back as stored
  raw.delete = async (k) => { raw.m.delete(k); };
  return env;
}

for (const [label, make] of [["KV", () => kvEnv()], ["R2", () => ({ ...kvEnv(), BACKUPS: r2Mock() })]]) {
  test(`backup (${label}): stores, keeps the last 3 and drops older ones for good`, async () => {
    const env = make();
    for (const tag of ["uno", "dos", "tres", "cuatro"]) assert.equal((await backupPut(env, bkId, bkBytes(tag))).status, 200);
    const list = (await backupList(env, bkId)).body.copies;
    assert.deepEqual(list.map((e) => e.n), [4, 3, 2]);
    const store = env.BACKUPS ? env.BACKUPS.m : env.EDGE.m;
    assert.ok(![...store.keys()].some((k) => k === `bk:${bkId}:1`), "the oldest copy is gone");
    const latest = await backupGet(env, bkId);
    assert.match(new TextDecoder().decode(latest.bytes), /^AURAB1cuatro/);
    assert.match(new TextDecoder().decode((await backupGet(env, bkId, 3)).bytes), /^AURAB1tres/);
    assert.equal((await backupDelete(env, bkId)).status, 200);
    assert.equal((await backupGet(env, bkId)).status, 404);
  });
}

test("backup: only Aura-shaped, bounded, well-addressed copies", async () => {
  const env = kvEnv();
  assert.equal((await backupPut(env, "short", bkBytes("a"))).status, 400);
  assert.equal((await backupPut(env, bkId, new TextEncoder().encode("PK-not-aura-" + "x".repeat(80)).buffer)).status, 400);
  assert.equal((await backupPut(env, bkId, new ArrayBuffer(10))).status, 400);
  assert.equal((await backupPut(env, bkId, new ArrayBuffer(25 * 1024 * 1024))).status, 413);
  assert.equal((await backupGet(env, "b".repeat(64))).status, 404);
});

test("backup: the write budget protects KV", async () => {
  const env = kvEnv();
  let last;
  for (let i = 0; i < 62; i++) last = await backupPut(env, bkId, bkBytes("n" + i));
  assert.equal(last.status, 429);
});

test("backup route: end to end on workerd", async () => {
  const id = "c".repeat(64);
  const body = new TextEncoder().encode("AURAB1" + "z".repeat(80));
  const put = await mf.dispatchFetch("http://x/v1/backup/" + id, { method: "PUT", body });
  assert.equal(put.status, 200);
  const got = await mf.dispatchFetch("http://x/v1/backup/" + id);
  assert.equal(got.status, 200);
  assert.equal(Buffer.from(await got.arrayBuffer()).toString(), Buffer.from(body).toString());
  const list = await (await mf.dispatchFetch("http://x/v1/backup/" + id + "/list")).json();
  assert.equal(list.copies.length, 1);
  assert.equal((await mf.dispatchFetch("http://x/v1/backup/" + id, { method: "DELETE" })).status, 200);
  assert.equal((await mf.dispatchFetch("http://x/v1/backup/not-an-id")).status, 404);
});

const askKey = "a".repeat(64);
const askTracks = [1, 2, 3].map((n) => ({ title: "Song " + n, artist: "Artist" }));

test("ask: an answer is filed under a hash, shared once and served to others", async () => {
  const env = memEnv();
  assert.equal((await askGet(env, askKey)).status, 404);
  assert.equal((await askGet(env, "not a hash")).status, 400);
  assert.deepEqual((await askPut(env, askKey, askTracks)).body, { stored: true });
  assert.deepEqual((await askPut(env, askKey, [...askTracks, { title: "x", artist: "y" }])).body, { stored: false });
  assert.deepEqual((await askGet(env, askKey)).body.tracks, askTracks);
});

test("ask: only plain bounded title/artist pairs are kept, tiny answers are not shared", () => {
  assert.ok(validAskKey(askKey));
  assert.equal(validAskKey("A".repeat(64)), false);
  assert.equal(sanitizeAsk([{ title: "a", artist: "b" }]), null, "fewer than 3");
  assert.equal(sanitizeAsk("nope"), null);
  const mixed = sanitizeAsk([...askTracks, null, { title: 5, artist: "x" }, { title: " ", artist: "x" }, { title: "T".repeat(500), artist: "A", extra: 1 }]);
  assert.equal(mixed.length, 4);
  assert.deepEqual(Object.keys(mixed[3]), ["title", "artist"]);
  assert.equal(mixed[3].title.length, 120);
});

test("judge: only plain bounded pairs are accepted, and an answer is read only as the JSON asked for", () => {
  assert.equal(sanitizeJudge({ ctx: [], cand: [{ i: 1, t: "x", a: "y" }] }), null);
  assert.equal(sanitizeJudge({ ctx: [{ t: "a", a: "b" }], cand: [] }), null);
  const c = sanitizeJudge({ ctx: [{ t: "A".repeat(500), a: "b" }], cand: [{ i: 3, t: "x", a: "y" }, { i: "z", t: "q" }, { i: 5000, t: "q" }], hint: { styles: ["pop"], lang: "es", faith: true } });
  assert.equal(c.ctx[0].t.length, 80);
  assert.deepEqual(c.cand.map((x) => x.i), [3]);
  assert.match(judgeMessages(c)[1].content, /Christian music context/);
  assert.deepEqual(parseJudge('ok {"keep":[3, 9, 3]}', [3, 4]), [3]);
  assert.equal(parseJudge("no json", [3]), null);
  assert.equal(parseJudge('{"keep":"all"}', [3]), null);
});

test("judge: asks the AI, budget per IP and day, and 503 without the AI binding", async () => {
  const env = { EDGE: kv, AI: { run: async () => ({ response: '{"keep":[1]}' }) } };
  const input = { ctx: [{ t: "a", a: "b" }], cand: [{ i: 1, t: "x", a: "y" }, { i: 2, t: "p", a: "q" }] };
  assert.deepEqual((await judgeRun(env, input, "1.2.3.4")).body, { keep: [1] });
  assert.equal((await judgeRun({ EDGE: kv }, input, "1.2.3.4")).status, 503);
  assert.equal((await judgeRun(env, { ctx: [], cand: [] }, "1.2.3.4")).status, 400);
  const day = new Date().toISOString().slice(0, 10).replace(/-/g, "");
  await kv.put("rate:judge:9.9.9.9:" + day, "400");
  assert.equal((await judgeRun(env, input, "9.9.9.9")).status, 429);
  assert.equal((await judgeRun({ EDGE: kv, AI: { run: async () => ({ response: "rubbish" }) } }, input, "5.5.5.5")).status, 502);
});

test("judge: 400 questions a day per network, and only one stored value every 20 (row 2337)", async () => {
  let writes = 0;
  const env = { EDGE: { get: async () => null, put: async () => { writes++; } }, AI: { run: async () => ({ response: '{"keep":[1]}' }) } };
  const input = { ctx: [{ t: "a", a: "b" }], cand: [{ i: 1, t: "c", a: "d" }] };
  const got = [];
  for (let i = 0; i < 410; i++) got.push((await judgeRun(env, input, "4.4.4.4")).status);
  assert.equal(got.filter((c) => c === 200).length, 400);
  assert.equal(got.filter((c) => c === 429).length, 10);
  assert.equal(writes, 20);
});

test("a flood from one network is turned away at the door; another one gets in (row 2337)", async () => {
  const seen = {};
  const env = { LIMITER: { limit: async ({ key }) => ({ success: (seen[key] = (seen[key] || 0) + 1) <= 5 }) } };
  const ask = async (ip) => (await worker.fetch(new Request("https://edge/health", { headers: { "CF-Connecting-IP": ip } }), env)).status;
  for (let i = 0; i < 5; i++) assert.equal(await ask("1.1.1.1"), 200);
  assert.equal(await ask("1.1.1.1"), 429);
  assert.equal(await ask("2.2.2.2"), 200);
});

test("judge: the answer text is read from every shape, and a failure says which model failed and why", async () => {
  assert.equal(aiText({ response: "x" }), "x");
  assert.equal(aiText({ response: { keep: [1] } }), '{"keep":[1]}');
  assert.equal(aiText({ choices: [{ message: { content: "y" } }] }), "y");
  assert.equal(aiText(null), "");
  const input = { ctx: [{ t: "a", a: "b" }], cand: [{ i: 1, t: "x", a: "y" }] };
  const objAnswer = { EDGE: kv, AI: { run: async () => ({ response: { keep: [1] } }) } };
  assert.deepEqual((await judgeRun(objAnswer, input, "7.7.7.7")).body, { keep: [1] });
  const boom = { EDGE: kv, AI: { run: async () => { throw new Error("model not found"); } } };
  const r = await judgeRun(boom, input, "8.8.8.8");
  assert.equal(r.status, 502);
  assert.equal(r.body.tried.length, 2);
  assert.match(r.body.tried[0], /model not found/);
});
