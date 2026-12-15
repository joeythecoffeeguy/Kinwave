package org.telegram.messenger;

import android.app.Activity;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.tgnet.TLRPC;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Kinwave: the recovery talks in the Listen tab. The list comes from the Anchorwave library on the web and the
 * audio plays straight from there, through Telegram's own player. Nothing here goes through Telegram.
 */
public class KinwaveTalks {

    private static final String CATALOG = "https://anchorwave.app/api/catalog";
    private static final String AUDIO = "https://anchorwave.app/api/audio";
    private static final long REFRESH_MS = 6 * 60 * 60 * 1000L;

    public static class Talk {
        public String id, speaker = "", title = "", location = "", image, fellowships = "";
        /** Set for a podcast episode: the direct address of the audio. */
        public String url;
        /** For an episode: when it came out, in milliseconds. */
        public long date;
        public int year, number, length;

        public long docId() {
            long h = 1125899906842597L;
            for (int i = 0; i < id.length(); i++) h = 31 * h + id.charAt(i);
            return h | 1;
        }

        public String positionKey() {
            return "0_" + docId() + ".mp3";
        }
    }

    public static class Topic {
        public final String id, title;
        public final int c1, c2;
        private final Pattern re;
        private final int kind;

        Topic(String id, String title, int c1, int c2, String pattern, int kind) {
            this.id = id;
            this.title = title;
            this.c1 = c1;
            this.c2 = c2;
            this.kind = kind;
            this.re = pattern == null ? null : Pattern.compile(pattern, Pattern.CASE_INSENSITIVE);
        }

        public boolean matches(Talk t) {
            switch (kind) {
                case 1: return (" " + t.fellowships + " ").contains(" SA ");
                case 2: return (" " + t.fellowships + " ").contains(" AA ");
                case 3: return t.year >= 2020;
                case 4: return t.year > 0 && t.year < 2000;
                default: return re.matcher(t.title).find();
            }
        }
    }

    /** The same 13 topics, in the same order and colours, as Anchorwave. */
    public static final Topic[] TOPICS = {
        new Topic("start", "New here? Start with these", 0xFFF2B45A, 0xFFC2591F, "newcomer|beginner|first step|\\bstep (1|one)\\b|\\bwelcome\\b", 0),
        new Topic("sa", "SA talks", 0xFF19B3A1, 0xFF0A5F6E, null, 1),
        new Topic("aa", "AA talks", 0xFF6FA5F2, 0xFF3050C0, null, 2),
        new Topic("steps", "The Twelve Steps", 0xFFEBA24A, 0xFFB8601C, "\\bsteps?\\b", 0),
        new Topic("stories", "Personal stories", 0xFFEE8F9B, 0xFFB03260, "\\bstor(y|ies)\\b|\\bshares?\\b", 0),
        new Topic("sobriety", "Sobriety", 0xFF6FBF73, 0xFF267A4E, "\\bsobriety\\b|\\bsober\\b", 0),
        new Topic("surrender", "Surrender", 0xFF9B8CF0, 0xFF5B3FC0, "surrender|powerless", 0),
        new Topic("higher-power", "Higher Power", 0xFF7C8CF5, 0xFF3B3BA3, "\\bgod\\b|higher power|spiritual|prayer|faith", 0),
        new Topic("conventions", "Conventions", 0xFFF08A6A, 0xFFBE3F2A, "conven|conference|round-?up|international|retreat|marathon", 0),
        new Topic("workshops", "Workshops", 0xFF55C2D2, 0xFF1B7890, "workshop", 0),
        new Topic("history", "Old-timers & history", 0xFFC49A6C, 0xFF7F5230, "old.?timer|pioneer|founder|history", 0),
        new Topic("recent", "Recent years", 0xFF4FB3A5, 0xFF1C6B7A, null, 3),
        new Topic("classics", "Classics", 0xFF8E9AAF, 0xFF465166, null, 4),
    };

    private static volatile ArrayList<Talk> talks = new ArrayList<>();
    private static volatile HashMap<String, Talk> byId = new HashMap<>();
    private static String base = "https://audio.anchorwave.app/";
    private static boolean loading;
    private static volatile boolean loaded;
    private static final ArrayList<Runnable> waiters = new ArrayList<>();

    public static ArrayList<Talk> all() {
        return talks;
    }

