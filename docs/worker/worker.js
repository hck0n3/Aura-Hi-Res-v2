// Aura Hi-Res Player — license + one-device-per-subscription Worker.
// Bindings: KV namespace "LICENSES". Env var: PRODUCT_ID (Gumroad product id).
// AÑADIDO: binding Workers AI "AI" para la ruta /ai (AI Playlists sin clave).
const GUMROAD_VERIFY = "https://api.gumroad.com/v2/licenses/verify";
const INACTIVITY_MS = 2 * 24 * 60 * 60 * 1000; // auto-release after 2 days idle
// Varios equipos con el MISMO correo de la compra (pedido del dueño 2026-10-30, fila 530). Solo cuenta cuando la app manda
// `email` y coincide con el de Gumroad; sin correo todo sigue como antes (UN equipo por clave). Se cambia con la variable
// MAX_DEVICES del Worker, sin tocar la app.
const DEFAULT_MAX_DEVICES = 3;
// Clave maestra (dueño 2026-12-31: «ese dispositivo tiene acceso a tres dispositivos más»): el que él activa y tres más, todos de la
// misma persona. No depende de MAX_DEVICES, que es el de la licencia de pago.
const MASTER_MAX_DEVICES = 4;
// Reparto por persona (pedido del dueño 2026-12-26): una sola persona usa hasta MAX_DEVICES equipos; compartida, como máximo dos
// personas con UN equipo cada una. La app manda `person`, las huellas opacas de su cuenta de Google (correo, usuario, canal…: Google no
// siempre los da todos, así que UNA en común ya es la misma persona; nunca viajan en claro). [] = la app sabe de personas pero aún
// no hay sesión; sin el campo = app antigua, que sigue contando como siempre.
const MAX_PEOPLE = 2;
// Al compartir, el lugar de la otra persona queda guardado este tiempo aunque aún no haya entrado.
const SHARE_HOLD_MS = 24 * 60 * 60 * 1000;
// Lista de modelos en orden de CALIDAD, no de disponibilidad a secas (reporte del dueño
// 2026-09-04: "la IA crea las playlists más RÁPIDO pero NADA QUE VER con lo que pido").
// Probes en vivo con el payload exacto de la app: cuando el 70B intermite (capacidad de
// Workers AI), el eslabón 2 era llama-3.2-3b — un modelo diminuto que IGNORA instrucciones
// complejas e INVENTA parejas título↔artista ("Ave Maria" de Einaudi, "Ondine" de Debussy...),
// respondiendo en 6-12s en vez de 17-25s: exactamente "más rápido pero nada que ver". El 3B
// queda FUERA de la cascada; si el 70B falla se cae a modelos que sí sostienen el contrato
// anti-invención (fila 198): scout-17b (multimodal, instrucciones complejas) → mistral-24b →
// 8b-fast como ÚLTIMO recurso. Se sigue usando el primero que RESPONDA.
const AI_MODELS = [
  "@cf/meta/llama-3.3-70b-instruct-fp8-fast",
  "@cf/meta/llama-4-scout-17b-16e-instruct",
  "@cf/mistralai/mistral-small-3.1-24b-instruct",
  "@cf/meta/llama-3.1-8b-instruct-fast",
];
const AI_DAILY_LIMIT = 30;
// Topes elegidos, no medidos. 8192 es lo máximo que pide la app para una lista; una traducción pide 100 por línea y usa mucho menos.
const AI_MAX_TOKENS = 8192;
const AI_MAX_BODY = 128 * 1024;
// Pruebas gratis NUEVAS al día: por red (en una red móvil la comparte mucha gente) y en total, para que inventar equipos no gaste
// las escrituras diarias de KV que necesita quien activa una licencia. Volver a mirar una prueba que ya existe no cuenta.
const DEMOS_PER_NETWORK = 10;
const DEMOS_PER_DAY = 300;
const MAX_ID = 200;

