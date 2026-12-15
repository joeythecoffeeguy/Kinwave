export default (function () {
// Kinwave Door: greets people who ask to join a group, shows a short form, and lets the admins decide.
// Answers are passed to the group's admins and are not stored here. Only chat ids and a message id are
// kept, for 30 days, so that Approve, Decline and "Delete my answers" can work.

const enc = new TextEncoder();
const hex = (buf) => [...new Uint8Array(buf)].map((b) => b.toString(16).padStart(2, "0")).join("");

async function hmac(keyBytes, msg) {
  const key = await crypto.subtle.importKey("raw", keyBytes, { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return crypto.subtle.sign("HMAC", key, enc.encode(msg));
}

function sameText(a, b) {
  if (typeof a !== "string" || typeof b !== "string" || a.length !== b.length) return false;
  let d = 0;
  for (let i = 0; i < a.length; i++) d |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return d === 0;
}

const esc = (s) => String(s ?? "").replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
const json = (o, status = 200) => new Response(JSON.stringify(o), { status, headers: { "content-type": "application/json", "cache-control": "no-store" } });
const REQ_TTL = 30 * 24 * 3600;

async function cfg(env) {
  const raw = await env.KV.get("cfg");
  return raw ? JSON.parse(raw) : null;
}

async function tg(token, method, body) {
  const r = await fetch(`https://api.telegram.org/bot${token}/${method}`, {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify(body || {}),
  });
  let o = null;
  try {
    o = await r.json();
  } catch (e) {}
  return o || { ok: false, description: "no answer" };
}

/** Telegram's own proof that a form was opened by this person in a Telegram app. Returns the user, or null. */
async function checkInitData(initData, token) {
  if (!initData || initData.length > 8192) return null;
  const p = new URLSearchParams(initData);
  const hash = p.get("hash");
  if (!hash) return null;
  const lines = [];
  for (const [k, v] of p) if (k !== "hash") lines.push(`${k}=${v}`);
  lines.sort();
  const secret = await hmac(enc.encode("WebAppData"), token);
  const want = hex(await hmac(secret, lines.join("\n")));
  if (!sameText(want, hash)) return null;
  const age = Date.now() / 1000 - Number(p.get("auth_date") || 0);
  if (!(age < 24 * 3600)) return null;
  try {
    return JSON.parse(p.get("user"));
  } catch (e) {
    return null;
  }
}

/** Kinwave's proof: a time and a signature made with a secret that only signed Kinwave builds hold. */
async function checkKinwave(kw, userId, env) {
  if (!kw || !env.KW_SECRET) return false;
  const dot = kw.indexOf(".");
  if (dot < 1) return false;
  const ts = kw.slice(0, dot), sig = kw.slice(dot + 1);
  if (Math.abs(Date.now() / 1000 - Number(ts)) > 20 * 60) return false;
  const want = hex(await hmac(enc.encode(env.KW_SECRET), `${ts}:${userId}`));
  return sameText(want, sig);
}

async function isAdmin(token, chatId, userId) {
  const r = await tg(token, "getChatMember", { chat_id: chatId, user_id: userId });
  return r.ok && (r.result.status === "creator" || r.result.status === "administrator");
}

const groupKey = (g) => `group:${g}`;
const reqKey = (g, u) => `req:${g}:${u}`;
const getJson = async (env, k) => {
  const raw = await env.KV.get(k);
  return raw ? JSON.parse(raw) : null;
};

function sobrietyText(date) {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(date || "");
  if (!m) return null;
  const d = new Date(Date.UTC(+m[1], +m[2] - 1, +m[3]));
  const now = new Date();
  if (isNaN(d) || d > now || +m[1] < 1930) return null;
  let months = (now.getUTCFullYear() - d.getUTCFullYear()) * 12 + now.getUTCMonth() - d.getUTCMonth();
  if (now.getUTCDate() < d.getUTCDate()) months--;
  const y = Math.floor(months / 12), mo = months % 12;
  let age;
  if (months <= 0) {
    const days = Math.max(0, Math.floor((now - d) / 86400000));
    age = days === 1 ? "1 day" : `${days} days`;
  } else {
    age = [y ? `${y} yr` : "", mo ? `${mo} mo` : ""].filter(Boolean).join(" ");
  }
  const names = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];
  return `${+m[3]} ${names[+m[2] - 1]} ${m[1]} · ${age}`;
}

// ---------- the form's two calls ----------

async function apiCheck(request, env) {
  const c = await cfg(env);
  if (!c) return json({ ok: false, why: "setup" });
  const b = await request.json().catch(() => ({}));
  const user = await checkInitData(b.initData, c.token);
  if (!user) return json({ ok: false, why: "telegram" });
  const g = String(b.g || "");
  const group = await getJson(env, groupKey(g));
  const req = await getJson(env, reqKey(g, user.id));
  if (!group || !req) return json({ ok: false, why: "norequest" });
  if (req.status !== "asked") return json({ ok: false, why: req.status });
  const kinwave = await checkKinwave(b.kw, user.id, env);
  if (group.strict === true && !kinwave) {
    if (!req.blockedTold) {
      req.blockedTold = true;
      await env.KV.put(reqKey(g, user.id), JSON.stringify(req), { expirationTtl: REQ_TTL });
      await tg(c.token, "sendMessage", {
        chat_id: group.adminChat || group.setupBy,
        parse_mode: "HTML",
        text: `<b>Blocked at the door</b>\nSomeone asked to join <b>${esc(group.title)}</b> from an app that is not Kinwave. They were told this group needs Kinwave. Their request stays open in Telegram's own list if you want to let them in by hand.`,
      });
    }
    return json({ ok: false, why: "kinwave", title: group.title });
  }
  return json({ ok: true, title: group.title, kinwave, first: user.first_name || "" });
}

async function apiSubmit(request, env) {
  const c = await cfg(env);
  if (!c) return json({ ok: false, why: "setup" });
  const b = await request.json().catch(() => ({}));
  const user = await checkInitData(b.initData, c.token);
  if (!user) return json({ ok: false, why: "telegram" });
  const g = String(b.g || "");
  const group = await getJson(env, groupKey(g));
  const req = await getJson(env, reqKey(g, user.id));
  if (!group || !req) return json({ ok: false, why: "norequest" });
  if (req.status !== "asked") return json({ ok: false, why: req.status });
  const kinwave = await checkKinwave(b.kw, user.id, env);
  if (group.strict === true && !kinwave) return json({ ok: false, why: "kinwave" });

  const a = b.answers || {};
  const first = String(a.first || "").trim().slice(0, 24);
  const initial = String(a.initial || "").trim().slice(0, 1).toUpperCase();
  const fellowship = String(a.fellowship || "").trim().slice(0, 24);
  const invited = String(a.invited || "").trim().slice(0, 40);
  const sober = sobrietyText(String(a.sober || ""));
  if (!first || !initial || !sober || !fellowship || a.promise !== true) return json({ ok: false, why: "missing" });

  const text =
    `<b>New request</b> · ${esc(group.title)}\n\n` +
    `<b>${esc(first)} ${esc(initial)}.</b>\n` +
    `Sober since: <b>${esc(sober)}</b>\n` +
    `Fellowship: <b>${esc(fellowship)}</b>\n` +
    `Invited by: <b>${esc(invited || "not given")}</b>\n` +
    `App: <b>${kinwave ? "✓ Kinwave" : "not Kinwave"}</b>\n` +
    `Promised to keep what is shared private.`;
  const sent = await tg(c.token, "sendMessage", {
    chat_id: group.adminChat || group.setupBy,
    parse_mode: "HTML",
    text,
    reply_markup: {
      inline_keyboard: [
        [{ text: "✓ Approve", callback_data: `a:${g}:${user.id}` }, { text: "✕ Decline", callback_data: `d:${g}:${user.id}` }],
        [{ text: "💬 Ask a question first", callback_data: `q:${g}:${user.id}` }],
      ],
    },
  });
  if (!sent.ok) return json({ ok: false, why: "admins" });
  req.status = "sent";
  req.adminChat = sent.result.chat.id;
  req.adminMsg = sent.result.message_id;
  req.label = `${first} ${initial}.`;
  req.kinwave = kinwave;
  await env.KV.put(reqKey(g, user.id), JSON.stringify(req), { expirationTtl: REQ_TTL });
  await env.KV.put(`pend:${user.id}`, g, { expirationTtl: REQ_TTL });
  await tg(c.token, "sendMessage", {
    chat_id: req.userChat,
    text: "Form sent ✓\n\nThe admins have your answers. You'll hear from me as soon as they decide.",
    reply_markup: { inline_keyboard: [[{ text: "🗑 Delete my answers", callback_data: `x:${g}` }]] },
  });
  return json({ ok: true });
}

// ---------- the nudge towards Kinwave ----------

const nudgeKey = (g, u) => `nudge:${g}:${u}`;
const NUDGE_DAYS = 10;
const nudgeRow = (c, g) => [
  { text: "Get Kinwave", url: `${c.base}/get` },
  { text: "I've switched ✓", web_app: { url: `${c.base}/form?m=s&g=${encodeURIComponent(g)}` } },
];

async function apiSwitched(request, env) {
  const c = await cfg(env);
  if (!c) return json({ ok: false, why: "setup" });
  const b = await request.json().catch(() => ({}));
  const user = await checkInitData(b.initData, c.token);
  if (!user) return json({ ok: false, why: "telegram" });
  const g = String(b.g || "");
  const kinwave = await checkKinwave(b.kw, user.id, env);
  if (!kinwave) return json({ ok: true, kinwave: false });
  await env.KV.delete(nudgeKey(g, user.id));
  const group = await getJson(env, groupKey(g));
  const req = await getJson(env, reqKey(g, user.id));
  if (group && req && req.kinwave === false) {
    req.kinwave = true;
    await env.KV.put(reqKey(g, user.id), JSON.stringify(req), { expirationTtl: REQ_TTL });
    await tg(c.token, "sendMessage", {
      chat_id: req.adminChat || group.adminChat || group.setupBy,
      parse_mode: "HTML",
      reply_to_message_id: req.adminMsg,
      allow_sending_without_reply: true,
      text: `<b>${esc(req.label)}</b> is now on Kinwave ✓`,
    });
  }
  return json({ ok: true, kinwave: true });
}

/** Runs every hour: one gentle reminder after 3 days, one after 7, then nothing more. */
async function remind(env) {
  const c = await cfg(env);
  if (!c) return;
  let cursor;
  do {
    const page = await env.KV.list({ prefix: "nudge:", cursor });
    for (const k of page.keys) {
      const n = await getJson(env, k.name);
      if (!n) continue;
      const days = (Date.now() - n.at) / 86400000;
      const due = n.sent === 0 ? days >= 3 : days >= 7;
      if (!due) continue;
      const last = n.sent >= 1;
      const r = await tg(c.token, "sendMessage", {
        chat_id: n.userChat,
        parse_mode: "HTML",
        text: last
          ? `Last reminder from me, promise.\n\n<b>${esc(n.title)}</b> works best in the Kinwave app. The button below is here whenever you're ready.`
          : `A gentle reminder 🧡\n\n<b>${esc(n.title)}</b> is meant for the Kinwave app. When you have a minute, you can get it below. No rush.`,
        reply_markup: { inline_keyboard: [nudgeRow(c, n.g)] },
      });
      if (last || !r.ok) await env.KV.delete(k.name);
      else {
        n.sent = 1;
        await env.KV.put(k.name, JSON.stringify(n), { expiration: Math.floor(n.at / 1000) + NUDGE_DAYS * 86400 });
      }
    }
    cursor = page.list_complete ? null : page.cursor;
  } while (cursor);
}

// ---------- Telegram updates ----------

async function onJoinRequest(r, env, c) {
  const g = String(r.chat.id);
  const group = await getJson(env, groupKey(g));
  if (!group) return;
  const req = { status: "asked", userChat: r.user_chat_id, link: r.invite_link?.invite_link || null, at: Date.now() };
  await env.KV.put(reqKey(g, r.from.id), JSON.stringify(req), { expirationTtl: REQ_TTL });
  const rows = [[{ text: "📝 Fill in the form", web_app: { url: `${c.base}/form?g=${encodeURIComponent(g)}` } }]];
  const second = [];
  if (group.guidelines) second.push({ text: "Group guidelines", callback_data: `g:${g}` });
  second.push({ text: "Not now", callback_data: `n:${g}` });
  rows.push(second);
  const only = group.strict === true ? "This group is for Kinwave members. " : "";
  await tg(c.token, "sendMessage", {
    chat_id: r.user_chat_id,
    parse_mode: "HTML",
    text: `Welcome 🙏\n\nYou asked to join <b>${esc(r.chat.title)}</b>.\n${only}A few short questions first; only the group's admins see your answers.`,
    reply_markup: { inline_keyboard: rows },
  });
}

async function onCommand(m, env, c) {
  const text = m.text || "";
  const cmd = text.split(/[\s@]/)[0].toLowerCase();
  const rest = text.replace(/^\S+\s*/, "");
  const chat = m.chat;
  const say = (t, extra) => tg(c.token, "sendMessage", { chat_id: chat.id, parse_mode: "HTML", text: t, ...extra });

  if (chat.type === "private") {
    if (cmd === "/start" || cmd === "/help") {
      await say(
        "I'm the Door. I greet people who ask to join a group, show them a short form, and pass their answers to the group's admins.\n\n" +
          "<b>For admins</b>\n1. Add me to your group as an admin with “Add members” allowed.\n2. In the group, send /setup\n3. Make an invite link with “Request admin approval” on, and share that link.\n\nOptional: add me to a separate admins' chat and send /admins there, so requests arrive in that chat."
      );
      return;
    }
    // Anything else in private: an answer for the admins, when a request is waiting.
    return onPrivateText(m, env, c);
  }

  if (chat.type !== "group" && chat.type !== "supergroup") return;
  if (!["/setup", "/admins", "/guidelines", "/kinwaveonly", "/door"].includes(cmd)) return;
  if (!m.from || !(await isAdmin(c.token, chat.id, m.from.id))) {
    await say("Only this group's admins can use that.");
    return;
  }
  const g = String(chat.id);

  if (cmd === "/admins") {
    const mine = (await getJson(env, `by:${m.from.id}`)) || [];
    if (!mine.length) {
      await say("First send /setup in the group people will join. Then come back here and send /admins.");
      return;
    }
    const names = [];
    for (const id of mine) {
      const group = await getJson(env, groupKey(id));
      if (!group || id === g) continue;
      group.adminChat = chat.id;
      await env.KV.put(groupKey(id), JSON.stringify(group));
      names.push(group.title);
    }
    await say(names.length ? `Done. Join requests for <b>${names.map(esc).join(", ")}</b> will arrive in this chat.` : "Nothing to link. Send /setup in the group people will join first.");
    return;
  }

  if (cmd === "/setup") {
    const me = await tg(c.token, "getChatMember", { chat_id: chat.id, user_id: c.botId });
    const can = me.ok && me.result.status === "administrator" && me.result.can_invite_users;
    if (!can) {
      await say("I need to be an admin here with “Add members” (invite users) allowed. Change that in the group's admin list, then send /setup again.");
      return;
    }
    const old = (await getJson(env, groupKey(g))) || {};
    const group = { ...old, title: chat.title, setupBy: m.from.id };
    await env.KV.put(groupKey(g), JSON.stringify(group));
    const mine = (await getJson(env, `by:${m.from.id}`)) || [];
    if (!mine.includes(g)) mine.push(g);
    await env.KV.put(`by:${m.from.id}`, JSON.stringify(mine));
    const probe = await tg(c.token, "sendMessage", { chat_id: m.from.id, text: `The Door is set up for “${chat.title}”. Join requests will arrive here, in this private chat, unless you link an admins' chat with /admins.` });
    await say(
      `The Door is on for <b>${esc(chat.title)}</b>.\n\n` +
        `<b>Next</b>\n1. Make an invite link with “Request admin approval” switched on, and share only that link.\n2. Kinwave only: <b>${group.strict === true ? "on" : "off"}</b>. ${group.strict === true ? "People on regular Telegram are stopped at the door." : "Everyone can fill in the form; people on regular Telegram get a friendly nudge to switch."} Change with /kinwaveonly on or off.\n3. Optional: /guidelines followed by your text.` +
        (probe.ok ? "" : `\n\n⚠️ I couldn't message you privately. Open @${c.botName}, press Start, then send /setup here again, or link an admins' chat with /admins.`)
    );
    return;
  }

  const group = await getJson(env, groupKey(g));
  if (!group) {
    await say("Send /setup here first.");
    return;
  }
  if (cmd === "/guidelines") {
    group.guidelines = rest.trim().slice(0, 3000) || null;
    await env.KV.put(groupKey(g), JSON.stringify(group));
    await say(group.guidelines ? "Guidelines saved. People will see a “Group guidelines” button when they ask to join." : "Guidelines removed.");
  } else if (cmd === "/kinwaveonly") {
    const v = rest.trim().toLowerCase();
    if (v === "on" || v === "off") {
      group.strict = v === "on";
      await env.KV.put(groupKey(g), JSON.stringify(group));
    }
    await say(group.strict === true ? "Kinwave only is <b>on</b>. People on regular Telegram are stopped at the door." : "Kinwave only is <b>off</b>. Everyone can fill in the form; people on regular Telegram get a friendly nudge to switch.");
  } else if (cmd === "/door") {
    await say(`Door: on\nKinwave only: ${group.strict === true ? "on" : "off (nudge)"}\nRequests go to: ${group.adminChat ? "the linked admins' chat" : "the admin who set it up, in private"}\nGuidelines: ${group.guidelines ? "set" : "none"}`);
  }
}

/** A private message from someone whose request is waiting: passed to the admins. */
async function onPrivateText(m, env, c) {
  const g = await env.KV.get(`pend:${m.from.id}`);
  const req = g ? await getJson(env, reqKey(g, m.from.id)) : null;
  if (!req || req.status !== "sent" || !m.text) {
    await tg(c.token, "sendMessage", { chat_id: m.chat.id, text: "I'm the Door. I only work when you ask to join a group that uses me. Send /help for more." });
    return;
  }
  await tg(c.token, "sendMessage", {
    chat_id: req.adminChat,
    parse_mode: "HTML",
    reply_to_message_id: req.adminMsg,
    allow_sending_without_reply: true,
    text: `<b>${esc(req.label)}</b> wrote:\n${esc(m.text.slice(0, 1500))}`,
  });
  await tg(c.token, "sendMessage", { chat_id: m.chat.id, text: "Passed to the admins ✓" });
}

/** An admin replying to my "ask a question" prompt: the question goes to the person. */
async function onAdminReply(m, env, c) {
  const src = m.reply_to_message?.text || "";
  const mm = /\[ref (-?\d+):(\d+)\]/.exec(src);
  if (!mm || !m.text) return false;
  const req = await getJson(env, reqKey(mm[1], mm[2]));
  if (!req) return true;
  const sent = await tg(c.token, "sendMessage", { chat_id: req.userChat, parse_mode: "HTML", text: `<b>A question from the admins</b>\n${esc(m.text.slice(0, 1500))}\n\nType your answer here and I'll pass it on.` });
  await tg(c.token, "sendMessage", { chat_id: m.chat.id, reply_to_message_id: m.message_id, text: sent.ok ? "Sent ✓ Their answer will appear here." : "I couldn't reach them. They may need to open the bot first." });
  return true;
}

async function onCallback(q, env, c) {
  const [kind, g, u] = (q.data || "").split(":");
  const answer = (text, alert) => tg(c.token, "answerCallbackQuery", { callback_query_id: q.id, text, show_alert: !!alert });
  const group = await getJson(env, groupKey(g));
  if (!group) return answer("This group no longer uses the Door.", true);

  if (kind === "g") {
    await answer();
    await tg(c.token, "sendMessage", { chat_id: q.from.id, parse_mode: "HTML", text: `<b>${esc(group.title)} · guidelines</b>\n\n${esc(group.guidelines || "None set.")}` });
    return;
  }
  if (kind === "n") {
    return answer("No problem. Your request stays open; tap “Fill in the form” whenever you're ready.", true);
  }
  if (kind === "x") {
    const req = await getJson(env, reqKey(g, q.from.id));
    if (req?.adminMsg) await tg(c.token, "deleteMessage", { chat_id: req.adminChat, message_id: req.adminMsg });
    if (req) {
      if (req.status === "sent") await tg(c.token, "declineChatJoinRequest", { chat_id: g, user_id: q.from.id });
      await env.KV.delete(reqKey(g, q.from.id));
    }
    await env.KV.delete(`pend:${q.from.id}`);
    await env.KV.delete(nudgeKey(g, q.from.id));
    await answer();
    if (q.message) await tg(c.token, "editMessageReplyMarkup", { chat_id: q.message.chat.id, message_id: q.message.message_id, reply_markup: { inline_keyboard: [] } });
    await tg(c.token, "sendMessage", { chat_id: q.from.id, text: req?.status === "sent" ? "Your answers are deleted and your request is withdrawn." : "Your answers are deleted from the admins' chat." });
    return;
  }

  // Admin buttons
  if (!(await isAdmin(c.token, g, q.from.id))) return answer("Only the group's admins can decide.", true);
  const req = await getJson(env, reqKey(g, u));
  if (!req) return answer("This request is no longer open.", true);
  const who = esc(q.from.first_name || "an admin");

  if (kind === "q") {
    await answer();
    await tg(c.token, "sendMessage", {
      chat_id: q.message.chat.id,
      reply_to_message_id: q.message.message_id,
      text: `Reply to this message with your question for ${req.label} and I'll pass it on.\n[ref ${g}:${u}]`,
      reply_markup: { force_reply: true, selective: false },
    });
    return;
  }
  if (req.status !== "sent") return answer("This request was already decided.", true);
  const approve = kind === "a";
  const r = await tg(c.token, approve ? "approveChatJoinRequest" : "declineChatJoinRequest", { chat_id: g, user_id: Number(u) });
  const gone = !r.ok && /HIDE_REQUESTER_MISSING|USER_ALREADY_PARTICIPANT/.test(r.description || "");
  if (!r.ok && !gone) return answer(`Telegram refused: ${r.description || "unknown"}`, true);
  req.status = approve ? "approved" : "declined";
  await env.KV.put(reqKey(g, u), JSON.stringify(req), { expirationTtl: REQ_TTL });
  await env.KV.delete(`pend:${u}`);
  await answer(approve ? "Approved" : "Declined");
  const base = q.message?.text ? esc(q.message.text) : esc(req.label);
  await tg(c.token, "editMessageText", {
    chat_id: q.message.chat.id,
    message_id: q.message.message_id,
    parse_mode: "HTML",
    text: `${base}\n\n<b>${approve ? "✓ Approved" : "✕ Declined"}</b> by ${who}`,
    reply_markup: { inline_keyboard: [] },
  });
  if (approve) {
    const rows = [];
    if (req.link) rows.push([{ text: "Open the group", url: req.link }]);
    const row = [];
    if (group.guidelines) row.push({ text: "Guidelines", callback_data: `g:${g}` });
    row.push({ text: "🗑 Delete my answers", callback_data: `x:${g}` });
    rows.push(row);
    const nudge = req.kinwave === false;
    if (nudge) {
      rows.push(nudgeRow(c, g));
      const at = Date.now();
      await env.KV.put(nudgeKey(g, u), JSON.stringify({ g, userChat: req.userChat, title: group.title, at, sent: 0 }), { expiration: Math.floor(at / 1000) + NUDGE_DAYS * 86400 });
    }
    await tg(c.token, "sendMessage", {
      chat_id: req.userChat,
      parse_mode: "HTML",
      text: `You're in 🎉\n\nThe admins approved your request to <b>${esc(group.title)}</b>. Welcome home.` + (nudge ? `\n\nOne more thing: this group is meant for the <b>Kinwave</b> app. It keeps strangers out and has the group's tools built in. Get it below, and tap “I've switched” once you're signed in there.` : ""),
      reply_markup: { inline_keyboard: rows },
    });
  } else {
    await tg(c.token, "sendMessage", { chat_id: req.userChat, parse_mode: "HTML", text: `The admins of <b>${esc(group.title)}</b> did not approve this request. If you think that's a mistake, reach out to the person who invited you.` });
  }
}

async function onUpdate(update, env, c) {
  if (update.chat_join_request) return onJoinRequest(update.chat_join_request, env, c);
  if (update.callback_query) return onCallback(update.callback_query, env, c);
  const m = update.message;
  if (!m || !m.from || m.from.is_bot) return;
  if (m.chat.type !== "private" && m.reply_to_message?.from?.id === c.botId && !(m.text || "").startsWith("/")) {
    if (await isAdmin(c.token, m.chat.id, m.from.id)) await onAdminReply(m, env, c);
    return;
  }
  if ((m.text || "").startsWith("/")) return onCommand(m, env, c);
  if (m.chat.type === "private") return onPrivateText(m, env, c);
}

// ---------- one-time set-up page: the bot's token is typed here, never in a chat ----------

const page = (body) =>
  new Response(
    `<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Kinwave Door</title>
<style>body{font-family:system-ui,sans-serif;max-width:440px;margin:40px auto;padding:0 20px;color:#222;line-height:1.5}input{width:100%;box-sizing:border-box;font-size:16px;padding:12px;border:1.5px solid #ccd;border-radius:10px;margin:6px 0 14px}button{width:100%;font-size:16px;font-weight:700;padding:13px;border:0;border-radius:12px;background:#2488D8;color:#fff}h1{font-size:22px}.e{color:#c0392b}.s{color:#667;font-size:14px}</style>${body}`,
    { headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store" } }
  );

async function setup(request, env, url) {
  const done = await cfg(env);
  if (done) return page(`<h1>Kinwave Door is set up ✓</h1><p>The bot is <b>@${esc(done.botName)}</b>. This page is now closed.</p>`);
  const form = (err) =>
    page(`<h1>Set up Kinwave Door</h1><p class="s">Paste the token @BotFather gave you. It is saved in your own Cloudflare account and this page closes afterwards.</p>${err ? `<p class="e">${esc(err)}</p>` : ""}
<form method="post"><label>Set-up code</label><input name="code" inputmode="numeric" autocomplete="off" required><label>Bot token</label><input name="token" autocomplete="off" placeholder="123456:ABC..." required><button>Save</button></form>`);
  if (request.method !== "POST") return form();
  const f = await request.formData();
  const code = String(f.get("code") || "").trim();
  const token = String(f.get("token") || "").trim();
  const tries = Number((await env.KV.get("setupTries")) || 0);
  if (tries >= 10) return form("Too many wrong tries. Ask for a new set-up code.");
  if (!env.SETUP_CODE || !sameText(code, env.SETUP_CODE)) {
    await env.KV.put("setupTries", String(tries + 1));
    return form("That set-up code is not right.");
  }
  if (!/^\d{5,}:[\w-]{30,}$/.test(token)) return form("That does not look like a bot token. Copy the whole line from @BotFather.");
  const me = await tg(token, "getMe");
  if (!me.ok) return form("Telegram did not accept that token. Copy it again from @BotFather.");
  const secret = hex(crypto.getRandomValues(new Uint8Array(24)));
  const base = url.origin;
  const hook = await tg(token, "setWebhook", { url: `${base}/tg`, secret_token: secret, allowed_updates: ["message", "callback_query", "chat_join_request"], drop_pending_updates: true });
  if (!hook.ok) return form(`Telegram could not connect the bot: ${hook.description || ""}`);
  await tg(token, "setMyCommands", { commands: [{ command: "help", description: "What the Door does" }] });
  await tg(token, "setMyCommands", {
    scope: { type: "all_chat_administrators" },
    commands: [
      { command: "setup", description: "Turn the Door on for this group" },
      { command: "admins", description: "Send join requests to this chat" },
      { command: "guidelines", description: "Set the group guidelines text" },
      { command: "kinwaveonly", description: "on or off" },
      { command: "door", description: "Show the Door's settings" },
    ],
  });
  await tg(token, "setMyDescription", { description: "I greet people who ask to join a group, show a short form, and let the group's admins decide." });
  await env.KV.put("cfg", JSON.stringify({ token, secret, base, botId: me.result.id, botName: me.result.username }));
  return page(`<h1>Done ✓</h1><p>Kinwave Door is connected as <b>@${esc(me.result.username)}</b>.</p><p>Next: add the bot to your group as an admin with “Add members” allowed, then send <b>/setup</b> in the group.</p>`);
}

return {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);
    try {
      if (url.pathname === "/tg" && request.method === "POST") {
        const c = await cfg(env);
        if (!c || !sameText(request.headers.get("x-telegram-bot-api-secret-token") || "", c.secret)) return new Response("no", { status: 403 });
        const update = await request.json();
        ctx.waitUntil(onUpdate(update, env, c).catch((e) => console.log("update failed", e && e.message)));
        return new Response("ok");
      }
      if ((url.pathname === "/admin/form" || url.pathname === "/admin/get") && request.method === "PUT") {
        if (!env.DEPLOY_KEY || !sameText(request.headers.get("x-deploy-key") || "", env.DEPLOY_KEY)) return new Response("no", { status: 403 });
        await env.KV.put(`${url.pathname.slice(7)}.html`, await request.text());
        return new Response("saved");
      }
      if (url.pathname === "/form" || url.pathname === "/get") {
        return new Response((await env.KV.get(`${url.pathname.slice(1)}.html`)) || "Not ready", { headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store, no-transform", "referrer-policy": "no-referrer" } });
      }
      if (url.pathname === "/api/switched" && request.method === "POST") return apiSwitched(request, env);
      if (url.pathname === "/api/check" && request.method === "POST") return apiCheck(request, env);
      if (url.pathname === "/api/submit" && request.method === "POST") return apiSubmit(request, env);
      if (url.pathname === "/setup") return setup(request, env, url);
      return new Response("Kinwave Door", { headers: { "content-type": "text/plain" } });
    } catch (e) {
      console.log("failed", e && e.message);
      return new Response("error", { status: 500 });
    }
  },
  async scheduled(event, env, ctx) {
    ctx.waitUntil(remind(env).catch((e) => console.log("remind failed", e && e.message)));
  },
};
})();
