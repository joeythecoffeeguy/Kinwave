import worker from "./worker.js";
import crypto from "node:crypto";
const store = new Map();
const env = { KW_SECRET: "kwsecret", SETUP_CODE: "123456", KV: { get: async k => store.get(k) ?? null, put: async (k, v) => { store.set(k, v); }, delete: async k => { store.delete(k); }, list: async ({ prefix }) => ({ keys: [...store.keys()].filter(k => k.startsWith(prefix)).map(name => ({ name })), list_complete: true }) } };
const TOKEN = "123456789:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";
const calls = [];
const ADMIN = 11, USER = 22, BOT = 99, GROUP = -1001, ADMINCHAT = -1002;
let msgId = 100;
globalThis.fetch = async (url, init) => {
  const method = String(url).split("/").pop(); const body = JSON.parse(init.body || "{}");
  calls.push({ method, body });
  let result = true;
  if (method === "getMe") result = { id: BOT, username: "KinwaveDoorBot" };
  if (method === "getChatMember") result = body.user_id === BOT ? { status: "administrator", can_invite_users: true } : { status: body.user_id === ADMIN ? "creator" : "member" };
  if (method === "sendMessage") result = { message_id: ++msgId, chat: { id: body.chat_id }, text: body.text.replace(/<[^>]+>/g, "") };
  return { json: async () => ({ ok: true, result }) };
};
const pending = [];
const ctx = { waitUntil: p => pending.push(p) };
const call = async (path, init) => { const r = await worker.fetch(new Request("https://door.anchorwave.app" + path, init), env, ctx); await Promise.all(pending.splice(0)); return r; };
const last = m => calls.filter(c => c.method === m).pop();
const ok = (c, name) => { console.log((c ? "PASS " : "FAIL ") + name); if (!c) process.exitCode = 1; };

// set-up page
let r = await call("/setup", { method: "POST", body: new URLSearchParams({ code: "000000", token: TOKEN }) });
ok((await r.text()).includes("not right"), "wrong set-up code refused");
r = await call("/setup", { method: "POST", body: new URLSearchParams({ code: "123456", token: TOKEN }) });
ok((await r.text()).includes("Done"), "set-up saves the token");
const cfg = JSON.parse(store.get("cfg"));
ok(last("setWebhook").body.url === "https://door.anchorwave.app/tg", "webhook registered");
r = await call("/setup"); ok((await r.text()).includes("now closed"), "set-up page closes afterwards");

const hook = u => call("/tg", { method: "POST", headers: { "x-telegram-bot-api-secret-token": cfg.secret, "content-type": "application/json" }, body: JSON.stringify(u) });
r = await call("/tg", { method: "POST", headers: { "x-telegram-bot-api-secret-token": "bad" }, body: "{}" });
ok(r.status === 403, "webhook without the secret refused");

// /setup by a non-admin, then by the admin
await hook({ message: { message_id: 1, from: { id: USER }, chat: { id: GROUP, type: "supergroup", title: "Tuesday Men's" }, text: "/setup" } });
ok(!store.has("group:" + GROUP), "non-admin cannot run /setup");
await hook({ message: { message_id: 2, from: { id: ADMIN }, chat: { id: GROUP, type: "supergroup", title: "Tuesday Men's" }, text: "/setup" } });
ok(store.has("group:" + GROUP), "admin /setup turns the Door on");
await hook({ message: { message_id: 3, from: { id: ADMIN }, chat: { id: ADMINCHAT, type: "group", title: "Admins" }, text: "/admins" } });
ok(JSON.parse(store.get("group:" + GROUP)).adminChat === ADMINCHAT, "/admins links the admins' chat");

// hard block switched on for the first part
await hook({ message: { message_id: 4, from: { id: ADMIN }, chat: { id: GROUP, type: "supergroup", title: "Tuesday Men's" }, text: "/kinwaveonly on" } });
ok(JSON.parse(store.get("group:" + GROUP)).strict === true, "/kinwaveonly on switches the hard block on");
// join request
await hook({ chat_join_request: { chat: { id: GROUP, title: "Tuesday Men's" }, from: { id: USER, first_name: "Joey" }, user_chat_id: USER, invite_link: { invite_link: "https://t.me/+abc" } } });
const greet = last("sendMessage");
ok(greet.body.chat_id === USER && greet.body.reply_markup.inline_keyboard[0][0].web_app.url.includes("/form?g=" + encodeURIComponent(GROUP)), "join request greeted with the form button");

// initData
const initData = (uid, token = TOKEN) => {
  const p = { auth_date: String(Math.floor(Date.now() / 1000)), query_id: "q", user: JSON.stringify({ id: uid, first_name: "Joey" }) };
  const dcs = Object.keys(p).sort().map(k => `${k}=${p[k]}`).join("\n");
  const sk = crypto.createHmac("sha256", "WebAppData").update(token).digest();
  return new URLSearchParams({ ...p, hash: crypto.createHmac("sha256", sk).update(dcs).digest("hex") }).toString();
};
const kwFor = (uid, secret = "kwsecret", ts = Math.floor(Date.now() / 1000)) => ts + "." + crypto.createHmac("sha256", secret).update(`${ts}:${uid}`).digest("hex");
const api = async (path, body) => (await call(path, { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify(body) })).json();

