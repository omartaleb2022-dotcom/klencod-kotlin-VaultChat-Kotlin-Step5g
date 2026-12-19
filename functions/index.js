"use strict";

const functions = require("firebase-functions");
const admin = require("firebase-admin");

admin.initializeApp();
const db = admin.database();

function tokensFromUser(user) {
  if (!user || typeof user !== "object") return [];
  const values = Object.values(user.fcmTokens || {}).filter(v => typeof v === "string" && v.length > 20);
  if (typeof user.fcmToken === "string" && user.fcmToken.length > 20) values.push(user.fcmToken);
  return [...new Set(values)];
}

async function sendToUser(uid, data, ttlMs) {
  if (!uid) return;
  const snap = await db.ref(`users/${uid}`).get();
  const tokens = tokensFromUser(snap.val());
  if (!tokens.length) return;

  // FCM data-only payload؛ تطبيق Android يبني الإشعار محلياً داخل Kotlin.
  const android = { priority: "high", ttl: ttlMs };
  if (data.kind === "call") android.collapseKey = "incoming-call";
  const result = await admin.messaging().sendEachForMulticast({
    tokens,
    data: Object.fromEntries(Object.entries(data).map(([k, v]) => [k, String(v ?? "")])),
    android,
  });

  // تنظيف الرموز القديمة/غير الصالحة حتى لا تتراكم في users/{uid}/fcmTokens.
  const invalid = [];
  result.responses.forEach((response, index) => {
    const code = response.error && response.error.code;
    if (code === "messaging/registration-token-not-registered" || code === "messaging/invalid-registration-token") {
      invalid.push(tokens[index]);
    }
  });
  if (invalid.length) {
    const current = snap.child("fcmTokens").val() || {};
    const updates = {};
    for (const [key, value] of Object.entries(current)) {
      if (invalid.includes(value)) updates[`fcmTokens/${key}`] = null;
    }
    if (invalid.includes(snap.child("fcmToken").val())) updates.fcmToken = null;
    if (Object.keys(updates).length) await db.ref(`users/${uid}`).update(updates);
  }
}

/** مكالمة واردة: incoming/{calleeUid} = {callId, from, name, photo, code, video}. */
exports.incomingCallPush = functions.database.ref("incoming/{uid}").onWrite(async (change, context) => {
  const after = change.after.val();
  const before = change.before.val();
  if (!after || !after.callId || !after.from) return null;
  // أرسل عند إنشاء المكالمة أو عند استبدال مكالمة سابقة بمعرّف جديد.
  if (before && before.callId === after.callId) return null;
  const isVideo = after.video === true || after.video === "true";
  return sendToUser(context.params.uid, {
    kind: "call",
    tag: "call",
    peer: after.from,
    callId: after.callId,
    title: after.name || "مكالمة واردة",
    body: isVideo ? "مكالمة فيديو واردة" : "مكالمة صوتية واردة",
    video: isVideo ? "true" : "false",
  }, 55 * 1000);
});

/** رسالة جديدة: chats/{sortedUidA_sortedUidB}/messages/{messageId}. */
exports.chatMessagePush = functions.database.ref("chats/{chatId}/messages/{messageId}").onCreate(async (snapshot, context) => {
  const msg = snapshot.val() || {};
  const from = String(msg.from || "");
  if (!from || msg.del === true) return null;

  // chatId في التطبيق يُبنى من uidين مرتبين أبجدياً بواسطة chatId(a,b).
  const participants = String(context.params.chatId).split("_");
  if (participants.length < 2) return null;
  if (!participants.includes(from)) return null;
  const receiver = participants.find(uid => uid !== from);
  if (!receiver) return null;

  const senderSnap = await db.ref(`users/${from}`).get();
  const sender = senderSnap.val() || {};
  const type = String(msg.type || "text");
  let body = String(msg.text || "").trim();
  if (!body) {
    if (type === "voice" || msg.kind === "audio") body = "🎤 رسالة صوتية";
    else if (msg.kind === "image") body = "📷 صورة";
    else if (msg.kind === "video") body = "🎬 فيديو";
    else if (type === "file" || msg.kind === "file") body = String(msg.name || "📎 ملف");
    else body = "لديك رسالة جديدة";
  }
  return sendToUser(receiver, {
    kind: "message",
    tag: "chat",
    peer: from,
    notificationId: context.params.messageId,
    title: String(sender.name || "رسالة جديدة"),
    body: body.slice(0, 180),
  }, 24 * 60 * 60 * 1000);
});
