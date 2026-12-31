// Pruebas del Worker de licencia (fila 530): `node --test docs/worker/license-test/license.test.mjs`
import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync, writeFileSync, mkdtempSync } from "node:fs";
import { tmpdir } from "node:os";
import { join, dirname } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";

// worker.js se despliega TAL CUAL en Cloudflare (sin `export` extra que pueda rechazar). Para probar sus funciones internas se
// copia a un archivo temporal con un export añadido al final; el original no se toca.
const src = readFileSync(join(dirname(fileURLToPath(import.meta.url)), "..", "worker.js"), "utf8");
const dir = mkdtempSync(join(tmpdir(), "aura-license-"));
writeFileSync(join(dir, "worker.mjs"), src + "\nexport { decideBinding, parseBinding };\n");
const { default: worker, decideBinding, parseBinding } = await import(pathToFileURL(join(dir, "worker.mjs")).href);

const DAY = 24 * 60 * 60 * 1000;
const NOW = 1_800_000_000_000;

test("limit 1 is the old rule: empty -> allowed", () => {
  assert.equal(decideBinding([], "a", NOW, 1).allowed, true);
});
test("limit 1: other active device blocks", () => {
  const d = decideBinding([{ id: "a", last_seen: NOW - DAY }], "b", NOW, 1);
  assert.equal(d.allowed, false);
});
test("limit 1: other device idle >2 days is released", () => {
  const d = decideBinding([{ id: "a", last_seen: NOW - 3 * DAY }], "b", NOW, 1);
  assert.equal(d.allowed, true);
  assert.deepEqual(d.binding.devices.map((x) => x.id), ["b"]);
});
test("limit 3: three devices fit, the fourth is blocked", () => {
  let devs = [];
  for (const id of ["a", "b", "c"]) {
    const d = decideBinding(devs, id, NOW, 3);
    assert.equal(d.allowed, true, id);
    devs = d.binding.devices;
  }
  assert.equal(decideBinding(devs, "d", NOW, 3).allowed, false);
});
test("limit 3: an idle device frees a slot", () => {
  const devs = [
    { id: "a", last_seen: NOW - 5 * DAY },
    { id: "b", last_seen: NOW - DAY },
    { id: "c", last_seen: NOW - DAY },
  ];
  assert.equal(decideBinding(devs, "d", NOW, 3).allowed, true);
});
test("a key-only device already in the list does not evict the others", () => {
  const devs = [{ id: "a", last_seen: NOW - 1000 }, { id: "b", last_seen: NOW - 1000 }];
  const d = decideBinding(devs, "a", NOW, 1);
  assert.equal(d.allowed, true);
  assert.deepEqual(d.binding.devices.map((x) => x.id).sort(), ["a", "b"]);
});
test("a key-only NEW device is blocked while others are active", () => {
  const devs = [{ id: "a", last_seen: NOW - 1000 }, { id: "b", last_seen: NOW - 1000 }];
  assert.equal(decideBinding(devs, "c", NOW, 1).allowed, false);
});
test("old KV format is understood and new format keeps the old fields", () => {
  assert.deepEqual(parseBinding(JSON.stringify({ device_id: "a", last_seen: 5 })), [{ id: "a", last_seen: 5 }]);
  const d = decideBinding([], "z", NOW, 3);
  assert.equal(d.binding.device_id, "z");
  assert.equal(d.binding.last_seen, NOW);
});
test("garbage binding is treated as empty", () => {
  assert.deepEqual(parseBinding("{nope"), []);
  assert.deepEqual(parseBinding(null), []);
});

// --- full /verify through fetch(), with Gumroad and KV faked ---
function env(extra = {}) {
  const store = new Map();
  return {
    PRODUCT_ID: "p",
    LICENSES: { get: async (k) => store.get(k) ?? null, put: async (k, v) => void store.set(k, v) },
    store,
    ...extra,
  };
}
function gumroad(purchase) {
  globalThis.fetch = async () => ({ json: async () => ({ success: true, purchase }) });
}
const verify = (e, body) =>
  worker.fetch(new Request("https://x/verify", { method: "POST", body: JSON.stringify(body) }), e).then((r) => r.json());