ok((await api("/api/check", { initData: initData(USER, "1:wrongwrongwrongwrongwrongwrongwrong"), g: String(GROUP), kw: kwFor(USER) })).why === "telegram", "forged Telegram proof refused");
let c = await api("/api/check", { initData: initData(USER), g: String(GROUP), kw: "" });
ok(c.why === "kinwave", "regular Telegram blocked at the door");
ok(last("sendMessage").body.text.includes("Blocked at the door") && last("sendMessage").body.chat_id === ADMINCHAT, "admins told about the block");
ok((await api("/api/check", { initData: initData(USER), g: String(GROUP), kw: kwFor(USER, "guess") })).why === "kinwave", "wrong Kinwave signature blocked");
ok((await api("/api/check", { initData: initData(USER), g: String(GROUP), kw: kwFor(33) })).why === "kinwave", "another person's Kinwave proof blocked");
ok((await api("/api/check", { initData: initData(USER), g: String(GROUP), kw: kwFor(USER, "kwsecret", Math.floor(Date.now() / 1000) - 3600) })).why === "kinwave", "old Kinwave proof blocked");
c = await api("/api/check", { initData: initData(USER), g: String(GROUP), kw: kwFor(USER) });
ok(c.ok && c.kinwave && c.title === "Tuesday Men's", "Kinwave user reaches the form");
ok((await api("/api/check", { initData: initData(44), g: String(GROUP), kw: kwFor(44) })).why === "norequest", "no join request, no form");

const answers = { first: "Joey", initial: "m", sober: "2024-03-14", fellowship: "AA", invited: "David", promise: true };
ok((await api("/api/submit", { initData: initData(USER), g: String(GROUP), kw: "", answers })).why === "kinwave", "submit without Kinwave refused");
ok((await api("/api/submit", { initData: initData(USER), g: String(GROUP), kw: kwFor(USER), answers: { ...answers, sober: "2999-01-01" } })).why === "missing", "future sobriety date refused");
ok((await api("/api/submit", { initData: initData(USER), g: String(GROUP), kw: kwFor(USER), answers })).ok, "form accepted");
const card = calls.filter(x => x.method === "sendMessage" && x.body.chat_id === ADMINCHAT).pop();
ok(card.body.text.includes("Joey M.") && card.body.text.includes("14 March 2024") && card.body.text.includes("✓ Kinwave"), "admins get the card: " + card.body.text.replace(/\n/g, " | ").replace(/<[^>]+>/g, ""));
ok(!JSON.stringify([...store.entries()]).includes("2024-03-14") && !JSON.stringify([...store.entries()]).includes("David"), "answers are not stored");
ok((await api("/api/submit", { initData: initData(USER), g: String(GROUP), kw: kwFor(USER), answers })).why === "sent", "cannot send twice");

// the person answers a question; a member tries to approve; the admin approves
await hook({ message: { message_id: 9, from: { id: USER }, chat: { id: USER, type: "private" }, text: "Happy to answer anything" } });
ok(last("sendMessage").body.text.includes("Passed to the admins"), "private answer passed to the admins");
const n = calls.length;
await hook({ callback_query: { id: "c1", from: { id: USER, first_name: "Joey" }, data: `a:${GROUP}:${USER}`, message: { message_id: 500, chat: { id: ADMINCHAT }, text: "card" } } });
ok(!calls.slice(n).some(x => x.method === "approveChatJoinRequest"), "a non-admin cannot approve");
await hook({ callback_query: { id: "c2", from: { id: ADMIN, first_name: "David" }, data: `a:${GROUP}:${USER}`, message: { message_id: 500, chat: { id: ADMINCHAT }, text: "card" } } });
ok(last("approveChatJoinRequest").body.user_id === USER, "admin approval lets them in");
ok(last("sendMessage").body.text.includes("You're in") && last("sendMessage").body.reply_markup.inline_keyboard[0][0].url === "https://t.me/+abc", "welcome sent with Open the group");
await hook({ callback_query: { id: "c3", from: { id: USER }, data: `x:${GROUP}`, message: { message_id: 600, chat: { id: USER } } } });
ok(last("deleteMessage").body.chat_id === ADMINCHAT && !store.has(`req:${GROUP}:${USER}`), "Delete my answers removes the card and the record");
ok(!calls.slice(-6).some(x => x.method === "declineChatJoinRequest"), "deleting after approval does not remove them from the group");