    public static boolean isLoaded() {
        return loaded;
    }

    public static Talk find(String id) {
        return id == null ? null : byId.get(id);
    }

    /** Loads the list of talks (from the phone's copy first, the web if needed) and then runs done on the main thread. */
    public static void load(Runnable done) {
        if (loaded) {
            if (done != null) done.run();
            return;
        }
        if (done != null) waiters.add(done);
        if (loading) return;
        loading = true;
        Utilities.globalQueue.postRunnable(() -> {
            final File catalogFile = new File(ApplicationLoader.getFilesDirFixed(), "kw_talks.json");
            final File audioFile = new File(ApplicationLoader.getFilesDirFixed(), "kw_talks_audio.json");
            boolean ok = false;
            if (catalogFile.exists() && audioFile.exists()) {
                ok = parse(read(catalogFile), read(audioFile));
            }
            final boolean stale = !ok || System.currentTimeMillis() - catalogFile.lastModified() > REFRESH_MS;
            if (ok) deliver();
            if (stale) {
                try {
                    final String c = fetch(CATALOG), a = fetch(AUDIO);
                    if (parse(c, a)) {
                        write(catalogFile, c);
                        write(audioFile, a);
                    }
                } catch (Throwable e) {
                    FileLog.e(e);
                }
                deliver();
            }
        });
    }

    private static void deliver() {
        AndroidUtilities.runOnUIThread(() -> {
            loading = false;
            loaded = !talks.isEmpty();
            final ArrayList<Runnable> run = new ArrayList<>(waiters);
            waiters.clear();
            for (Runnable r : run) r.run();
        });
    }

    private static boolean parse(String catalog, String audio) {
        try {
            if (TextUtils.isEmpty(catalog)) return false;
            JSONObject lengths = null;
            String newBase = base;
            if (!TextUtils.isEmpty(audio)) {
                JSONObject a = new JSONObject(audio);
                newBase = a.optString("base", base);
                lengths = a.optJSONObject("talks");
            }
            final JSONArray arr = new JSONArray(catalog);
            final ArrayList<Talk> list = new ArrayList<>(arr.length());
            final HashMap<String, Talk> map = new HashMap<>();
            for (int i = 0; i < arr.length(); i++) {
                final JSONObject o = arr.getJSONObject(i);
                final Talk t = new Talk();
                t.id = o.optString("id", "");
                if (t.id.isEmpty()) continue;
                t.number = o.optInt("number", 0);
                t.speaker = clean(o.optString("speaker", ""));
                t.title = clean(o.optString("title", ""));
                t.location = clean(o.optString("location", ""));
                t.year = o.optInt("year", 0);
                t.image = o.isNull("image") ? null : o.optString("image", null);
                final JSONArray f = o.optJSONArray("fellowships");
                if (f != null) {
                    final StringBuilder sb = new StringBuilder();
                    for (int j = 0; j < f.length(); j++) {
                        if (j > 0) sb.append(' ');
                        sb.append(f.optString(j));
                    }
                    t.fellowships = sb.toString();
                }
                if (lengths != null) t.length = (int) lengths.optDouble(t.id, 0);
                if (t.title.isEmpty()) t.title = t.speaker;
                list.add(t);
                map.put(t.id, t);
            }
            if (list.isEmpty()) return false;
            base = newBase;
            talks = list;
            byId = map;
            return true;
        } catch (Throwable e) {
            FileLog.e(e);
            return false;
        }
    }

    private static String clean(String s) {
        return s == null || "null".equals(s) ? "" : s.trim();
    }

