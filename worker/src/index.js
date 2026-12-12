// Battery relay API: the hub phone POSTs readings, the viewer GETs them.
// Optional: Tuya smart-plug switching (see tuya.js).
import { plugStatus, setSwitch } from "./tuya.js";

const JSON_HEADERS = { "content-type": "application/json" };
const CORS = {
  "access-control-allow-origin": "*",
  "access-control-allow-headers": "content-type, x-hub-key, x-view-key",
  "access-control-allow-methods": "GET, POST, OPTIONS",
};
const STALE_AFTER_SECONDS = 120;
const MAX_HISTORY_HOURS = 168;

const reply = (body, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { ...JSON_HEADERS, ...CORS } });

/** Constant-time string comparison, so response timing cannot leak the key. */
function safeEqual(a, b) {
  if (typeof a !== "string" || typeof b !== "string" || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

const hasKey = (req, header, secret) => Boolean(secret) && safeEqual(req.headers.get(header) ?? "", secret);

async function postReading(req, env) {
  if (!hasKey(req, "x-hub-key", env.HUB_KEY)) return reply({ error: "unauthorized" }, 401);

  let body;
  try { body = await req.json(); } catch { return reply({ error: "invalid json" }, 400); }

  const soc = Number(body.soc);
  const volts = body.volts == null ? null : Number(body.volts);
  const t = Number.isFinite(Number(body.ts)) ? Math.floor(Number(body.ts)) : Math.floor(Date.now() / 1000);
  if (!Number.isInteger(soc) || soc < 0 || soc > 100) return reply({ error: "soc must be 0-100" }, 400);

  await env.DB.prepare("INSERT INTO reading (t, soc, volts) VALUES (?, ?, ?)").bind(t, soc, volts).run();
  return reply({ ok: true });
}

async function getLatest(env) {
  const row = await env.DB.prepare("SELECT t, soc, volts FROM reading ORDER BY t DESC LIMIT 1").first();
  if (!row) return reply({ error: "no readings yet" }, 404);
  const ageSeconds = Math.max(0, Math.floor(Date.now() / 1000) - row.t);
  return reply({ ...row, ageSeconds, stale: ageSeconds > STALE_AFTER_SECONDS });
}

async function getHistory(url, env) {
  const hours = Math.min(Math.max(Number(url.searchParams.get("hours")) || 24, 1), MAX_HISTORY_HOURS);
  const since = Math.floor(Date.now() / 1000) - hours * 3600;
  const { results } = await env.DB.prepare("SELECT t, soc FROM reading WHERE t >= ? ORDER BY t").bind(since).all();
  return reply({ hours, readings: results });
}

const deviceIds = (env) => String(env.TUYA_DEVICE_IDS ?? "").split(",").map((id) => id.trim()).filter(Boolean);

async function getSwitches(env) {
  const ids = deviceIds(env);
  if (!ids.length) return reply({ error: "no devices configured" }, 404);
  try { return reply({ devices: await plugStatus(env, ids) }); }
  catch (e) { return reply({ error: e.message }, 503); }
}

async function postSwitch(req, env) {
  let body;
  try { body = await req.json(); } catch { return reply({ error: "invalid json" }, 400); }
  if (!deviceIds(env).includes(body.device)) return reply({ error: "unknown device" }, 400);
  if (typeof body.on !== "boolean") return reply({ error: "on must be true or false" }, 400);
  try { await setSwitch(env, body.device, body.code || "switch_1", body.on); return reply({ ok: true }); }
  catch (e) { return reply({ error: e.message }, 503); }
}

export default {
  async fetch(req, env) {
    const url = new URL(req.url);
    if (req.method === "OPTIONS") return new Response(null, { status: 204, headers: CORS });

    if (url.pathname === "/api/reading" && req.method === "POST") return postReading(req, env);

    if (req.method === "GET" && (url.pathname === "/api/latest" || url.pathname === "/api/history")) {
      if (!hasKey(req, "x-view-key", env.VIEW_KEY)) return reply({ error: "unauthorized" }, 401);
      return url.pathname === "/api/latest" ? getLatest(env) : getHistory(url, env);
    }
    if (url.pathname === "/api/switches" && req.method === "GET") {
      return hasKey(req, "x-view-key", env.VIEW_KEY) ? getSwitches(env) : reply({ error: "unauthorized" }, 401);
    }
    if (url.pathname === "/api/switch" && req.method === "POST") {
      return hasKey(req, "x-view-key", env.VIEW_KEY) ? postSwitch(req, env) : reply({ error: "unauthorized" }, 401);
    }
    return reply({ error: "not found" }, 404);
  },
};