// Refuerzo anti-invención SOLO para las peticiones de LISTAS IA de la app (Aura Hi-Res v2).
// La ruta /ai la comparten TRES clientes con system prompts propios: listas IA, Recomendado IA y
// TRADUCCIÓN DE LETRAS (LyricsTranslationHelper → OpenRouterService.translate, ver fila 192 del
// registro de regresiones). Inyectar la regla de playlists en una traducción la corrompería
// ("omítela si dudas" deja líneas sin traducir). Por eso el refuerzo es CONDICIONAL: se detecta la
// petición de playlist por el system prompt EXACTO que AiPlaylistPrompt.buildMessages emite.
// Marca de arranque del prompt de la app: "Eres un ejecutor EXACTO de peticiones musicales." — es
// literal en el primer system message; ninguna traducción ni recomendación empieza así.
const AI_PLAYLIST_SYSTEM_MARKER = "Eres un ejecutor EXACTO de peticiones musicales";
// Refuerzo worker-side (el dueño pidió: la IA "NO improvise — que sea lo más exacta posible").
// Llama 70B a veces INVENTA canciones; el resolver de la app las descarta y la lista sale corta.
// Este empujón adicional tras los mensajes de la app reduce las propuestas inventadas en origen.
const AI_ANTI_HALLUCINATION_BOOST = [
  {
    role: "system",
    content:
      "ANTI-HALLUCINATION ENFORCER (highest priority): ONLY include songs you are CERTAIN exist " +
      "and are REAL releases by the stated artist. NEVER invent or approximate titles. If unsure " +
      "about a song, SKIP it and suggest another well-known one. Prefer each artist's MOST " +
      "POPULAR/streamed tracks. Output ONLY from your certain knowledge. Do NOT pad the count " +
      "with uncertain songs: fewer correct tracks beat a full list of guesses.",
  },
];

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method !== "POST") return json({ status: "invalid" }, 404);
    // Quien inunda el servidor. Las apps leen "error" como «sin conexión» y siguen con su margen: a nadie se le apaga la licencia.
    if (await tooFast(env, request, url.pathname)) return json({ status: "error", error: { message: "Too many requests" } }, 429);

    if (url.pathname === "/demo") return handleDemo(request, env);
    if (url.pathname === "/ai") return handleAi(request, env);
    if (url.pathname !== "/verify") return json({ status: "invalid" }, 404);

    let body;
    try { body = await request.json(); } catch (e) { return json({ status: "invalid" }, 400); }
    const licenseKey = body && body.license_key;
    const deviceId = body && body.device_id;
    if (!isId(licenseKey) || !isId(deviceId)) return json({ status: "invalid" }, 400);

    const masterKeys = (env.MASTER_KEYS || "").split(",").map((s) => s.trim()).filter(Boolean);
    if (masterKeys.includes(licenseKey)) {
      // Clave maestra: sin Gumroad (no hay compra, así que no hay correo que comparar). Orden del dueño
      // 2026-11-24 (fila 850): nunca empareja por correo. El correo escrito no se puede comprobar y quien conociera la clave y el
      // correo de otro entraba en su grupo; por eso nunca lleva `email_ok` (ninguna app empareja por él) y `master: true` avisa
      // a la app nueva para que deje de emparejar sola con un correo guardado (lo guarda solo para la copia en la nube, fila 851). Se empareja con un código escrito.
      if (await masterIsFull(env, body)) return json({ status: "device_mismatch", reason: "full" });
      // `counted` de vuelta: solo un Worker con esta regla lo dice, y solo entonces la app sigue mandándolo. Un equipo activado con un
      // Worker anterior queda así como los de antes de la regla.
      return json({ status: "active", master: true, ...(body.counted === true ? { counted: true } : {}) });
    }

    const gum = await verifyGumroad(env.PRODUCT_ID, licenseKey);
    if (gum.status === "invalid") return json({ status: "invalid" });
    if (gum.status === "ended") return json({ status: "ended" });
    if (gum.status === "error") return json({ status: "error" });

    // Correo opcional: lo manda la app nueva cuando el usuario lo escribe. Se COMPARA con el de la compra y no se guarda.
    const sentEmail = normalizeEmail(body && body.email);
    const emailOk = sentEmail !== "" && sentEmail === normalizeEmail(gum.email);
    if (sentEmail !== "" && !emailOk) return json({ status: "email_mismatch" });

    try {
      const ask = { licenseKey, deviceId, person: body.person, share: body.share === true, emailOk, buyerEmail: gum.email };
      if (ask.share && !emailOk) return json({ status: "email_needed" });
      // Todos por la misma puerta, también quien solo renueva: si unos escribieran por fuera, la puerta decidiría con datos viejos.
      const queued = await atGate(env, "license:" + licenseKey, { op: "seat", ask });
      if (queued && queued.failed) return json({ status: "error" });
      const decision = queued || (await seat(env, ask, await env.LICENSES.get(licenseKey)));
      if (decision.allowed) {
        // email_ok: la app solo empareja sola los equipos del comprador cuando ESTE Worker confirmó su correo contra Gumroad.
        // Las claves maestras salen antes (arriba), sin esta marca: nunca se emparejan solas (su límite, por persona, es `masterIsFull`).
        if (!emailOk) return json({ status: "active" });
        // Para el teléfono que va a compartir: cuántos equipos son suyos (contando este) y si ya hay otra persona dentro.
        return json({ status: "active", email_ok: true, devices: decision.own, ...(decision.shared ? { shared: true } : {}) });
      }
      return json({ status: "device_mismatch", reason: decision.reason });
    } catch (e) {
      return json({ status: "error" });
    }
  },
};