test("verify: no email keeps one device per key", async () => {
  gumroad({ email: "Buyer@Mail.com" });
  const e = env();
  assert.equal((await verify(e, { license_key: "K", device_id: "a" })).status, "active");
  assert.equal((await verify(e, { license_key: "K", device_id: "b" })).status, "device_mismatch");
  assert.equal((await verify(e, { license_key: "K", device_id: "a" })).status, "active");
});
test("verify: matching email (any case) allows 3 devices", async () => {
  gumroad({ email: "Buyer@Mail.com" });
  const e = env();
  for (const id of ["a", "b", "c"]) {
    assert.equal((await verify(e, { license_key: "K", device_id: id, email: " buyer@mail.COM " })).status, "active", id);
  }
  assert.equal((await verify(e, { license_key: "K", device_id: "d", email: "buyer@mail.com" })).status, "device_mismatch");
});
test("verify: wrong email -> email_mismatch and nothing is stored", async () => {
  gumroad({ email: "buyer@mail.com" });
  const e = env();
  assert.equal((await verify(e, { license_key: "K", device_id: "a", email: "other@mail.com" })).status, "email_mismatch");
  assert.equal(e.store.size, 0);
});
test("verify: first device without email, second with email -> both active", async () => {
  gumroad({ email: "buyer@mail.com" });
  const e = env();
  assert.equal((await verify(e, { license_key: "K", device_id: "a" })).status, "active");
  assert.equal((await verify(e, { license_key: "K", device_id: "b", email: "buyer@mail.com" })).status, "active");
  assert.equal((await verify(e, { license_key: "K", device_id: "a" })).status, "active");
});
test("verify: MAX_DEVICES env changes the limit", async () => {
  gumroad({ email: "buyer@mail.com" });
  const e = env({ MAX_DEVICES: "2" });
  assert.equal((await verify(e, { license_key: "K", device_id: "a", email: "buyer@mail.com" })).status, "active");
  assert.equal((await verify(e, { license_key: "K", device_id: "b", email: "buyer@mail.com" })).status, "active");
  assert.equal((await verify(e, { license_key: "K", device_id: "c", email: "buyer@mail.com" })).status, "device_mismatch");
});
test("verify: with no KV writes left, who is already in keeps the license and nobody new gets in", async () => {
  gumroad({ email: "buyer@mail.com" });
  const e = env();
  const ask = (id, more) => verify(e, { license_key: "K", device_id: id, email: "buyer@mail.com", ...more });
  assert.equal((await ask("a")).status, "active");
  e.LICENSES.put = async () => { throw new Error("KV put() limit exceeded for the day."); };
  assert.equal((await ask("a")).status, "active");
  assert.equal((await ask("b")).status, "error");
  assert.equal((await ask("a", { share: true })).status, "error", "a place that was not kept is not announced");
});
test("verify: ended and invalid are untouched", async () => {
  gumroad({ email: "b@m.com", subscription_ended_at: "2020-01-01T00:00:00Z" });
  assert.equal((await verify(env(), { license_key: "K", device_id: "a", email: "b@m.com" })).status, "ended");
  globalThis.fetch = async () => ({ json: async () => ({ success: false }) });
  assert.equal((await verify(env(), { license_key: "K", device_id: "a" })).status, "invalid");
});

test("verify: master key is unlimited, says master and never pairs by email (row 850)", async () => {
  gumroad({ email: "buyer@mail.com" });
  const e = env({ MASTER_KEYS: "MASTERKEY" });
  for (const id of ["m1", "m2", "m3", "m4", "m5"]) {
    const m = await verify(e, { license_key: "MASTERKEY", device_id: id, email: "friend@mail.com" });
    assert.deepEqual(m, { status: "active", master: true }, id);
  }
  assert.deepEqual(await verify(e, { license_key: "MASTERKEY", device_id: "m1" }), { status: "active", master: true });
  assert.deepEqual(await verify(e, { license_key: "MASTERKEY", device_id: "m1", email: "no-at-sign" }), { status: "active", master: true });
  assert.equal(e.store.size, 0); // the master key leaves no trace in KV
});
test("verify: a master key with ANY email never gets email_ok, even the Gumroad buyer's own email (row 850)", async () => {
  gumroad({ email: "buyer@mail.com" });
  const e = env({ MASTER_KEYS: "OTHER, MASTERKEY" });
  for (const email of ["buyer@mail.com", " Owner@Mail.COM ", "friend@mail.com", "x@y"]) {
    const m = await verify(e, { license_key: "MASTERKEY", device_id: "m1", email });
    assert.equal(m.status, "active", email);
    assert.equal(m.email_ok, undefined, email);
    assert.equal(m.master, true, email);
  }
});
test("verify: a normal purchase never says master (row 850)", async () => {
  gumroad({ email: "buyer@mail.com" });
  const e = env({ MASTER_KEYS: "MASTERKEY" });
  assert.equal((await verify(e, { license_key: "K", device_id: "a", email: "buyer@mail.com" })).master, undefined);
  assert.equal((await verify(e, { license_key: "K", device_id: "a" })).master, undefined);
});
test("verify: email_ok on a normal purchase only when the email matched Gumroad", async () => {
  gumroad({ email: "buyer@mail.com" });
  const e = env();
  assert.equal((await verify(e, { license_key: "K", device_id: "a", email: "buyer@mail.com" })).email_ok, true);
  assert.equal((await verify(e, { license_key: "K", device_id: "a" })).email_ok, undefined);
});

