// Minimal Tuya Cloud client for smart plugs: signed requests, token caching, a daily call budget,
// a status cache, and a pause after the platform reports its quota is used up.

const enc = new TextEncoder();
const QUOTA_ERROR_CODE = 28841004;      // Tuya: trial quota exhausted
const TOKEN_EXPIRED_CODES = [1010, 1011];
const QUOTA_PAUSE_MS = 45 * 60 * 1000;
const STATUS_CACHE_MS = 60 * 1000;

const hex = (buffer) => [...new Uint8Array(buffer)].map((b) => b.toString(16).padStart(2, "0")).join("");
const sha256 = async (text) => hex(await crypto.subtle.digest("SHA-256", enc.encode(text)));

async function hmacSha256(secret, text) {
  const key = await crypto.subtle.importKey("raw", enc.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return hex(await crypto.subtle.sign("HMAC", key, enc.encode(text))).toUpperCase();
}

// ---- tiny key/value helpers on the D1 `kv` table ----
async function kvGet(env, key) {
  const row = await env.DB.prepare("SELECT v FROM kv WHERE k = ?").bind(key).first();
  return row ? JSON.parse(row.v) : null;
}
const kvSet = (env, key, value) =>
  env.DB.prepare("INSERT INTO kv (k, v) VALUES (?, ?) ON CONFLICT(k) DO UPDATE SET v = excluded.v")
    .bind(key, JSON.stringify(value)).run();

// ---- signed request ----
async function signedFetch(env, method, path, { body = "", token = "" } = {}) {
  const t = Date.now().toString();
  const stringToSign = [method, await sha256(body), "", path].join("\n");
  const sign = await hmacSha256(env.TUYA_ACCESS_SECRET, env.TUYA_ACCESS_ID + token + t + stringToSign);
  const headers = { client_id: env.TUYA_ACCESS_ID, sign, t, sign_method: "HMAC-SHA256" };
  if (token) headers.access_token = token;
  if (body) headers["content-type"] = "application/json";
  const res = await fetch(env.TUYA_BASE_URL + path, { method, headers, body: body || undefined });
  return res.json();
}

async function accessToken(env, forceRefresh = false) {
  const cached = await kvGet(env, "tuya_token");
  if (!forceRefresh && cached && Date.now() < cached.expiresAt) return cached.token;

  const reply = await signedFetch(env, "GET", "/v1.0/token?grant_type=1");
  if (!reply.success) throw new Error(`Tuya token request failed: ${reply.code} ${reply.msg}`);
  const token = reply.result.access_token;
  await kvSet(env, "tuya_token", { token, expiresAt: Date.now() + (reply.result.expire_time - 300) * 1000 });
  return token;
}

// ---- daily budget: protects the free monthly allowance ----
const today = () => new Date().toISOString().slice(0, 10);

async function spendBudget(env, essential) {
  const soft = Number(env.TUYA_DAILY_SOFT_LIMIT ?? 500);   // reads stop here
  const hard = Number(env.TUYA_DAILY_HARD_LIMIT ?? 800);   // commands stop here
  const usage = await kvGet(env, "tuya_usage");
  const used = usage?.day === today() ? usage.count : 0;
  if (used >= (essential ? hard : soft)) throw new Error(`Tuya call budget for today is used (${used})`);
  await kvSet(env, "tuya_usage", { day: today(), count: used + 1 });
}

async function assertNotPaused(env) {
  const block = await kvGet(env, "tuya_block");
  if (block && Date.now() < block.until) throw new Error("Tuya cloud paused: its quota was reported as used up");
}

/** One Tuya call with budget, pause-on-quota-error and a single token refresh retry. */
export async function tuyaCall(env, method, path, body = "", { essential = false } = {}) {
  await assertNotPaused(env);
  await spendBudget(env, essential);

  for (let attempt = 0; attempt < 2; attempt++) {
    const token = await accessToken(env, attempt > 0);
    const reply = await signedFetch(env, method, path, { body, token });
    if (reply.success) return reply.result;
    if (attempt === 0 && TOKEN_EXPIRED_CODES.includes(reply.code)) continue;
    if (reply.code === QUOTA_ERROR_CODE) await kvSet(env, "tuya_block", { until: Date.now() + QUOTA_PAUSE_MS });
    throw new Error(`Tuya ${path} failed: ${reply.code} ${reply.msg}`);
  }
}

/** Status of all plugs in ONE call, cached for a minute so any number of viewers costs one call. */
export async function plugStatus(env, deviceIds) {
  const cached = await kvGet(env, "tuya_status");
  if (cached && Date.now() - cached.at < STATUS_CACHE_MS) return cached.value;
  const value = await tuyaCall(env, "GET", `/v1.0/devices/status?device_ids=${deviceIds.join(",")}`);
  await kvSet(env, "tuya_status", { at: Date.now(), value });
  return value;
}

/** Switch a plug. Commands are "essential": they keep working after the read budget is spent. */
export async function setSwitch(env, deviceId, code, on) {
  const body = JSON.stringify({ commands: [{ code, value: Boolean(on) }] });
  const result = await tuyaCall(env, "POST", `/v1.0/devices/${deviceId}/commands`, body, { essential: true });
  await env.DB.prepare("DELETE FROM kv WHERE k = 'tuya_status'").run();   // next read shows the real state
  return result;
}