/** Da (o niega) un lugar en la licencia a partir de lo que hay guardado en `raw`, y lo guarda. */
async function seat(env, ask, raw) {
  const { licenseKey, deviceId, share, emailOk } = ask;
  const now = Date.now();
  const devices = parseBinding(raw);
  const person = parsePerson(ask.person);
  // Sin escribir el correo (dueño 2026-12-26: «que solo lean el QR y se pueda activar»): la cuenta de Google ya dice de quién es.
  // Quien ya está dentro pasa siempre por la regla de personas: si no, tres equipos sin correo podrían acabar siendo de tres.
  const inside = devices.some((d) => d.id === deviceId);
  const owner = emailOk || inside || (await isBuyer(person, licenseKey, ask.buyerEmail)) || onlyTheirs(devices, deviceId, now, person);
  const decision = decideBinding(devices, deviceId, now, owner ? parseMaxDevices(env.MAX_DEVICES) : 1, {
    person,
    share,
    heldAt: parseHold(raw),
  });
  if (decision.binding) {
    try {
      await store(env, licenseKey, decision.binding);
    } catch (e) {
      // Sin cupo de escrituras en KV, quien ya estaba dentro no deja de usar lo que pagó: solo falta anotar que sigue ahí.
      if (!inside || !decision.allowed || share) throw e;
    }
  }
  return decision;
}

// KV no sabe contar cuando muchos llegan a la vez: todos leen lo mismo y todos pasan. Un objeto `Gate` atiende de uno en uno a los que
// comparten nombre: uno por licencia (guarda 2 minutos lo último que escribió) y uno por día para los contadores de IA y pruebas
// (se borra solo a los 2 días). Cambiar esta clase obliga a leer docs/worker/README.md antes de desplegar.
const GATE_KEEP_MS = 2 * 24 * 60 * 60 * 1000;
// KV puede tardar un minuto en enseñar a todos lo último escrito: durante este tiempo manda lo que la puerta recuerda.
const GATE_FRESH_MS = 2 * 60 * 1000;
export class Gate {
  constructor(ctx, env) {
    this.ctx = ctx;
    this.env = env;
    this.turn = Promise.resolve();
  }