// --- people (owner 2026-12-26): one person, 3 devices; shared, two people with one device each ---
const [A, B, C] = ["a", "b", "c"].map((x) => [x.repeat(32)]);
const buyer = (e, device_id, person, extra = {}) =>
  verify(e, { license_key: "K", device_id, email: "buyer@mail.com", person, ...extra });
const activeEnv = () => { gumroad({ email: "buyer@mail.com" }); return env(); };
const ids = (e) => JSON.parse(e.store.get("K")).devices.map((d) => d.id).sort();

test("people: one person fits three devices, not four", async () => {
  const e = activeEnv();
  for (const id of ["a1", "a2", "a3"]) assert.equal((await buyer(e, id, A)).status, "active", id);
  assert.deepEqual(await buyer(e, "a4", A), { status: "device_mismatch", reason: "device_limit" });
});
test("people: two people fit with one device each, and neither can add another", async () => {
  const e = activeEnv();
  assert.equal((await buyer(e, "a1", A)).status, "active");
  assert.equal((await buyer(e, "b1", B)).status, "active");
  assert.deepEqual(await buyer(e, "a2", A), { status: "device_mismatch", reason: "shared" });
  assert.deepEqual(await buyer(e, "b2", B), { status: "device_mismatch", reason: "shared" });
  assert.deepEqual(await buyer(e, "c1", C), { status: "device_mismatch", reason: "people_limit" });
  assert.equal((await buyer(e, "a1", A)).status, "active");
});
test("people: a friend cannot join while the owner has two devices, before or after signing in", async () => {
  const e = activeEnv();
  await buyer(e, "a1", A);
  await buyer(e, "a2", A);
  assert.equal((await buyer(e, "b1", B)).reason, "shared");
  assert.equal((await buyer(e, "b1", [])).status, "active"); // not signed in yet: it could be the owner's third
  assert.equal((await buyer(e, "b1", B)).reason, "shared");
  assert.equal((await buyer(e, "a1", A)).status, "active");
  assert.equal((await buyer(e, "a2", A)).status, "active");
});
test("people: sharing frees the owner's other devices and keeps the place for the friend", async () => {
  const e = activeEnv();
  for (const id of ["a1", "a2", "a3"]) await buyer(e, id, A);
  assert.equal((await buyer(e, "a1", A, { share: true })).status, "active");
  assert.deepEqual(ids(e), ["a1"]);
  assert.equal((await buyer(e, "a2", A)).reason, "shared"); // the freed ones cannot take it back first
  assert.equal((await verify(e, { license_key: "K", device_id: "a3", email: "buyer@mail.com" })).reason, "shared"); // old app
  assert.equal((await buyer(e, "b1", [])).status, "active");
  assert.equal((await buyer(e, "a2", A)).reason, "shared");
  assert.equal((await buyer(e, "b1", B)).status, "active");
  assert.equal((await buyer(e, "a1", A)).status, "active");
  assert.deepEqual(ids(e), ["a1", "b1"]);
});
test("people: sharing again keeps the friend who is already in", async () => {
  const e = activeEnv();
  await buyer(e, "a1", A);
  await buyer(e, "b1", B);
  await buyer(e, "a1", A, { share: true });
  assert.deepEqual(ids(e), ["a1", "b1"]);
});
test("people: sharing needs the purchase email", async () => {
  const e = activeEnv();
  assert.equal((await verify(e, { license_key: "K", device_id: "a1", person: A, share: true })).status, "email_needed");
  assert.equal(e.store.size, 0);
});
test("people: when the friend stops using it, or never came, the owner gets three devices back", () => {
  const gone = [{ id: "a1", last_seen: NOW, p: A }, { id: "b1", last_seen: NOW - 3 * DAY, p: B }];
  assert.equal(decideBinding(gone, "a2", NOW, 3, { person: A }).allowed, true);
  const alone = [{ id: "a1", last_seen: NOW, p: A }];
  assert.equal(decideBinding(alone, "a2", NOW, 3, { person: A, heldAt: NOW - 1000 }).allowed, false);
  assert.equal(decideBinding(alone, "a2", NOW, 3, { person: A, heldAt: NOW - 2 * DAY }).allowed, true);
});
test("people: devices already in use before this rule keep their place", async () => {
  const e = activeEnv();
  for (const id of ["a1", "a2", "b1"]) await verify(e, { license_key: "K", device_id: id, email: "buyer@mail.com" });
  for (const id of ["a1", "a2", "b1"]) {
    assert.equal((await verify(e, { license_key: "K", device_id: id, email: "buyer@mail.com" })).status, "active", id);
  }
});
test("people: updating the app does not throw out a device that was already in", async () => {
  const e = activeEnv();
  for (const id of ["a1", "a2", "b1"]) await verify(e, { license_key: "K", device_id: id, email: "buyer@mail.com" });
  for (const [id, p] of [["b1", B], ["a1", A], ["a2", A], ["b1", B]]) assert.equal((await buyer(e, id, p)).status, "active", id);
});
test("people: a malformed person counts as an old app, and the master key stays unlimited", async () => {
  const e = activeEnv();
  e.MASTER_KEYS = "M";
  assert.equal((await buyer(e, "a1", ["someone@mail.com"])).status, "active");
  assert.ok(!e.store.get("K").includes("someone"));
  for (const [id, p] of [["m1", A], ["m2", B], ["m3", C], ["m4", A]]) {
    assert.deepEqual(await verify(e, { license_key: "M", device_id: id, person: p }), { status: "active", master: true });
  }
});
test("people: the answer says how many devices are in use, so sharing can warn first", async () => {
  const e = activeEnv();
  assert.equal((await buyer(e, "a1", A)).devices, 1);
  assert.equal((await buyer(e, "a2", A)).devices, 2);
  assert.deepEqual(await buyer(e, "a1", A, { share: true }), { status: "active", email_ok: true, devices: 1 });
  await buyer(e, "b1", B);
  assert.deepEqual(await buyer(e, "a1", A), { status: "active", email_ok: true, devices: 1, shared: true });
});
test("people: one name in common is the same person, whatever Google left out", async () => {
  const e = activeEnv();
  const [mail, handle, channel] = ["1", "2", "3"].map((x) => x.repeat(32));
  assert.equal((await buyer(e, "a1", [mail, handle])).status, "active");
  assert.equal((await buyer(e, "a2", [handle, channel])).status, "active");
  assert.equal((await buyer(e, "a3", [mail])).status, "active");
  assert.equal((await buyer(e, "a1", [channel])).status, "device_mismatch"); // nothing ties it to a1 itself
});
test("people: signed out for a moment, a device keeps what was known of it", async () => {
  const e = activeEnv();
  await buyer(e, "a1", A);
  await buyer(e, "a1", []);
  assert.equal((await buyer(e, "b1", B)).status, "active");
  assert.equal((await buyer(e, "a2", A)).reason, "shared");
});
test("people: a device in use before the rule keeps its place even if it updates signed out", async () => {
  const e = activeEnv();
  for (const id of ["a1", "a2", "b1"]) await verify(e, { license_key: "K", device_id: id, email: "buyer@mail.com" });
  await buyer(e, "b1", []);
  await buyer(e, "a1", A);
  await buyer(e, "a2", A);
  assert.equal((await buyer(e, "b1", B)).status, "active");
});
test("people: a guest, or someone signed out, on a shared license does not turn the other person out", async () => {
  for (const person of [undefined, []]) {
    const e = activeEnv();
    await buyer(e, "a1", A);
    await buyer(e, "b1", B);
    assert.deepEqual(await buyer(e, "a1", person), { status: "active", email_ok: true, devices: 1, shared: true });
    await buyer(e, "a1", person, { share: true });
    assert.deepEqual(ids(e), ["a1", "b1"]);
  }
});
test("people: a device let in signed out gives the kept place back when it turns out to be the owner's", async () => {
  const e = activeEnv();
  await buyer(e, "a1", A);
  await buyer(e, "a1", A, { share: true });
  assert.equal((await buyer(e, "tv", [])).status, "active");
  assert.equal((await buyer(e, "tv", A)).reason, "shared");
  assert.deepEqual(ids(e), ["a1"]);
  assert.equal((await buyer(e, "a2", A)).reason, "shared"); // still kept
  assert.equal((await buyer(e, "b1", [])).status, "active");
  assert.equal((await buyer(e, "b1", B)).status, "active");
});
test("verify: a write refused for coming too soon is tried again", async () => {
  const e = activeEnv();
  const put = e.LICENSES.put;
  let refused = 0;
  e.LICENSES.put = async (k, v) => { if (!refused++) throw new Error("429"); return put(k, v); };
  assert.equal((await buyer(e, "a1", A)).status, "active");
  assert.deepEqual(ids(e), ["a1"]);
});
test("people: typing the key without the email is no way around the two people", async () => {
  const e = activeEnv();
  for (const id of ["a1", "a2", "a3"]) await buyer(e, id, A);
  assert.equal((await buyer(e, "a3", B)).reason, "shared");
  assert.equal((await verify(e, { license_key: "K", device_id: "a3", person: B })).reason, "shared");
  assert.equal((await buyer(e, "a3", B)).reason, "shared");
  assert.equal((await buyer(e, "a3", A)).status, "active");
});
test("people: one device without the email can change account", async () => {
  const e = activeEnv();
  const alone = (person) => verify(e, { license_key: "K", device_id: "a1", person });
  await alone(A);
  assert.equal((await alone(B)).status, "active");
  assert.deepEqual(JSON.parse(e.store.get("K")).devices[0].p, B);
});

