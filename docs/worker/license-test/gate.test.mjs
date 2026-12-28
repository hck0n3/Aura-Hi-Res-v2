// El Worker de licencias de verdad, sobre workerd (Miniflare): lo que pasa cuando muchos llegan a la vez.
// `cd docs/worker/license-test && npm install && npm test`
import { test, afterEach } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { Miniflare } from "miniflare";

const script = readFileSync(new URL("../worker.js", import.meta.url), "utf8");
let mf;
let purchase;
let aiCalls;
afterEach(async () => mf && mf.dispose());

// La IA de mentira: un segundo Worker con el mismo `run` que el binding de Cloudflare.
const FAKE_AI = `
import { WorkerEntrypoint } from "cloudflare:workers";
export default class extends WorkerEntrypoint {
  async run(model, input) {
    const r = await fetch("https://ai.test/", { method: "POST", body: JSON.stringify(input) });
    if (!r.ok) throw new Error("model down");
    return { response: "ok" };
  }
}`;

function start({ gate = true, limiter, aiDown = false } = {}) {
  purchase = { email: "buyer@mail.com" };
  aiCalls = [];
  const outboundService = async (req) => {
    if (new URL(req.url).hostname === "ai.test") {
      aiCalls.push(await req.json());
      return new Response("", { status: aiDown ? 500 : 200 });
    }
    return Response.json({ success: true, purchase });
  };
  mf = new Miniflare({
    workers: [
      {
        name: "license",
        modules: true,
        script,
        compatibilityDate: "2024-11-06",
        kvNamespaces: ["LICENSES"],
        bindings: { PRODUCT_ID: "p", MASTER_KEYS: "MASTER", MAX_DEVICES: "3" },
        serviceBindings: { AI: "ai" },
        ...(gate ? { durableObjects: { GATE: { className: "Gate", useSQLite: true } } } : {}),
        ...(limiter ? { ratelimits: { LIMITER: { simple: { limit: limiter, period: 60 } } } } : {}),
        outboundService,
      },
      { name: "ai", modules: true, script: FAKE_AI, compatibilityDate: "2024-11-06", outboundService },
    ],
  });
}

async function post(path, body, ip = "1.1.1.1") {
  const r = await mf.dispatchFetch("http://x" + path, {
    method: "POST",
    body: JSON.stringify(body),
    headers: { "CF-Connecting-IP": ip },
  });
  return { http: r.status, ...(await r.json()) };
}
const many = (n, f) => Promise.all(Array.from({ length: n }, (_, i) => f(i)));
const tally = (answers, field) => answers.reduce((t, a) => ({ ...t, [a[field]]: (t[a[field]] || 0) + 1 }), {});
const verify = (device, extra = {}) => post("/verify", { license_key: "K", device_id: device, email: "buyer@mail.com", ...extra });
const ask = (extra = {}, ip) => post("/ai", { messages: [{ role: "user", content: "hola" }], ...extra }, ip);

test("40 devices at the same instant: three get in, and those three stay in", async () => {
  start();
  const answers = await many(40, (i) => verify("d" + i));
  assert.deepEqual(tally(answers, "status"), { active: 3, device_mismatch: 37 });
  const inside = answers.flatMap((a, i) => (a.status === "active" ? ["d" + i] : []));
  for (const d of inside) assert.equal((await verify(d)).status, "active");
  assert.equal((await verify("late")).status, "device_mismatch");
});

test("without the purchase email, one device at the same instant", async () => {
  start();
  const answers = await many(20, (i) => verify("d" + i, { email: undefined }));
  assert.deepEqual(tally(answers, "status"), { active: 1, device_mismatch: 19 });
});

test("sharing still works through the gate: one device each, two people", async () => {
  start();
  const ana = ["a".repeat(32)];
  const beto = ["b".repeat(32)];
  const caro = ["c".repeat(32)];
  assert.equal((await verify("a1", { person: ana })).status, "active");
  assert.equal((await verify("a1", { person: ana, share: true })).status, "active");
  assert.equal((await verify("b1", { person: beto, email: undefined })).status, "device_mismatch");
  assert.equal((await verify("b1", { person: beto })).shared, true);
  assert.equal((await verify("c1", { person: caro })).status, "device_mismatch");
});

test("a paid back purchase stops activating", async () => {
  start();
  assert.equal((await verify("a")).status, "active");
  for (const field of ["refunded", "chargebacked"]) {
    purchase = { email: "buyer@mail.com", [field]: true };
    assert.equal((await verify("a")).status, "ended", field);
    purchase = { email: "buyer@mail.com", [field]: false };
    assert.equal((await verify("a")).status, "active", field);
  }
});