  async fetch(request) {
    const job = await request.json();
    const run = this.turn.then(() => (job.op === "seat" ? this.seat(job.ask) : this.count(job)));
    this.turn = run.catch(() => {});
    try {
      return json(await run);
    } catch (e) {
      return json({ failed: true });
    }
  }

  async seat(ask) {
    const storage = this.ctx.storage;
    const last = await storage.get("last").catch(() => null); // sin cupo de filas, manda KV
    const fresh = last && Date.now() - last.at < GATE_FRESH_MS;
    const raw = fresh ? last.raw : await this.env.LICENSES.get(ask.licenseKey);
    const { binding, ...decision } = await seat(this.env, ask, raw);
    if (binding) {
      try {
        await storage.put("last", { raw: JSON.stringify(binding), at: Date.now() });
        await storage.setAlarm(Date.now() + GATE_FRESH_MS);
      } catch (e) {
        // Sin cupo de filas: el lugar ya está dado y guardado en KV, que es lo que vale.
      }
    }
    return decision;
  }

  /** `limits`: {nombre: tope}. Pasa solo si caben todos; `by: -1` devuelve lo tomado. */
  async count({ limits, by = 1 }) {
    const storage = this.ctx.storage;
    const names = Object.keys(limits);
    const used = await storage.get(names);
    if (by > 0 && names.some((n) => (used.get(n) || 0) + by > limits[n])) return { allowed: false };
    await storage.put(Object.fromEntries(names.map((n) => [n, Math.max(0, (used.get(n) || 0) + by)])));
    if ((await storage.getAlarm()) === null) await storage.setAlarm(Date.now() + GATE_KEEP_MS);
    return { allowed: true };
  }

  async alarm() {
    await this.ctx.storage.deleteAll();
  }
}

/** Lo que contesta la puerta, o null si no hay (sin configurar, o Cloudflare sin cupo): entonces se sigue como antes de que existiera. */
async function atGate(env, name, job) {
  if (!env.GATE) return null;
  try {
    const stub = env.GATE.get(env.GATE.idFromName(name));
    const res = await stub.fetch("https://gate/", { method: "POST", body: JSON.stringify(job) });
    return res.ok ? await res.json() : null;
  } catch (e) {
    return null;
  }
}

const today = () => new Date().toISOString().slice(0, 10).replace(/-/g, "");

/** true: cabe, y ya está contado. false: no cabe. null: no se pudo contar. */
async function countToday(env, limits, by) {
  const answer = await atGate(env, "day:" + today(), { op: "count", limits, by });
  return answer && typeof answer.allowed === "boolean" ? answer.allowed : null;
}

const isId = (v) => typeof v === "string" && v.length > 0 && v.length <= MAX_ID;

/** De qué red viene. En IPv6 una casa tiene millones de direcciones: cuenta su bloque /64. */
function network(request) {
  const ip = request.headers.get("CF-Connecting-IP") || "unknown";
  if (!ip.includes(":")) return ip;
  const [head, tail] = ip.toLowerCase().split("::");
  const left = head ? head.split(":") : [];
  const right = tail ? tail.split(":") : [];
  const groups = tail === undefined ? left : [...left, ...Array(Math.max(0, 8 - left.length - right.length)).fill("0"), ...right];
  return groups.slice(0, 4).map((g) => g.replace(/^0+(?=.)/, "")).join(":") + "::/64";
}

/**
 * Para contar pruebas sin guardar la dirección de nadie (la política de privacidad no dice que se guarde): solo se anota en cuál de
 * 1024 grupos cae hoy. En cada grupo caben millones de redes, así que no dice de quién es, y cada día se reparten de nuevo.
 */
async function crowd(request) {
  const bytes = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(today() + "|" + network(request)));
  return new DataView(bytes).getUint16(0) % 1024;
}

async function tooFast(env, request, path) {
  if (!env.LIMITER) return false;
  try {
    return !(await env.LIMITER.limit({ key: path + "|" + network(request) })).success;
  } catch (e) {
    return false;
  }
}