// --- El QR basta: sin correo, la cuenta de Google dice de quién es el equipo ---
const { createHash } = await import("node:crypto");
const mailTag = (key, email) => createHash("sha256").update(`aura-person:${key}|mail:${email}`).digest("hex").slice(0, 32);
const ANA = "a".repeat(32);
const LUIS = "b".repeat(32);

test("the mail tag is the one the apps compute", () => {
  assert.equal(mailTag("KEY-1", "ana@example.com"), "c82f2e3a6808ebf881d977101793394e");
});
test("no email: three devices on the same account, and the fourth is one too many", async () => {
  gumroad({ email: "buyer@mail.com" });
  const e = env();
  for (const id of ["a", "b", "c"]) {
    assert.deepEqual(await verify(e, { license_key: "K", device_id: id, person: [ANA] }), { status: "active" }, id);
  }
  assert.equal((await verify(e, { license_key: "K", device_id: "d", person: [ANA] })).status, "device_mismatch");
});
test("no email: another account, or nobody signed in, is still one device", async () => {
  gumroad({ email: "buyer@mail.com" });
  const e = env();
  await verify(e, { license_key: "K", device_id: "a", person: [ANA] });
  assert.equal((await verify(e, { license_key: "K", device_id: "b", person: [LUIS] })).status, "device_mismatch");
  assert.equal((await verify(e, { license_key: "K", device_id: "b", person: [] })).status, "device_mismatch");
  assert.equal((await verify(e, { license_key: "K", device_id: "b" })).status, "device_mismatch");
  assert.equal((await verify(e, { license_key: "K", device_id: "a", person: [ANA] })).status, "active");
});
test("no email: three devices of one account do not end up being three people's", async () => {
  gumroad({ email: "buyer@mail.com" });
  const e = env();
  for (const id of ["a", "b", "c"]) await verify(e, { license_key: "K", device_id: id, person: [ANA] });
  assert.equal((await verify(e, { license_key: "K", device_id: "b", person: [LUIS] })).status, "device_mismatch");
  assert.equal((await verify(e, { license_key: "K", device_id: "c", person: ["c".repeat(32)] })).status, "device_mismatch");
  assert.equal((await verify(e, { license_key: "K", device_id: "b", person: [ANA] })).status, "active");
});
test("no email: refused before signing in, let in once the phone's account is there", async () => {
  gumroad({ email: "buyer@mail.com" });
  const e = env();
  await verify(e, { license_key: "K", device_id: "phone", person: [ANA] });
  assert.equal((await verify(e, { license_key: "K", device_id: "pc", person: [] })).status, "device_mismatch");
  assert.equal((await verify(e, { license_key: "K", device_id: "pc", person: [ANA] })).status, "active");
});
test("no email: an old app says nothing of who it is, and only the buyer's own account gets past it", async () => {
  gumroad({ email: "Ana@Example.com" });
  const e = env();
  await verify(e, { license_key: "KEY-1", device_id: "old" });
  assert.equal((await verify(e, { license_key: "KEY-1", device_id: "pc", person: [LUIS] })).status, "device_mismatch");
  assert.equal((await verify(e, { license_key: "KEY-1", device_id: "pc", person: [mailTag("KEY-1", "ana@example.com")] })).status, "active");
});
test("no email: the buyer's account never adds a second person nor pairs by itself", async () => {
  gumroad({ email: "ana@example.com" });
  const e = env();
  const buyer = mailTag("K", "ana@example.com");
  const first = await verify(e, { license_key: "K", device_id: "a", person: [buyer] });
  assert.equal(first.email_ok, undefined);
  assert.equal((await verify(e, { license_key: "K", device_id: "a", person: [buyer], share: true })).status, "email_needed");
  assert.equal((await verify(e, { license_key: "K", device_id: "b", person: [LUIS] })).status, "device_mismatch");
});