test("a subscription: a charge back ends it; a courtesy refund of the first month does not", async () => {
  start();
  const answer = async (extra) => {
    purchase = { email: "buyer@mail.com", subscription_ended_at: null, subscription_cancelled_at: null, ...extra };
    return (await verify("a")).status;
  };
  assert.equal(await answer({ refunded: true }), "active");
  assert.equal(await answer({ refunded: true, subscription_cancelled_at: "2026-12-01T00:00:00Z" }), "ended");
  assert.equal(await answer({ subscription_cancelled_at: "2026-12-01T00:00:00Z" }), "active");
  assert.equal(await answer({ disputed: true, dispute_won: false }), "ended");
  assert.equal(await answer({ disputed: true, dispute_won: true }), "active");
});

test("signing in after activating counts at once: the same person's next device gets in", async () => {
  start();
  const ana = ["a".repeat(32)];
  assert.equal((await verify("phone", { person: [], email: undefined })).status, "active");
  assert.equal((await verify("phone", { person: ana, email: undefined })).status, "active");
  assert.equal((await verify("pc", { person: ana, email: undefined })).status, "active");
});

test("a device that renews while another one enters keeps its seat, and so does the new one", async () => {
  start();
  await verify("a");
  await verify("b");
  await many(12, (i) => verify(["a", "b", "c"][i % 3]));
  assert.equal((await verify("d")).status, "device_mismatch");
  for (const d of ["a", "b", "c"]) assert.equal((await verify(d)).status, "active");
});

test("AI: 30 a day per network, also with 100 requests at once", async () => {
  start();
  assert.deepEqual(tally(await many(100, () => ask()), "http"), { 200: 30, 429: 70 });
  assert.equal(aiCalls.length, 30);
  assert.equal((await ask({}, "2.2.2.2")).http, 200);
});

test("AI: an IPv6 home counts once, however its addresses are written", async () => {
  start();
  const answers = await many(40, (i) => ask({}, i % 2 ? `2001:db8:0:1::${i + 1}` : `2001:0db8:0000:0001:0:0:${i + 1}:9`));
  assert.deepEqual(tally(answers, "http"), { 200: 30, 429: 10 });
  assert.equal((await ask({}, "2001:db8:0:2::1")).http, 200);
});

test("AI: a failed answer is not charged, and the size of the answer has a ceiling", async () => {
  start({ aiDown: true });
  for (let i = 0; i < 31; i++) assert.equal((await ask()).http, 500);
  await mf.dispose();
  start();
  await ask({ max_tokens: 1_000_000 });
  await ask({ max_tokens: 1024 });
  await ask();
  assert.deepEqual(aiCalls.map((c) => c.max_tokens), [8192, 1024, 2048]);
  assert.equal((await ask({ messages: [{ role: "user", content: "x".repeat(200_000) }] })).http, 413);
});

test("trial: 10 new ones a day per network; one that exists is always answered", async () => {
  start();
  const demo = (id, ip, startIt = true) => post("/demo", { device_id: id, start: startIt }, ip);
  assert.deepEqual(tally(await many(50, (i) => demo("t" + i)), "status"), { ok: 10, error: 40 });
  await new Promise((r) => setTimeout(r, 12_000)); // Cloudflare vacía la memoria de una puerta quieta: la cuenta tiene que seguir
  assert.equal((await demo("again")).status, "error");
  assert.equal((await demo("other", "3.3.3.3")).status, "ok");
  const first = await demo("other", "3.3.3.3");
  assert.equal((await demo("other", "1.1.1.1", false)).demo_started_at, first.demo_started_at);
});

test("trial: 300 new ones a day in all, so activations keep their share of KV writes", async () => {
  start();
  const answers = await many(400, (i) => post("/demo", { device_id: "t" + i, start: true }, "10.0.0." + (i % 200)));
  assert.deepEqual(tally(answers, "status"), { ok: 300, error: 100 });
  assert.equal((await verify("paid")).status, "active");
});

test("a flood is told to slow down with an answer the apps read as «no connection»", async () => {
  start({ limiter: 5 });
  const answers = await many(20, () => verify("a"));
  assert.ok(answers.filter((a) => a.http === 429 && a.status === "error").length >= 10);
  assert.equal((await post("/verify", { license_key: "K", device_id: "a" }, "9.9.9.9")).http, 200);
});

test("without the gate everything works as before it existed", async () => {
  start({ gate: false });
  for (const d of ["a", "b", "c"]) assert.equal((await verify(d)).status, "active");
  assert.equal((await verify("d")).status, "device_mismatch");
  for (let i = 0; i < 30; i++) assert.equal((await ask()).http, 200);
  assert.equal((await ask()).http, 429);
  assert.equal((await post("/demo", { device_id: "t", start: true })).status, "ok");
});

test("a master key does not go through Gumroad nor the gate", async () => {
  start();
  purchase = { refunded: true };
  assert.equal((await post("/verify", { license_key: "MASTER", device_id: "a" })).master, true);
});