// Dueño 2026-12-26: «siempre del mismo dueño»; desde 2026-12-31, MASTER_MAX_DEVICES equipos. Cada persona (cuenta de Google) activada con una clave maestra
// tiene sus propios lugares, con la regla de siempre: un equipo libera el suyo tras 2 días sin usar Aura. Un registro por huella de la
// persona (`master:<huella>`, que ya va mezclada con la clave), que caduca solo. Solo se niega a un equipo NUEVO de una app que manda
// `counted` (activada desde que existe la regla): los activados antes ocupan lugar pero nunca se quedan fuera. Sin cuenta no se puede
// contar, y un fallo de KV tampoco deja fuera a nadie.
const MASTER_NOTE_EVERY_MS = 12 * 60 * 60 * 1000;
const MASTER_NOTE_TTL_S = 3 * 24 * 60 * 60;
async function masterIsFull(env, body) {
  const person = parsePerson(body.person);
  if (!person || !person.length) return false;
  try {
    const now = Date.now();
    const keys = person.map((name) => "master:" + name);
    const records = (await Promise.all(keys.map((k) => env.LICENSES.get(k)))).map(parseBinding);
    // Google no da siempre las mismas huellas: lo que diga cualquiera de ellas cuenta.
    const seen = new Map();
    for (const d of records.flat()) seen.set(d.id, Math.max(d.last_seen, seen.get(d.id) || 0));
    const inside = seen.has(body.device_id);
    const others = [...seen].filter(([id, at]) => id !== body.device_id && now - at <= INACTIVITY_MS);
    if (!inside && body.counted === true && others.length >= MASTER_MAX_DEVICES) return true;
    const devices = [...others, [body.device_id, now]].map(([id, last_seen]) => ({ id, last_seen }));
    await Promise.all(keys.map((k, i) => {
      const mine = records[i].find((d) => d.id === body.device_id);
      if (mine && now - mine.last_seen < MASTER_NOTE_EVERY_MS) return null;
      return env.LICENSES.put(k, JSON.stringify({ devices: devices.slice(-10) }), { expirationTtl: MASTER_NOTE_TTL_S });
    }));
  } catch (e) { /* sin registro no se cuenta */ }
  return false;
}

// KV admite una escritura por segundo en la misma clave, y compartir hace dos seguidas (preguntar y guardar el lugar).
async function store(env, key, binding) {
  const value = JSON.stringify(binding);
  try {
    await env.LICENSES.put(key, value);
  } catch (e) {
    await new Promise((done) => setTimeout(done, 1100));
    await env.LICENSES.put(key, value);
  }
}

function normalizeEmail(v) {
  return typeof v === "string" ? v.trim().toLowerCase() : "";
}

function parseMaxDevices(v) {
  const n = parseInt(v, 10);
  return Number.isFinite(n) && n >= 1 && n <= 10 ? n : DEFAULT_MAX_DEVICES;
}

// El registro de una clave en KV. Formato antiguo: {device_id, last_seen}. Formato nuevo: {devices:[{id,last_seen}]} y
// ADEMÁS device_id/last_seen del equipo más reciente, para que un Worker antiguo (si algún día se vuelve atrás) siga
// entendiéndolo: ese equipo seguiría entrando y los demás esperarían a que pasen los 2 días de inactividad.
function parseBinding(raw) {
  if (!raw) return [];
  try {
    const b = JSON.parse(raw);
    if (Array.isArray(b.devices)) {
      return b.devices.filter((d) => d && d.id && Number.isFinite(d.last_seen));
    }
    if (b.device_id && Number.isFinite(b.last_seen)) return [{ id: b.device_id, last_seen: b.last_seen }];
  } catch (e) { /* registro ilegible: se trata como vacío */ }
  return [];
}

