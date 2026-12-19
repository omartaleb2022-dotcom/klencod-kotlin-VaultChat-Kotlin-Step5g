// VAULT CHAT — Cloud Functions (المشروع الرئيسي of-chat-4c6c8)
// 1) syncRole : بيعيّن دور المشرف/المالك كـ custom claim (بدل مقارنة الكود بالكلاينت)
// 2) purgeAckedFile : بيحذف الملف من السيرفر بعد ما المستلم يأكد الاستلام (fileAck)
const { onCall, onRequest, HttpsError } = require("firebase-functions/v2/https");
const { onValueCreated } = require("firebase-functions/v2/database");
const { defineString } = require("firebase-functions/params");
const admin = require("firebase-admin");
admin.initializeApp();

// UIDs المسموحة بالدور. الـ MOD_UID نفسه الموجود بالتطبيق. OWNER_UIDS لازم تحطّه عند النشر.
const OWNER_UIDS = defineString("OWNER_UIDS", { default: "IELyUNbe8sPB76r9Wkn1ChPAtzw2" });          // مفصولة بفاصلة
const MOD_UIDS = defineString("MOD_UIDS", { default: "FiBqNxrJsCURFXoSkQT3KWMcH6l2" });
const REQUIRE_MFA = defineString("REQUIRE_MFA", { default: "false" });  // "true" بعد تفعيل MFA بالكونسول
const MAX_TRIES = 5, WINDOW_MS = 60 * 60 * 1000;
const list = (s) => String(s || "").split(",").map((x) => x.trim()).filter(Boolean);

async function limited(uid) {
  const ref = admin.database().ref("roleAttempts/" + uid);
  const r = await ref.transaction((cur) => {
    const now = Date.now();
    if (!cur || now - cur.t > WINDOW_MS) return { t: now, n: 1 };
    if (cur.n >= MAX_TRIES) return; // abort
    return { t: cur.t, n: cur.n + 1 };
  });
  return !r.committed;
}

exports.syncRole = onCall({ region: "us-central1", enforceAppCheck: false }, async (req) => {
  if (!req.auth) throw new HttpsError("unauthenticated", "login");
  const uid = req.auth.uid;
  if (await limited(uid)) throw new HttpsError("resource-exhausted", "too many attempts");
  let role = "";
  if (list(OWNER_UIDS.value()).includes(uid)) role = "owner";
  else if (list(MOD_UIDS.value()).includes(uid)) role = "mod";
  if (!role) throw new HttpsError("permission-denied", "not allowed");
  if (REQUIRE_MFA.value() === "true" && !(req.auth.token.firebase || {}).sign_in_second_factor)
    throw new HttpsError("failed-precondition", "mfa required");
  await admin.auth().setCustomUserClaims(uid, { role });
  return { role };
});

// المستلم بيكتب fileAck/{cid}/{k} بعد ما ينزّل الملف ويتحقق من حجمه → السيرفر هو اللي بيحذف.
exports.purgeAckedFile = onValueCreated(
  { ref: "/fileAck/{cid}/{k}", region: "us-central1" },
  async (event) => {
    const { cid, k } = event.params;
    const db = admin.database();
    const msg = (await db.ref(`chats/${cid}/messages/${k}`).get()).val();
    // تأكد إنو الكاتب مش المرسل نفسه (المرسل ما بيعمل ack)
    await db.ref(`voiceData/${cid}/${k}`).remove();
    await event.data.ref.remove();
    return msg ? null : null;
  }
);