    public static String fetch(String address) throws Exception {
        final HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "Kinwave");
        try (InputStream in = c.getInputStream()) {
            return readAll(in);
        } finally {
            c.disconnect();
        }
    }

    private static String readAll(InputStream in) throws Exception {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > 8 * 1024 * 1024) break;
        }
        return out.toString("UTF-8");
    }

    private static String read(File f) {
        try (InputStream in = new FileInputStream(f)) {
            return readAll(in);
        } catch (Throwable e) {
            return null;
        }
    }

    private static void write(File f, String s) {
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(s.getBytes("UTF-8"));
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    // ---- lists ----

    public static ArrayList<Talk> inTopic(Topic topic) {
        final ArrayList<Talk> out = new ArrayList<>();
        for (Talk t : talks) if (topic.matches(t)) out.add(t);
        return out;
    }

    public static ArrayList<Talk> bySpeaker(String speaker) {
        final ArrayList<Talk> out = new ArrayList<>();
        for (Talk t : talks) if (t.speaker.equalsIgnoreCase(speaker)) out.add(t);
        return out;
    }

    /** Speakers with how many talks each has, most talks first. */
    public static List<Map.Entry<String, Integer>> speakers() {
        final LinkedHashMap<String, Integer> count = new LinkedHashMap<>();
        for (Talk t : talks) {
            if (t.speaker.isEmpty()) continue;
            final Integer n = count.get(t.speaker);
            count.put(t.speaker, n == null ? 1 : n + 1);
        }
        final ArrayList<Map.Entry<String, Integer>> list = new ArrayList<>(count.entrySet());
        java.util.Collections.sort(list, (a, b) -> {
            final int c = b.getValue() - a.getValue();
            return c != 0 ? c : a.getKey().compareToIgnoreCase(b.getKey());
        });
        return list;
    }

    public static ArrayList<Talk> withLength(int minSeconds, int maxSeconds) {
        final ArrayList<Talk> out = new ArrayList<>();
        for (Talk t : talks) if (t.length >= minSeconds && t.length <= maxSeconds) out.add(t);
        return out;
    }

    public static ArrayList<Talk> search(List<Talk> in, String query) {
        final String q = query == null ? "" : query.trim().toLowerCase();
        if (q.isEmpty()) return new ArrayList<>(in);
        final ArrayList<Talk> out = new ArrayList<>();
        for (Talk t : in) {
            if (t.title.toLowerCase().contains(q) || t.speaker.toLowerCase().contains(q) || t.location.toLowerCase().contains(q) || (t.year > 0 && String.valueOf(t.year).contains(q))) {
                out.add(t);
            }
        }
        return out;
    }

    // ---- favourites, where I stopped, what I played ----

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("kinwave_talks", Activity.MODE_PRIVATE);
    }

    private static ArrayList<String> idList(String key) {
        final String s = prefs().getString(key, "");
        return s.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(s.split(",")));
    }

    public static boolean isFavourite(String id) {
        return idList("fav").contains(id);
    }

    public static void setFavourite(String id, boolean on) {
        final ArrayList<String> list = idList("fav");
        list.remove(id);
        if (on) {
            list.add(0, id);
            persist(id);
        }
        prefs().edit().putString("fav", TextUtils.join(",", list)).apply();
    }

    public static ArrayList<Talk> favourites() {
        return resolve(idList("fav"));
    }

    private static final HashMap<String, Talk> known = new HashMap<>();

    /** Podcast episodes are not in the talks list, so the ones I play or keep are remembered here. */
    public static void remember(Talk t) {
        if (t != null && t.url != null) known.put(t.id, t);
    }

    /** Keeps a podcast episode's details on the phone, so it can be listed again after the app restarts. */
    public static void keep(String id) {
        persist(id);
    }

    private static void persist(String id) {
        final Talk t = known.get(id);
        if (t == null || t.url == null) return;
        try {
            final JSONObject o = new JSONObject();
            o.put("id", t.id).put("title", t.title).put("speaker", t.speaker).put("url", t.url).put("length", t.length).put("date", t.date);
            if (t.image != null) o.put("image", t.image);
            prefs().edit().putString("ep_" + id, o.toString()).apply();
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static Talk byAnyId(String id) {
        return id == null ? null : lookup(id);
    }

    // ---- sleep timer ----

    private static String lastPlayedId;
    private static long sleepAt;
    private static boolean sleepAtEnd;
    private static final Runnable sleepNow = () -> {
        sleepAt = 0;
        sleepAtEnd = false;
        prefs().edit().putLong("sleepWall", 0).putBoolean("sleepEnd", false).apply();
        final MediaController mc = MediaController.getInstance();
        final MessageObject playing = mc.getPlayingMessageObject();
        if (playing != null && !mc.isMessagePaused()) mc.pauseMessage(playing);
    };

    /** Stop playing after some minutes, or when the talk that is playing now ends. Zero and false turns it off. */
    public static void setSleep(int minutes, boolean atEnd) {
        AndroidUtilities.cancelRunOnUIThread(sleepNow);
        sleepAt = 0;
        sleepAtEnd = atEnd;
        long wall = 0;
        if (minutes > 0) {
            sleepAt = android.os.SystemClock.elapsedRealtime() + minutes * 60000L;
            wall = System.currentTimeMillis() + minutes * 60000L;
            AndroidUtilities.runOnUIThread(sleepNow, minutes * 60000L);
        }
        // Kept on the phone too, so the timer still counts if the app is closed and opened again.
        prefs().edit().putLong("sleepWall", wall).putBoolean("sleepEnd", atEnd).apply();
    }

    private static boolean sleepRestored;

    /** Picks the timer up again after the app was closed. Called when something starts playing or the player opens. */
    public static void restoreSleep() {
        if (sleepRestored) return;
        sleepRestored = true;
        final long wall = prefs().getLong("sleepWall", 0);
        final long left = wall - System.currentTimeMillis();
        sleepAtEnd = prefs().getBoolean("sleepEnd", false);
        if (wall > 0 && left > 0 && left < 3 * 3600000L) {
            sleepAt = android.os.SystemClock.elapsedRealtime() + left;
            AndroidUtilities.runOnUIThread(sleepNow, left);
        } else if (wall > 0) {
            // The time ran out while the app was closed: it stays off, and nothing starts by itself.
            prefs().edit().putLong("sleepWall", 0).apply();
        }
    }

    /** What the sleep timer button should say, or null when the timer is off. */
    public static String sleepLabel() {
        restoreSleep();
        if (sleepAtEnd) return "end of talk";
        if (sleepAt <= 0) return null;
        final long left = sleepAt - android.os.SystemClock.elapsedRealtime();
        return left <= 0 ? null : Math.max(1, Math.round(left / 60000f)) + " min";
    }

    private static Talk lookup(String id) {
        Talk t = byId.get(id);
        if (t == null) t = known.get(id);
        if (t == null) {
            final String json = prefs().getString("ep_" + id, null);
            if (json != null) {
                try {
                    final JSONObject o = new JSONObject(json);
                    t = new Talk();
                    t.id = id;
                    t.title = o.optString("title", "");
                    t.speaker = o.optString("speaker", "");
                    t.url = o.optString("url", null);
                    t.length = o.optInt("length", 0);
                    t.date = o.optLong("date", 0);
                    t.image = o.has("image") ? o.optString("image", null) : null;
                    if (t.url == null) return null;
                    known.put(id, t);
                } catch (Throwable e) {
                    return null;
                }
            }
        }
        return t;
    }

    private static ArrayList<Talk> resolve(List<String> ids) {
        final ArrayList<Talk> out = new ArrayList<>();
        final HashSet<String> seen = new HashSet<>();
        for (String id : ids) {
            final Talk t = lookup(id);
            if (t != null && seen.add(id)) out.add(t);
        }
        return out;
    }

    /** How far through a talk I am, 0 to 1, or 0 if I never started it. Telegram's player keeps this for long audio. */
    public static float progress(Talk t) {
        final float p = ApplicationLoader.applicationContext.getSharedPreferences("media_saved_pos", Activity.MODE_PRIVATE).getFloat(t.positionKey(), -1);
        return p > 0 ? Math.min(1f, p) : 0f;
    }

    /** Talks I started and have not finished, the latest first. */
    public static ArrayList<Talk> continueListening() {
        final ArrayList<Talk> out = new ArrayList<>();
        for (Talk t : resolve(idList("recent"))) {
            final float p = progress(t);
            if (p > 0.005f && p < 0.97f) out.add(t);
        }
        return out;
    }

    public static ArrayList<Talk> recent() {
        return resolve(idList("recent"));
    }

    /** Called by the player when a talk starts. */
    public static void onPlay(MessageObject messageObject) {
        if (messageObject == null || messageObject.kwTalkId == null) return;
        restoreSleep();
        if (sleepAtEnd && !messageObject.kwTalkId.equals(lastPlayedId) && lastPlayedId != null) {
            // The talk the timer was set on has ended and the next one is starting: stop here.
            sleepAtEnd = false;
            AndroidUtilities.runOnUIThread(sleepNow, 400);
        }
        lastPlayedId = messageObject.kwTalkId;
        final ArrayList<String> list = idList("recent");
        list.remove(messageObject.kwTalkId);
        list.add(0, messageObject.kwTalkId);
        while (list.size() > 40) list.remove(list.size() - 1);
        persist(messageObject.kwTalkId);
        prefs().edit().putString("recent", TextUtils.join(",", list)).apply();
    }

    // ---- playing ----

    public static String streamUrl(Talk t) {
        if (t.url != null) return t.url;
        if (t.length > 0) return base + t.id + ".mp3";
        return "https://drive.usercontent.google.com/download?id=" + t.id + "&export=download&confirm=t";
    }

    public static String subtitle(Talk t) {
        final StringBuilder sb = new StringBuilder(t.speaker);
        if (t.url != null && t.date > 0) {
            sb.setLength(0);
            sb.append(new java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault()).format(new java.util.Date(t.date)));
        }
        if (t.year > 0) sb.append(sb.length() > 0 ? " · " : "").append(t.year);
        if (t.length > 0) sb.append(sb.length() > 0 ? " · " : "").append(Math.max(1, Math.round(t.length / 60f))).append(" min");
        return sb.toString();
    }

    /** A stand-in audio message, so Telegram's own player, lock screen controls and speed button all work. */
    private static MessageObject message(int account, Talk t, int id) {
        final TLRPC.TL_message message = new TLRPC.TL_message();
        message.out = true;
        message.id = id;
        message.peer_id = new TLRPC.TL_peerUser();
        message.from_id = new TLRPC.TL_peerUser();
        message.peer_id.user_id = message.from_id.user_id = UserConfig.getInstance(account).getClientUserId();
        message.date = (int) (System.currentTimeMillis() / 1000);
        message.message = "";
        // A downloaded talk plays from the phone, with no internet needed.
        final java.io.File local = KinwaveDownloads.file(t);
        message.attachPath = local.exists() ? local.getAbsolutePath() : "";
        message.media = new TLRPC.TL_messageMediaDocument();
        message.media.flags |= 3;
        message.media.document = new TLRPC.TL_document();
        message.flags |= TLRPC.MESSAGE_FLAG_HAS_MEDIA | TLRPC.MESSAGE_FLAG_HAS_FROM_ID;

        message.media.document.id = t.docId();
        message.media.document.access_hash = 0;
        message.media.document.file_reference = new byte[0];
        message.media.document.date = message.date;
        message.media.document.mime_type = "audio/mpeg";
        message.media.document.size = 1;
        message.media.document.dc_id = 0;

        final TLRPC.TL_documentAttributeAudio audio = new TLRPC.TL_documentAttributeAudio();
        audio.duration = t.length;
        audio.title = t.title;
        audio.performer = t.speaker;
        audio.flags |= 3;
        message.media.document.attributes.add(audio);

        final TLRPC.TL_documentAttributeFilename fileName = new TLRPC.TL_documentAttributeFilename();
        fileName.file_name = t.docId() + ".mp3";
        message.media.document.attributes.add(fileName);

        final MessageObject mo = new MessageObject(account, message, false, true);
        mo.kwStreamUrl = streamUrl(t);
        mo.kwArtUrl = t.image;
        mo.kwTalkId = t.id;
        return mo;
    }

    /** Plays a talk, with the rest of its list lined up after it. */
    public static void play(int account, List<Talk> list, Talk talk) {
        if (talk == null) return;
        final MediaController mc = MediaController.getInstance();
        final MessageObject playing = mc.getPlayingMessageObject();
        if (playing != null && talk.id.equals(playing.kwTalkId)) {
            if (mc.isMessagePaused()) mc.playMessage(playing); else mc.pauseMessage(playing);
            return;
        }
        // Keep the queue a sensible size: the talk, and up to 150 after it.
        int start = list == null ? -1 : list.indexOf(talk);
        final ArrayList<Talk> queue = new ArrayList<>();
        if (start < 0) {
            queue.add(talk);
        } else {
            for (int i = start; i < list.size() && queue.size() < 150; i++) queue.add(list.get(i));
        }
        // Telegram plays a list from its end towards its start, so the first talk gets the lowest number.
        final ArrayList<MessageObject> messages = new ArrayList<>(queue.size());
        final int n = queue.size();
        for (int i = 0; i < n; i++) {
            remember(queue.get(i));
            messages.add(message(account, queue.get(i), -(n - i)));
        }
        mc.setPlaylist(messages, messages.get(0), 0, false, null);
    }

    public static String playingId() {
        final MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
        return playing == null ? null : playing.kwTalkId;
    }
}
