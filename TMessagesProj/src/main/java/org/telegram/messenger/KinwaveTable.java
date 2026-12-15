package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;

import com.neovisionaries.ws.client.WebSocket;
import com.neovisionaries.ws.client.WebSocketAdapter;
import com.neovisionaries.ws.client.WebSocketException;
import com.neovisionaries.ws.client.WebSocketFactory;
import com.neovisionaries.ws.client.WebSocketFrame;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Round Table: a shared turn order and clock for a meeting. No audio passes through it.
 * It uses the same tables as the Anchorwave apps (anchorwave.app), which hold first names and the order of
 * turns only while the meeting runs. No Telegram name, number or id is ever sent.
 */
public class KinwaveTable {
    public static final int IDLE = 0, CONNECTING = 1, LIVE = 2, OFFLINE = 3, ENDED = 4, MISSING = 5, LOCKED = 6, FULL = 7;
    public static final int[] LIMITS = {60, 75, 120, 180};
    private static final String SITE = "https://anchorwave.app";
    private static final Pattern LINK = Pattern.compile("anchorwave\\.app/r/(\\d{4})(?!\\d)");

    public static class Person {
        public String pid = "", name = "";
        public boolean passing, late;
    }

    public static class State {
        public String code = "", title = "", you;
        public int limit = 120, here;
        public boolean locked, started, mod;
        public Person current;
        public long currentStartedAt;
        public int currentLimit = 120;
        public final ArrayList<Person> queue = new ArrayList<>();
        public String question;
        public int questionN, questionOf;
    }

    // Everything below is touched on the UI thread only.
    private static int status = IDLE;
    private static State state;
    private static long skew;
    private static String code, token, pid, name;
    private static boolean mod;
    private static long dialogId;
    private static boolean loaded;

    private static WebSocket socket;
    private static boolean wanted;
    private static int attempts;
    private static Runnable retry;
    private static int connectSerial;
    private static String lastKey;