const MAX_NAMES = 8;
function parsePerson(v) {
  if (!Array.isArray(v)) return undefined;
  return v.filter((n) => typeof n === "string" && /^[0-9a-f]{32}$/.test(n)).slice(0, MAX_NAMES);
}

const known = (d) => Array.isArray(d.p) && d.p.length > 0;
const same = (a, b) => a.some((n) => b.includes(n));

/** Si quien pide tiene abierta la cuenta de Google con la que se compró: su huella `mail`, como la escribe LicensePerson.kt. */
async function isBuyer(person, licenseKey, buyerEmail) {
  const email = normalizeEmail(buyerEmail);
  if (!person || !person.length || !email) return false;
  const text = new TextEncoder().encode(`aura-person:${licenseKey.trim()}|mail:${email}`);
  const hash = new Uint8Array(await crypto.subtle.digest("SHA-256", text));
  return person.includes([...hash.slice(0, 16)].map((b) => b.toString(16).padStart(2, "0")).join(""));
}

/** Si todos los demás equipos activos son de la misma persona que pide. */
function onlyTheirs(devices, deviceId, now, person) {
  if (!person || !person.length) return false;
  const others = devices.filter((d) => d.id !== deviceId && now - d.last_seen <= INACTIVITY_MS);
  return others.every((d) => known(d) && same(d.p, person));
}

function parseHold(raw) {
  try {
    const at = JSON.parse(raw).share_at;
    return Number.isFinite(at) ? at : 0;
  } catch (e) { return 0; }
}

// Pura (se prueba sola). Con limit = 1 es EXACTAMENTE la regla de siempre: entra el equipo que ya estaba, o cualquiera si
// el anterior lleva más de 2 días sin conectarse. Con limit > 1 caben hasta `limit` equipos activos de UNA persona, o uno
// por persona cuando son dos. Un equipo que ya estaba dentro con la misma persona nunca pierde su lugar por esta cuenta;
// solo se mira al que entra y al que cambia de persona. `share` (lo pide el equipo que comparte, tras avisar a su dueño)
// suelta los demás equipos y guarda un lugar para la otra persona.
function decideBinding(devices, deviceId, now, limit, { person, share = false, heldAt = 0 } = {}) {
  const live = devices.filter((d) => d.id === deviceId || now - d.last_seen <= INACTIVITY_MS);
  const mine = live.find((d) => d.id === deviceId);
  let others = live.filter((d) => d.id !== deviceId);
  let hold = now - heldAt <= SHARE_HOLD_MS ? heldAt : 0;
  const signedIn = !!person && person.length > 0;
  // Una app antigua, o sin sesión en este momento, no borra lo que ya se sabía de este equipo.
  let p = signedIn || !mine ? person : mine.p;
  // Con `p` y no con `person`: un invitado, o quien cerró sesión un momento, sigue siendo el equipo de quien ya se sabía.
  const isOther = (d) => !!p && p.length > 0 && known(d) && !same(d.p, p);

  if (share) {
    // Quien ya comparte conserva a la otra persona; sus propios equipos (y los de dueño desconocido) se sueltan.
    others = others.filter(isOther).slice(-1);
    hold = others.length ? 0 : now;
  } else {
    const settled = mine && (mine.p === undefined || !signedIn || same(mine.p, p));
    if (!settled) {
      const reason = refusal(others, p, limit, hold);
      if (reason) {
        // Entró sin cuenta y al iniciar sesión no cabe: suelta el lugar que ocupó, que puede ser el guardado para la otra persona.
        const passing = mine && Array.isArray(mine.p) && mine.p.length === 0;
        return passing ? { allowed: false, reason, binding: bindingOf(others, hold) } : { allowed: false, reason };
      }
    }
    if (others.some(isOther)) hold = 0; // la otra persona ya entró
  }

  const me = { id: deviceId, last_seen: now };
  if (p !== undefined) me.p = p;
  // Los equipos inactivos se sueltan; los activos se conservan (un equipo que entra SIN correo no echa a los demás).
  const binding = bindingOf([...others, me], hold);
  const guests = others.filter(isOther).length;
  return { allowed: true, binding, own: others.length - guests + 1, shared: guests > 0 };
}