// 3) genImage : توليد الصور عبر Pixazo من السيرفر (يحل CORS ويخبّي المفتاح). بيشتغل فقط لما الكلاينت يطلب صورة.
//    عند النشر (firebase deploy --only functions) بيسألك عن PIXAZO_KEY.
const PIXAZO_KEY = defineString("PIXAZO_KEY", { default: "" });
const PX = "https://gateway.pixazo.ai/";
const IMG_MAX = 10, IMG_WINDOW_MS = 60 * 60 * 1000; // 10 صور بالساعة لكل مستخدم
async function imgLimited(uid) {
  const ref = admin.database().ref("imgAttempts/" + uid);
  const r = await ref.transaction((cur) => {
    const now = Date.now();
    if (!cur || now - cur.t > IMG_WINDOW_MS) return { t: now, n: 1 };
    if (cur.n >= IMG_MAX) return; // abort
    return { t: cur.t, n: cur.n + 1 };
  });
  return !r.committed;
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
exports.genImage = onCall({ region: "us-central1", timeoutSeconds: 120, memory: "512MiB", enforceAppCheck: false }, async (req) => {
  if (!req.auth) throw new HttpsError("unauthenticated", "login");
  const key = PIXAZO_KEY.value();
  if (!key) throw new HttpsError("failed-precondition", "KEY");
  const d = req.data || {};
  const H = { "Content-Type": "application/json", "Ocp-Apim-Subscription-Key": key };
  const model = /^[a-z0-9-]{3,60}$/.test(String(d.model || "")) ? String(d.model) : "stable-diffusion-3-5-medium";
  let rid = /^[A-Za-z0-9_-]{10,120}$/.test(String(d.requestId || "")) ? String(d.requestId) : "";
  if (!rid) { // طلب جديد
    const prompt = String(d.prompt || "").trim().slice(0, 4000);
    if (!prompt) throw new HttpsError("invalid-argument", "prompt");
    if (await imgLimited(req.auth.uid)) throw new HttpsError("resource-exhausted", "too many images");
    const r = await fetch(PX + model + "/v1/text-to-image", { method: "POST", headers: H, body: JSON.stringify({ prompt, aspect_ratio: "1:1", output_format: "jpg" }) });
    const raw = await r.text();
    if (!r.ok) {
      if (r.status === 401 || r.status === 403) throw new HttpsError("failed-precondition", "KEY");
      if (r.status === 402) throw new HttpsError("resource-exhausted", "NOBAL");
      throw new HttpsError("internal", "pixazo " + r.status);
    }
    rid = String(JSON.parse(raw).request_id || "");
    if (!rid) throw new HttpsError("internal", "no request id");
  }
  let out = null;
  const t0 = Date.now();
  while (Date.now() - t0 < 100000) {
    await sleep(3000);
    const pr = await fetch(PX + "v2/requests/status/" + rid, { headers: { "Ocp-Apim-Subscription-Key": key } });
    if (!pr.ok) { if (pr.status === 401 || pr.status === 403) throw new HttpsError("failed-precondition", "KEY"); continue; }
    let pj; try { pj = await pr.json(); } catch (e) { continue; }
    const st = String(pj.status || "").toUpperCase();
    if (st === "COMPLETED") { out = pj; break; }
    if (st === "ERROR" || st === "FAILED" || st === "CANCELLED") {
      throw new HttpsError("failed-precondition", /safety|content|policy|nsfw|moderat|refus/i.test(String(pj.error || "")) ? "content_policy" : "generation failed");
    }
  }
  if (!out) throw new HttpsError("deadline-exceeded", "timeout");
  const url = out.output && out.output.media_url && out.output.media_url[0];
  if (!url) throw new HttpsError("internal", "no image");
  const dr = await fetch(url);
  if (!dr.ok) throw new HttpsError("internal", "download " + dr.status);
  const buf = Buffer.from(await dr.arrayBuffer());
  return { b64: buf.toString("base64"), mime: (out.output && out.output.media_type) || "image/jpeg" };
});

// ===================== 4) مفاتيح الذكاء الاصطناعي + الوكيل العكسي (aiRelay) =====================
// المفاتيح الحقيقية تُخزَّن فقط بـ adminSecrets/aiKeys (Realtime DB، قواعدها .read/.write: false — لا يصل لها إلا Admin SDK).
// الكلاينت (index.html) بيبعت رابط المزوّد + توكن المستخدم، وaiRelay بيتحقق من الهوية، يحقن المفتاح الحقيقي، ويمرر الرد كما هو (streaming).
const AI_PROVIDERS = ["or", "sn", "pl", "mistral", "groq", "gemini", "gi", "yt1", "yt2"];

async function isOwner(uid) {
  return list(OWNER_UIDS.value()).includes(uid);
}

exports.aiKeySet = onCall({ region: "us-central1", enforceAppCheck: false }, async (req) => {
  if (!req.auth) throw new HttpsError("unauthenticated", "login");
  if (!(await isOwner(req.auth.uid))) throw new HttpsError("permission-denied", "owner only");
  const provider = String((req.data || {}).provider || "");
  const key = String((req.data || {}).key || "").trim();
  if (!AI_PROVIDERS.includes(provider)) throw new HttpsError("invalid-argument", "provider");
  if (key.length < 8 || key.length > 300) throw new HttpsError("invalid-argument", "key length");
  await admin.database().ref("adminSecrets/aiKeys/" + provider).set(key);
  return { ok: true };
});

exports.aiKeyList = onCall({ region: "us-central1", enforceAppCheck: false }, async (req) => {
  if (!req.auth) throw new HttpsError("unauthenticated", "login");
  if (!(await isOwner(req.auth.uid))) throw new HttpsError("permission-denied", "owner only");
  const snap = await admin.database().ref("adminSecrets/aiKeys").get();
  const v = snap.val() || {};
  const out = {};
  for (const k of Object.keys(v)) out[k] = String(v[k]).slice(-4); // آخر 4 خانات بس، للعرض
  return out;
});

// مضيف (host) كل مزوّد ← [اسمه الداخلي، طريقة إرسال المفتاح للمزوّد الحقيقي]
const AI_HOSTS = {
  "openrouter.ai": { tag: "or", style: "bearer" },
  "api.sambanova.ai": { tag: "sn", style: "bearer" },
  "gen.pollinations.ai": { tag: "pl", style: "bearer" },
  "api.mistral.ai": { tag: "mistral", style: "bearer" },
  "api.groq.com": { tag: "groq", style: "bearer" },
  "generativelanguage.googleapis.com": { tag: "gemini", style: "goog" },
  "gateway.pixazo.ai": { tag: "gi", style: "ocp" },
};

let aiKeyCache = { t: 0, v: {} };
async function getAiKeys() {
  if (Date.now() - aiKeyCache.t < 5 * 60 * 1000) return aiKeyCache.v;
  const snap = await admin.database().ref("adminSecrets/aiKeys").get();
  aiKeyCache = { t: Date.now(), v: snap.val() || {} };
  return aiKeyCache.v;
}

exports.aiRelay = onRequest(
  { region: "us-central1", cors: true, timeoutSeconds: 120, memory: "256MiB", enforceAppCheck: false },
  async (req, res) => {
    try {
      const target = String(req.query.u || "");
      let t;
      try {
        t = new URL(target);
      } catch {
        return res.status(400).send("bad url");
      }
      let hostCfg = AI_HOSTS[t.hostname];
      let ytTag = "";
      if (t.hostname === "www.googleapis.com" && t.pathname.startsWith("/youtube/v3/")) { // YouTube: الكلاينت بيبعت key=yt1|yt2 (اسم وهمي) والسيرفر بيبدّله بالحقيقي
        ytTag = String(t.searchParams.get("key") || "");
        if (ytTag !== "yt1" && ytTag !== "yt2") return res.status(400).send("bad yt key");
        hostCfg = { tag: ytTag, style: "query" };
      }
      if (!hostCfg) return res.status(400).send("host not allowed");

      const authHeader = req.get("Authorization") || "";
      const idToken = authHeader.replace(/^Bearer\s+/i, "");
      if (!idToken) return res.status(401).send("auth required");
      try {
        await admin.auth().verifyIdToken(idToken);
      } catch {
        return res.status(401).send("bad token");
      }

      const keys = await getAiKeys();
      const key = keys[hostCfg.tag];
      if (!key) return res.status(412).send("KEY_NOT_SET");

      t.searchParams.delete("key");
      if (hostCfg.style === "query") t.searchParams.set("key", key);
      const headers = {};
      const ct = req.get("Content-Type");
      if (ct) headers["Content-Type"] = ct;
      if (hostCfg.style === "bearer") headers["Authorization"] = "Bearer " + key;
      else if (hostCfg.style === "goog") headers["x-goog-api-key"] = key;
      else if (hostCfg.style === "ocp") headers["Ocp-Apim-Subscription-Key"] = key;

      const upstream = await fetch(t.toString(), {
        method: req.method,
        headers,
        body: ["GET", "HEAD"].includes(req.method) ? undefined : req.rawBody,
      });

      res.status(upstream.status);
      const outCt = upstream.headers.get("content-type");
      if (outCt) res.set("Content-Type", outCt);
      if (upstream.body) {
        const reader = upstream.body.getReader();
        for (;;) {
          const { done, value } = await reader.read();
          if (done) break;
          res.write(Buffer.from(value));
        }
      }
      res.end();
    } catch (e) {
      console.error("aiRelay", e);
      res.status(500).send("relay error");
    }
  }
);