// ---------- nudge mode (the default) ----------
await hook({ message: { message_id: 20, from: { id: ADMIN }, chat: { id: GROUP, type: "supergroup", title: "Tuesday Men's" }, text: "/kinwaveonly off" } });
ok(JSON.parse(store.get("group:" + GROUP)).strict === false, "/kinwaveonly off switches to nudging");
const U2 = 55;
await hook({ chat_join_request: { chat: { id: GROUP, title: "Tuesday Men's" }, from: { id: U2, first_name: "Sam" }, user_chat_id: U2, invite_link: { invite_link: "https://t.me/+abc" } } });
ok(!last("sendMessage").body.text.includes("for Kinwave members"), "greeting no longer says Kinwave members only");
c = await api("/api/check", { initData: initData(U2), g: String(GROUP), kw: "" });
ok(c.ok && c.kinwave === false, "regular Telegram reaches the form, marked not Kinwave");
ok(!last("sendMessage").body.text.includes("Blocked"), "no block notice in nudge mode");
ok((await api("/api/submit", { initData: initData(U2), g: String(GROUP), kw: "", answers: { ...answers, first: "Sam" } })).ok, "regular Telegram can send the form");
const card2 = calls.filter(x => x.method === "sendMessage" && x.body.chat_id === ADMINCHAT).pop();
ok(card2.body.text.includes("not Kinwave"), "admin card says not Kinwave");
await hook({ callback_query: { id: "c5", from: { id: ADMIN, first_name: "David" }, data: `a:${GROUP}:${U2}`, message: { message_id: 501, chat: { id: ADMINCHAT }, text: "card" } } });
const wel = last("sendMessage");
const btns = wel.body.reply_markup.inline_keyboard.flat();
ok(wel.body.text.includes("meant for the") && btns.some(b => b.url === "https://door.anchorwave.app/get") && btns.some(b => b.web_app && b.web_app.url.includes("m=s")), "welcome carries the nudge and both buttons");
ok(store.has(`nudge:${GROUP}:${U2}`), "reminders scheduled");

const sched = async () => { const ps = []; await worker.scheduled({}, env, { waitUntil: p => ps.push(p) }); await Promise.all(ps); };
const age = d => { const k = `nudge:${GROUP}:${U2}`; const n = JSON.parse(store.get(k)); n.at = Date.now() - d * 86400000; store.set(k, JSON.stringify(n)); };
let before = calls.length; await sched();
ok(calls.length === before, "no reminder on day 0");
age(3.1); await sched();
ok(calls.length === before + 1 && last("sendMessage").body.text.includes("gentle reminder") && last("sendMessage").body.chat_id === U2, "first reminder after 3 days");
before = calls.length; await sched();
ok(calls.length === before, "no repeat on the next hour");
age(7.1); await sched();
ok(last("sendMessage").body.text.includes("Last reminder") && !store.has(`nudge:${GROUP}:${U2}`), "last reminder after 7 days, then it stops");
before = calls.length; await sched();
ok(calls.length === before, "nothing after that");

// "I've switched"
let sw = await api("/api/switched", { initData: initData(U2), g: String(GROUP), kw: "" });
ok(sw.ok && sw.kinwave === false, "I've switched from regular Telegram: not yet");
store.set(`nudge:${GROUP}:${U2}`, JSON.stringify({ g: String(GROUP), userChat: U2, title: "T", at: Date.now(), sent: 0 }));
sw = await api("/api/switched", { initData: initData(U2), g: String(GROUP), kw: kwFor(U2) });
ok(sw.kinwave === true && last("sendMessage").body.text.includes("Sam M.</b> is now on Kinwave") && last("sendMessage").body.chat_id === ADMINCHAT && !store.has(`nudge:${GROUP}:${U2}`), "I've switched from Kinwave: admins told, reminders stop");
before = calls.length;
await api("/api/switched", { initData: initData(U2), g: String(GROUP), kw: kwFor(U2) });
ok(calls.length === before, "admins are told only once");

// a Kinwave user is never nudged
const U3 = 66;
await hook({ chat_join_request: { chat: { id: GROUP, title: "Tuesday Men's" }, from: { id: U3, first_name: "Ann" }, user_chat_id: U3 } });
await api("/api/submit", { initData: initData(U3), g: String(GROUP), kw: kwFor(U3), answers: { ...answers, first: "Ann" } });
await hook({ callback_query: { id: "c6", from: { id: ADMIN, first_name: "David" }, data: `a:${GROUP}:${U3}`, message: { message_id: 502, chat: { id: ADMINCHAT }, text: "card" } } });
ok(!last("sendMessage").body.text.includes("meant for the") && !store.has(`nudge:${GROUP}:${U3}`), "Kinwave user gets no nudge");

// pages
r = await call("/admin/get", { method: "PUT", headers: { "x-deploy-key": "nope" }, body: "x" });
ok(r.status === 403, "pages cannot be changed without the key");
env.DEPLOY_KEY = "dk";
await call("/admin/get", { method: "PUT", headers: { "x-deploy-key": "dk" }, body: "<p>get" });
ok((await (await call("/get")).text()) === "<p>get", "download page served");