function bindingOf(devices, hold) {
  const last = devices[devices.length - 1];
  const binding = { devices: devices.slice(-10), ...(last ? { device_id: last.id, last_seen: last.last_seen } : {}) };
  if (hold) binding.share_at = hold;
  return binding;
}

// Por qué no cabe un equipo de la persona `p` junto a `others`, o null si cabe.
function refusal(others, p, limit, hold) {
  if (others.length >= limit) return "device_limit";
  if (limit === 1) return null;
  // Personas distintas entre los equipos con sesión, contando a la que entra.
  const people = [];
  for (const names of [...others.filter(known).map((d) => d.p), ...(p && p.length ? [p] : [])]) {
    const i = people.findIndex((q) => same(q, names));
    if (i < 0) people.push(names);
    else people[i] = [...people[i], ...names];
  }
  const mineToo = !!p && others.some((d) => known(d) && same(d.p, p));
  if (people.length > MAX_PEOPLE) return "people_limit";
  if (people.length === MAX_PEOPLE) return others.length >= MAX_PEOPLE || mineToo ? "shared" : null;
  // Lugar guardado para la otra persona: cabe ella (o quien aún no inició sesión), no otro equipo de quien comparte.
  if (hold && others.length && (others.length >= MAX_PEOPLE || p === undefined || mineToo)) return "shared";
  return null;
}

async function handleAi(request, env) {
  const text = await request.text();
  if (text.length > AI_MAX_BODY) return json({ error: { message: "Request too big" } }, 413);
  let body;
  try { body = JSON.parse(text); } catch (e) { return json({ error: { message: "Invalid JSON body" } }, 400); }
  const messages = body && body.messages;
  if (!Array.isArray(messages) || messages.length === 0) return json({ error: { message: "messages[] is required" } }, 400);
  const maxTokens = Math.min(AI_MAX_TOKENS, Math.max(1, Math.floor(Number(body.max_tokens)) || 2048));

  // Límite por red y día, contado ANTES de llamar al modelo. Sin la puerta, el de siempre: clave KV `ai:<red>:<yyyymmdd>`.
  const limits = { ["ai:" + network(request)]: AI_DAILY_LIMIT };
  const counted = await countToday(env, limits);
  const rlKey = `ai:${network(request)}:${today()}`;
  const used = counted === null ? parseInt((await env.LICENSES.get(rlKey)) || "0", 10) : 0;
  if (counted === false || used >= AI_DAILY_LIMIT) return json({ error: { message: "Daily AI limit reached, try again tomorrow" } }, 429);

  // Prueba cada modelo en orden; usa el primero que responda. Un modelo deprecado (5028) o caído lanza
  // y se pasa al siguiente. Solo si TODOS fallan devolvemos 500 (y la app cae a su fallback keyless).
  // ANTI-INVENCION (condicional): si la petición viene del generador de LISTAS IA de la app, se
  // añade un system message extra que refuerza la regla "cero canciones inventadas". Solo para
  // playlists — ver AI_PLAYLIST_SYSTEM_MARKER arriba (las traducciones pasan IGUAL que antes).
  const isPlaylistRequest = messages.some(
    (m) => m && m.role === "system" && typeof m.content === "string" &&
      m.content.includes(AI_PLAYLIST_SYSTEM_MARKER)
  );
  const effectiveMessages = isPlaylistRequest ? messages.concat(AI_ANTI_HALLUCINATION_BOOST) : messages;
  let result = null;
  let usedModel = null;
  let lastErr = "no model available";
  for (const model of AI_MODELS) {
    try {
      const r = await env.AI.run(model, { messages: effectiveMessages, max_tokens: maxTokens });
      if (r && typeof r.response === "string") { result = r; usedModel = model; break; }
    } catch (e) {
      lastErr = (e && e.message) ? e.message : String(e);
    }
  }
  if (!result) {
    if (counted) await countToday(env, limits, -1);
    return json({ error: { message: "Workers AI error: " + lastErr } }, 500);
  }

  if (counted === null) await env.LICENSES.put(rlKey, String(used + 1), { expirationTtl: 172800 });
  // "model" expone QUÉ eslabón respondió: la cascada conmuta en silencio y desde fuera era
  // imposible distinguir un 70B correcto de un relleno inventando canciones (2026-09-04 — el
  // diagnóstico requirió inferir por velocidad/estilo). La app ignora el campo (solo Lee el
  // choices[].message.content), así que es aditivo y retrocompatible.
  return json({ model: usedModel, choices: [{ message: { role: "assistant", content: result.response || "" } }] });
}