    private static final ArrayList<Runnable> listeners = new ArrayList<>();

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("kinwave_table", Context.MODE_PRIVATE);
    }

    public static void addListener(Runnable r) {
        if (!listeners.contains(r)) listeners.add(r);
    }

    public static void removeListener(Runnable r) {
        listeners.remove(r);
    }

    private static void changed() {
        for (Runnable r : new ArrayList<>(listeners)) {
            try {
                r.run();
            } catch (Exception e) {
                FileLog.e(e);
            }
        }
    }

    public static int status() {
        return status;
    }

    public static State state() {
        return state;
    }

    public static boolean inTable() {
        return code != null;
    }

    public static String code() {
        return code;
    }

    public static boolean leading() {
        return mod;
    }

    /** The group this table was started or joined from, or 0. */
    public static long dialogId() {
        return dialogId;
    }

    public static String savedName() {
        return prefs().getString("name", "");
    }

    public static String link(String code) {
        return SITE + "/r/" + code;
    }

    /** The four-digit code inside a table link, or null. */
    public static String codeIn(CharSequence text) {
        if (text == null) return null;
        Matcher m = LINK.matcher(text);
        return m.find() ? m.group(1) : null;
    }

    public static String invitation(String title, String code) {
        return "◔ Round Table: " + title + "\nTake a seat: " + link(code) + "\nCode " + code + ". Opens in Kinwave, in Anchorwave, or in any browser.";
    }

    public static String clock(int seconds) {
        int s = Math.abs(seconds);
        return (seconds < 0 ? "+" : "") + (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }

    /** Whole seconds left on the current turn, negative once over. */
    public static int secondsLeft() {
        if (state == null || state.current == null) return 0;
        long now = System.currentTimeMillis() + skew;
        return (int) Math.ceil((state.currentStartedAt + state.currentLimit * 1000L - now) / 1000.0);
    }

    public static float turnProgress() {
        if (state == null || state.current == null || state.currentLimit <= 0) return 0;
        long now = System.currentTimeMillis() + skew;
        float p = (now - state.currentStartedAt) / (state.currentLimit * 1000f);
        return Math.max(0, Math.min(1, p));
    }

    public static boolean myTurn() {
        return state != null && state.current != null && state.you != null && state.you.equals(state.current.pid);
    }

    public static boolean passing() {
        if (state == null || state.you == null) return false;
        for (Person p : state.queue) if (state.you.equals(p.pid)) return p.passing;
        return false;
    }

    /** Place in line, counting whoever is sharing as first. 0 when not waiting. */
    public static int place() {
        if (state == null || state.you == null) return 0;
        if (myTurn()) return 1;
        int at = 0;
        for (Person p : state.queue) {
            if (p.passing) continue;
            at++;
            if (state.you.equals(p.pid)) return at + (state.current != null ? 1 : 0);
        }
        return 0;
    }

    public static Person nextUp() {
        if (state == null) return null;
        for (Person p : state.queue) if (!p.passing) return p;
        return null;
    }

    public static String ordinal(int n) {
        String[] words = {"", "first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth"};
        return n > 0 && n < words.length ? words[n] : "number " + n;
    }

    private static void remember() {
        SharedPreferences.Editor e = prefs().edit();
        if (code == null) {
            e.remove("code").remove("token").remove("pid").remove("mod").remove("joinName").remove("dialog").remove("at");
        } else {
            e.putString("code", code).putString("token", token).putString("pid", pid).putBoolean("mod", mod)
                .putString("joinName", name).putLong("dialog", dialogId).putLong("at", System.currentTimeMillis());
        }
        e.apply();
    }

    private static void closeSocket() {
        connectSerial++;
        WebSocket old = socket;
        socket = null;
        if (old != null) {
            try {
                old.disconnect();
            } catch (Exception ignore) {}
        }
    }

    private static void drop(int newStatus) {
        wanted = false;
        if (retry != null) {
            AndroidUtilities.cancelRunOnUIThread(retry);
            retry = null;
        }
        closeSocket();
        code = token = pid = name = null;
        mod = false;
        dialogId = 0;
        state = null;
        lastKey = null;
        status = newStatus;
        remember();
        changed();
    }

    /** Stops showing an ended or missing notice. */
    public static void clearNotice() {
        if (code == null && status != IDLE) {
            status = IDLE;
            changed();
        }
    }

    private static void later() {
        if (!wanted || retry != null) return;
        long wait = Math.min(15000L, 1000L * (1L << Math.min(attempts, 4)));
        attempts++;
        retry = () -> {
            retry = null;
            connect();
        };
        AndroidUtilities.runOnUIThread(retry, wait);
    }

    private static void connect() {
        if (!wanted || socket != null || code == null) return;
        final String forCode = code;
        final int serial = ++connectSerial;
        Utilities.globalQueue.postRunnable(() -> {
            int found;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(SITE + "/api/room/" + forCode).openConnection();
                c.setConnectTimeout(10000);
                c.setReadTimeout(10000);
                int http = c.getResponseCode();
                c.disconnect();
                found = http == 200 ? 1 : http == 404 ? 0 : -1;
            } catch (Exception e) {
                found = -1;
            }
            final int result = found;
            AndroidUtilities.runOnUIThread(() -> {
                if (!wanted || serial != connectSerial || !forCode.equals(code) || socket != null) return;
                if (result == 0) {
                    drop(status == OFFLINE ? ENDED : MISSING);
                    return;
                }
                if (result < 0) {
                    status = state != null ? OFFLINE : CONNECTING;
                    changed();
                    later();
                    return;
                }
                open(forCode, serial);
            });
        });
    }

    private static void open(String forCode, int serial) {
        try {
            final WebSocket ws = new WebSocketFactory().setConnectionTimeout(12000).createSocket("wss://anchorwave.app/api/room/" + forCode + "/ws");
            ws.setPingInterval(20000);
            ws.addListener(new WebSocketAdapter() {
                @Override
                public void onConnected(WebSocket websocket, Map<String, List<String>> headers) {
                    AndroidUtilities.runOnUIThread(() -> {
                        if (socket != ws) return;
                        attempts = 0;
                        try {
                            JSONObject o = new JSONObject();
                            if (mod) {
                                o.put("t", "hello").put("token", token);
                            } else {
                                o.put("t", "join").put("name", name);
                                if (pid != null) o.put("pid", pid);
                            }
                            ws.sendText(o.toString());
                        } catch (Exception e) {
                            FileLog.e(e);
                        }
                    });
                }

                @Override
                public void onTextMessage(WebSocket websocket, String text) {
                    AndroidUtilities.runOnUIThread(() -> {
                        if (socket == ws) handle(text);
                    });
                }

                @Override
                public void onDisconnected(WebSocket websocket, WebSocketFrame serverCloseFrame, WebSocketFrame clientCloseFrame, boolean closedByServer) {
                    AndroidUtilities.runOnUIThread(() -> closed(ws));
                }

                @Override
                public void onConnectError(WebSocket websocket, WebSocketException exception) {
                    AndroidUtilities.runOnUIThread(() -> closed(ws));
                }
            });
            socket = ws;
            ws.connectAsynchronously();
        } catch (Exception e) {
            FileLog.e(e);
            later();
        }
    }

    private static void closed(WebSocket ws) {
        if (socket != ws) return;
        socket = null;
        if (!wanted) return;
        status = state != null ? OFFLINE : CONNECTING;
        changed();
        later();
    }

    private static Person person(JSONObject o) {
        Person p = new Person();
        p.pid = o.optString("pid");
        p.name = o.optString("name");
        p.passing = o.optBoolean("passing");
        p.late = o.optBoolean("late");
        return p;
    }

    private static void handle(String text) {
        try {
            JSONObject o = new JSONObject(text);
            String t = o.optString("t");
            if ("state".equals(t)) {
                State s = new State();
                s.code = o.optString("code");
                s.title = o.optString("title");
                s.limit = o.optInt("limit", 120);
                s.locked = o.optBoolean("locked");
                s.started = o.optBoolean("started");
                s.here = o.optInt("here");
                s.mod = o.optBoolean("mod");
                s.you = o.isNull("you") ? null : o.optString("you", null);
                JSONObject cur = o.optJSONObject("current");
                if (cur != null) {
                    s.current = person(cur);
                    s.currentStartedAt = cur.optLong("startedAt");
                    s.currentLimit = cur.optInt("limit", s.limit);
                }
                JSONArray q = o.optJSONArray("queue");
                if (q != null) {
                    for (int i = 0; i < q.length(); i++) s.queue.add(person(q.getJSONObject(i)));
                }
                JSONObject question = o.optJSONObject("question");
                if (question != null) {
                    s.question = question.optString("text");
                    s.questionN = question.optInt("n");
                    s.questionOf = question.optInt("of");
                }
                skew = o.optLong("now", System.currentTimeMillis()) - System.currentTimeMillis();
                state = s;
                status = LIVE;
                heardPlace();
                changed();
            } else if ("joined".equals(t)) {
                String p = o.optString("pid", null);
                if (p != null) {
                    pid = p;
                    remember();
                }
            } else if ("error".equals(t)) {
                String c = o.optString("code");
                drop("locked".equals(c) ? LOCKED : "full".equals(c) ? FULL : MISSING);
            } else if ("ended".equals(t)) {
                drop(ENDED);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    /** A buzz when you become next, and when it is your turn. */
    private static void heardPlace() {
        if (state == null || state.mod) return;
        int place = place();
        String key = place + ":" + myTurn();
        String before = lastKey;
        lastKey = key;
        if (key.equals(before) || before == null) return;
        if (!(myTurn() || place == 2)) return;
        try {
            Vibrator v = (Vibrator) ApplicationLoader.applicationContext.getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null) return;
            if (Build.VERSION.SDK_INT >= 26) {
                v.vibrate(VibrationEffect.createWaveform(myTurn() ? new long[]{0, 200, 120, 200} : new long[]{0, 160}, -1));
            } else {
                v.vibrate(myTurn() ? 400 : 160);
            }
        } catch (Exception ignore) {}
    }

    private static void begin() {
        wanted = true;
        attempts = 0;
        lastKey = null;
        state = null;
        status = CONNECTING;
        remember();
        changed();
        connect();
    }

    /** Picks a table back up after the app was closed, and reconnects when a screen opens. */
    public static void resume() {
        if (!loaded) {
            loaded = true;
            SharedPreferences p = prefs();
            String saved = p.getString("code", null);
            // A table left open for more than half a day is not picked up again.
            if (saved != null && System.currentTimeMillis() - p.getLong("at", 0) < 12 * 3600 * 1000L) {
                code = saved;
                token = p.getString("token", null);
                pid = p.getString("pid", null);
                mod = p.getBoolean("mod", false);
                name = p.getString("joinName", null);
                dialogId = p.getLong("dialog", 0);
                begin();
                return;
            }
        }
        if (wanted && socket == null && retry == null) {
            attempts = 0;
            connect();
        }
    }

    public interface Started {
        /** code is null when the table could not be started. */
        void run(String code);
    }

    /** Starts a table as its leader. */
    public static void start(String title, int limit, long forDialog, Started done) {
        Utilities.globalQueue.postRunnable(() -> {
            String newCode = null, newToken = null;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(SITE + "/api/room").openConnection();
                c.setConnectTimeout(12000);
                c.setReadTimeout(12000);
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "text/plain");
                JSONObject body = new JSONObject().put("title", title).put("limit", limit);
                try (OutputStream out = c.getOutputStream()) {
                    out.write(body.toString().getBytes("UTF-8"));
                }
                if (c.getResponseCode() / 100 == 2) {
                    java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
                    try (java.io.InputStream in = c.getInputStream()) {
                        byte[] b = new byte[2048];
                        int n;
                        while ((n = in.read(b)) > 0 && buf.size() < 65536) buf.write(b, 0, n);
                    }
                    JSONObject o = new JSONObject(buf.toString("UTF-8"));
                    newCode = o.optString("code", null);
                    newToken = o.optString("token", null);
                }
                c.disconnect();
            } catch (Exception e) {
                FileLog.e(e);
            }
            final String fc = newCode, ft = newToken;
            AndroidUtilities.runOnUIThread(() -> {
                if (fc == null || fc.isEmpty()) {
                    done.run(null);
                    return;
                }
                if (code != null) drop(IDLE);
                loaded = true;
                code = fc;
                token = ft;
                mod = true;
                pid = null;
                name = null;
                dialogId = forDialog;
                begin();
                done.run(fc);
            });
        });
    }

    public static void join(String joinCode, String firstName, long forDialog) {
        String n = firstName == null ? "" : firstName.trim();
        if (n.length() > 24) n = n.substring(0, 24);
        prefs().edit().putString("name", n).apply();
        if (code != null) drop(IDLE);
        loaded = true;
        code = joinCode;
        token = null;
        mod = false;
        pid = null;
        name = n;
        dialogId = forDialog;
        begin();
    }

    private static void send(JSONObject o) {
        try {
            if (socket != null) socket.sendText(o.toString());
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private static JSONObject msg(String t) {
        try {
            return new JSONObject().put("t", t);
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private static JSONObject put(JSONObject o, String k, Object v) {
        try {
            o.put(k, v);
        } catch (Exception ignore) {}
        return o;
    }

    public static void next() { send(msg("next")); }
    public static void done() { send(msg("done")); }
    public static void end() { send(msg("end")); }
    public static void pass(boolean on) { send(put(msg("pass"), "on", on)); }
    public static void extend(int secs) { send(put(msg("extend"), "secs", secs)); }
    public static void skip(String p) { send(put(msg("skip"), "pid", p)); }
    public static void move(String p, int to) { send(put(put(msg("move"), "pid", p), "to", to)); }
    public static void add(String n) { send(put(msg("add"), "name", n)); }
    public static void remove(String p) { send(put(msg("remove"), "pid", p)); }
    public static void lock(boolean on) { send(put(msg("lock"), "on", on)); }
    public static void limit(int secs) { send(put(msg("limit"), "secs", secs)); }

    public static void question(String text) {
        JSONObject o = msg("question");
        if (text == null || text.trim().isEmpty()) {
            put(o, "q", JSONObject.NULL);
        } else {
            put(o, "q", put(put(put(new JSONObject(), "n", 1), "of", 1), "text", text.trim()));
        }
        send(o);
    }

    public static void leave() {
        send(msg("leave"));
        drop(IDLE);
    }
}