const masterEnv = () => { const e = env({ MASTER_KEYS: "M" }); return e; };
const master = (e, id, person, extra = { counted: true }) => verify(e, { license_key: "M", device_id: id, person, ...extra });
const OK = { status: "active", master: true, counted: true };
const BEFORE = { status: "active", master: true };
const FULL = { status: "device_mismatch", reason: "full" };
test("master (dueño 2026-12-31): four devices of one person, the fifth is refused; another person has their own four", async () => {
  const e = masterEnv();
  e.MAX_DEVICES = "3"; // the paid license's, as published: it does not count here
  for (const id of ["a1", "a2", "a3", "a4"]) assert.deepEqual(await master(e, id, A), OK, id);
  assert.deepEqual(await master(e, "a5", A), FULL);
  for (const id of ["a1", "a2", "a3", "a4"]) assert.deepEqual(await master(e, id, A), OK, `${id} stays`);
  for (const id of ["b1", "b2", "b3", "b4"]) assert.deepEqual(await master(e, id, B), OK, id);
  assert.deepEqual(await master(e, "b5", B), FULL);
  assert.equal(e.store.has("M"), false, "never under the key itself");
});
test("master: whoever was activated before the rule takes a place and is never switched off", async () => {
  const e = masterEnv();
  for (const id of ["o1", "o2", "o3", "o4", "o5"]) assert.deepEqual(await master(e, id, A, {}), BEFORE, id);
  assert.deepEqual(await master(e, "n1", A), FULL, "a new one does not fit");
  for (const id of ["o1", "o5"]) assert.deepEqual(await master(e, id, A, {}), BEFORE, `${id} stays, also after updating`);
});
test("master: nobody is counted without an account, and a KV failure turns nobody away", async () => {
  const e = masterEnv();
  for (const id of ["m1", "m2", "m3", "m4"]) assert.deepEqual(await master(e, id, []), OK, id);
  for (const id of ["m1", "m2", "m3", "m4"]) assert.deepEqual(await master(e, id, undefined), OK, id);
  assert.equal(e.store.size, 0);
  e.LICENSES.get = async () => { throw new Error("KV"); };
  assert.deepEqual(await master(e, "m5", A), OK);
});
test("master: a device idle for 2 days frees its place, and one name in common is the same person", async () => {
  const e = masterEnv();
  const [x, y] = ["1".repeat(32), "2".repeat(32)];
  await master(e, "a1", [x, y]);
  await master(e, "a2", [x]);
  await master(e, "a3", [y]);
  await master(e, "a4", [y]);
  assert.deepEqual(await master(e, "a5", [y]), OK, "[y] alone has seen a1, a3 and a4");
  assert.deepEqual(await master(e, "a6", [x, y]), FULL);
  const real = Date.now;
  Date.now = () => real() + 2 * DAY + 1000;
  try { assert.deepEqual(await master(e, "a6", [x, y]), OK); } finally { Date.now = real; }
});
test("master: a device that is already noted does not write again on every opening", async () => {
  const e = masterEnv();
  let writes = 0;
  const put = e.LICENSES.put;
  e.LICENSES.put = (...a) => { writes++; return put(...a); };
  for (let i = 0; i < 5; i++) await master(e, "a1", A);
  assert.equal(writes, A.length);
});