async function handleDemo(request, env) {
  let body;
  try { body = await request.json(); } catch (e) { return json({ status: "invalid" }, 400); }
  const deviceId = body && body.device_id;
  if (!isId(deviceId)) return json({ status: "invalid" }, 400);
  const start = body.start === true;
  try {
    const now = Date.now();
    const k = "demo:" + deviceId;
    const existing = await env.LICENSES.get(k);
    let started;
    if (existing) {
      started = parseInt(existing, 10);
      if (!Number.isFinite(started)) started = now;
    } else if (start) {
      const limits = { ["demo:" + (await crowd(request))]: DEMOS_PER_NETWORK, demos: DEMOS_PER_DAY };
      if ((await countToday(env, limits)) === false) return json({ status: "error" });
      started = now;
      await env.LICENSES.put(k, String(started));
    } else {
      return json({ status: "none", server_time: now });
    }
    return json({ status: "ok", demo_started_at: started, server_time: now });
  } catch (e) {
    return json({ status: "error" });
  }
}

function json(obj, status = 200) {
  return new Response(JSON.stringify(obj), {
    status,
    headers: { "content-type": "application/json" },
  });
}

async function verifyGumroad(productId, licenseKey) {
  try {
    const form = new URLSearchParams();
    form.set("product_id", productId);
    form.set("license_key", licenseKey);
    form.set("increment_uses_count", "false");
    const res = await fetch(GUMROAD_VERIFY, {
      method: "POST",
      headers: { "content-type": "application/x-www-form-urlencoded" },
      body: form.toString(),
    });
    const data = await res.json();
    if (!data || data.success !== true) return { status: "invalid" };
    const p = data.purchase || {};

    // Access follows the PAID period, automatically:
    //  - A cancellation alone does NOT end access — the subscriber keeps the month they already paid for.
    //  - "ended" only once subscription_ended_at / subscription_failed_at is in the PAST. Then the app
    //    cuts on its next check and resumes automatically when Gumroad reports a fresh active charge.
    const now = Date.now();
    const isPast = (t) => {
      if (!t) return false;
      const ms = typeof t === "number" ? (t < 1e12 ? t * 1000 : t) : Date.parse(t);
      return Number.isFinite(ms) ? ms <= now : true;
    };
    // Dueño 2026-12-28: un pago devuelto (reembolso o contracargo) deja de activar. En una suscripción, `refunded` habla solo del
    // PRIMER pago: quien recibió ese mes de vuelta y sigue pagando no pierde nada; se corta cuando además está cancelada.
    const recurring = "subscription_ended_at" in p || "subscription_cancelled_at" in p;
    const refunded = p.refunded === true && (!recurring || !!p.subscription_cancelled_at);
    const paidBack = refunded || p.chargebacked === true || (p.disputed === true && p.dispute_won !== true);
    const ended = paidBack || isPast(p.subscription_ended_at) || isPast(p.subscription_failed_at);
    return { status: ended ? "ended" : "active", email: p.email };
  } catch (e) {
    return { status: "error" };
  }
}

