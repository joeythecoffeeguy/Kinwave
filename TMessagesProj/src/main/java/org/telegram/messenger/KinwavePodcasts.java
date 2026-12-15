package org.telegram.messenger;

import android.app.Activity;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.util.Xml;

import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Kinwave: recovery podcasts in the Listen tab. The starter shows come with the app; each show's episodes are read
 * straight from that show's own public feed, and the audio plays from the show's own host. Nothing goes through Telegram.
 */
public class KinwavePodcasts {

    private static final long REFRESH_MS = 3 * 60 * 60 * 1000L;
    private static final int MAX_EPISODES = 1500;

    public static class Show {
        public String url, title, image;
        public boolean added;
    }

    public interface Done<T> {
        void run(T result);
    }

    private static ArrayList<Show> seed;

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("kinwave_podcasts", Activity.MODE_PRIVATE);
    }

    private static ArrayList<Show> parseShows(String json, boolean added) {
        final ArrayList<Show> out = new ArrayList<>();
        try {
            final JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                final JSONObject o = arr.getJSONObject(i);
                final Show s = new Show();
                s.url = o.optString("url", "");
                s.title = o.optString("title", "");
                s.image = o.isNull("image") ? null : o.optString("image", null);
                s.added = added;
                if (!s.url.isEmpty()) out.add(s);
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
        return out;
    }

    /** Every show: the ones I added first, then the ones that come with the app. */
    public static ArrayList<Show> shows() {
        if (seed == null) {
            try (InputStream in = ApplicationLoader.applicationContext.getAssets().open("kw_podcasts.json")) {
                seed = parseShows(readAll(in, 4 * 1024 * 1024), false);
            } catch (Throwable e) {
                FileLog.e(e);
                seed = new ArrayList<>();
            }
        }
        final ArrayList<Show> out = parseShows(prefs().getString("added", "[]"), true);
        out.addAll(seed);
        return out;
    }

    private static void saveAdded(List<Show> list) {
        try {
            final JSONArray arr = new JSONArray();
            for (Show s : list) {
                final JSONObject o = new JSONObject();
                o.put("url", s.url).put("title", s.title);
                if (s.image != null) o.put("image", s.image);
                arr.put(o);
            }
            prefs().edit().putString("added", arr.toString()).apply();
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static void remove(Show show) {
        final ArrayList<Show> added = parseShows(prefs().getString("added", "[]"), true);
        for (int i = added.size() - 1; i >= 0; i--) if (added.get(i).url.equals(show.url)) added.remove(i);
        saveAdded(added);
        setFollowed(show.url, false);
    }

    private static ArrayList<String> followList() {
        final String s = prefs().getString("follow", "");
        return s.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(s.split("\n")));
    }

    public static boolean isFollowed(String url) {
        return followList().contains(url);
    }

    public static void setFollowed(String url, boolean on) {
        final ArrayList<String> list = followList();
        list.remove(url);
        if (on) list.add(0, url);
        prefs().edit().putString("follow", TextUtils.join("\n", list)).apply();
    }

    public static ArrayList<Show> followed() {
        final ArrayList<Show> all = shows(), out = new ArrayList<>();
        for (String url : followList()) {
            for (Show s : all) {
                if (s.url.equals(url)) {
                    out.add(s);
                    break;
                }
            }
        }
        return out;
    }

    // ---- feeds ----

    private static File cacheFile(String url) {
        final File dir = new File(ApplicationLoader.getFilesDirFixed(), "kwpod");
        dir.mkdirs();
        return new File(dir, Utilities.MD5(url) + ".xml");
    }

    private static void download(String address, File to) throws Exception {
        String url = address;
        for (int hop = 0; hop < 5; hop++) {
            final HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(12000);
            c.setReadTimeout(25000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) Kinwave");
            try {
                final int code = c.getResponseCode();
                if (code >= 300 && code < 400) {
                    final String next = c.getHeaderField("Location");
                    if (next == null) throw new Exception("redirect");
                    url = new URL(new URL(url), next).toString();
                    continue;
                }
                if (code != 200) throw new Exception("http " + code);
                final File tmp = new File(to.getPath() + ".tmp");
                try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(tmp)) {
                    final byte[] buf = new byte[32768];
                    int n;
                    long total = 0;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        total += n;
                        if (total > 24L * 1024 * 1024) throw new Exception("too big");
                    }
                }
                if (!tmp.renameTo(to)) {
                    to.delete();
                    tmp.renameTo(to);
                }
                return;
            } finally {
                c.disconnect();
            }
        }
        throw new Exception("too many redirects");
    }

    private static String readAll(InputStream in, int max) throws Exception {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0 && out.size() < max) out.write(buf, 0, n);
        return out.toString("UTF-8");
    }

    private static long parseDate(String s) {
        if (TextUtils.isEmpty(s)) return 0;
        final String[] formats = {"EEE, dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm:ss zzz", "dd MMM yyyy HH:mm:ss Z", "EEE, dd MMM yyyy HH:mm Z", "yyyy-MM-dd'T'HH:mm:ssZ"};
        for (String f : formats) {
            try {
                final Date d = new SimpleDateFormat(f, Locale.US).parse(s.trim());
                if (d != null) return d.getTime();
            } catch (Throwable ignore) {
            }
        }
        return 0;
    }

    private static int parseDuration(String s) {
        if (TextUtils.isEmpty(s)) return 0;
        try {
            final String[] parts = s.trim().split(":");
            int total = 0;
            for (String p : parts) total = total * 60 + (int) Double.parseDouble(p.trim());
            return Math.max(0, total);
        } catch (Throwable e) {
            return 0;
        }
    }

    private static class Feed {
        String title, image;
        final ArrayList<KinwaveTalks.Talk> episodes = new ArrayList<>();
    }

    private static Feed parse(File file, Show show) throws Exception {
        final Feed feed = new Feed();
        try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
            final XmlPullParser p = Xml.newPullParser();
            p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
            p.setInput(in, null);
            boolean inItem = false, inImage = false;
            String title = null, guid = null, audio = null, image = null, date = null, duration = null;
            int depthItem = 0;
            for (int ev = p.next(); ev != XmlPullParser.END_DOCUMENT; ev = p.next()) {
                if (ev == XmlPullParser.START_TAG) {
                    final String name = p.getName();
                    if ("item".equals(name)) {
                        inItem = true;
                        depthItem = p.getDepth();
                        title = guid = audio = image = date = duration = null;
                    } else if (inItem) {
                        if (p.getDepth() != depthItem + 1) continue;
                        switch (name) {
                            case "title": title = text(p); break;
                            case "guid": guid = text(p); break;
                            case "pubDate": date = text(p); break;
                            case "itunes:duration": duration = text(p); break;
                            case "itunes:image": image = p.getAttributeValue(null, "href"); break;
                            case "enclosure": {
                                final String type = p.getAttributeValue(null, "type");
                                final String u = p.getAttributeValue(null, "url");
                                if (u != null && (type == null || type.startsWith("audio") || audio == null)) audio = u;
                                break;
                            }
                        }
                    } else {
                        if ("image".equals(name)) {
                            inImage = true;
                        } else if ("url".equals(name) && inImage) {
                            if (feed.image == null) feed.image = text(p);
                        } else if ("title".equals(name) && !inImage) {
                            if (feed.title == null) feed.title = text(p);
                        } else if ("itunes:image".equals(name)) {
                            final String href = p.getAttributeValue(null, "href");
                            if (href != null) feed.image = href;
                        }
                    }
                } else if (ev == XmlPullParser.END_TAG) {
                    final String name = p.getName();
                    if ("image".equals(name)) inImage = false;
                    if (inItem && "item".equals(name)) {
                        inItem = false;
                        if (audio != null && feed.episodes.size() < MAX_EPISODES) {
                            final KinwaveTalks.Talk t = new KinwaveTalks.Talk();
                            String address = audio.trim();
                            if (address.startsWith("http://")) address = "https://" + address.substring(7);
                            t.url = address;
                            t.id = "p" + Utilities.MD5(show.url + "|" + (TextUtils.isEmpty(guid) ? audio : guid));
                            t.title = title == null ? "" : title.trim();
                            t.speaker = show.title == null ? "" : show.title;
                            t.image = !TextUtils.isEmpty(image) ? image : (feed.image != null ? feed.image : show.image);
                            t.date = parseDate(date);
                            t.length = parseDuration(duration);
                            feed.episodes.add(t);
                        }
                    }
                }
            }
        }
        return feed;
    }

    private static String text(XmlPullParser p) throws Exception {
        final StringBuilder sb = new StringBuilder();
        int depth = 1;
        while (depth > 0) {
            final int ev = p.next();
            if (ev == XmlPullParser.TEXT) sb.append(p.getText());
            else if (ev == XmlPullParser.START_TAG) depth++;
            else if (ev == XmlPullParser.END_TAG) depth--;
            else if (ev == XmlPullParser.END_DOCUMENT) break;
        }
        return sb.toString().trim();
    }

    private static Feed loadSync(Show show, boolean cachedOnly) {
        final File file = cacheFile(show.url);
        final boolean fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < REFRESH_MS;
        if (!fresh && !cachedOnly) {
            try {
                download(show.url, file);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }
        if (!file.exists()) return null;
        try {
            return parse(file, show);
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        }
    }

    /** The episodes of a show, newest first as the show lists them. Gives null if it could not be read. */
    public static void episodes(Show show, Done<ArrayList<KinwaveTalks.Talk>> done) {
        Utilities.globalQueue.postRunnable(() -> {
            final Feed feed = loadSync(show, false);
            AndroidUtilities.runOnUIThread(() -> done.run(feed == null ? null : feed.episodes));
        });
    }

    /** The newest episodes across the shows I follow. */
    public static void latest(Done<ArrayList<KinwaveTalks.Talk>> done) {
        final ArrayList<Show> mine = followed();
        Utilities.globalQueue.postRunnable(() -> {
            final ArrayList<KinwaveTalks.Talk> out = new ArrayList<>();
            for (int i = 0; i < mine.size() && i < 15; i++) {
                final Feed feed = loadSync(mine.get(i), false);
                if (feed == null) continue;
                for (int j = 0; j < feed.episodes.size() && j < 3; j++) out.add(feed.episodes.get(j));
            }
            Collections.sort(out, (a, b) -> Long.compare(b.date, a.date));
            while (out.size() > 8) out.remove(out.size() - 1);
            AndroidUtilities.runOnUIThread(() -> done.run(out));
        });
    }

    /** Adds a show from its feed link. Gives the show, or null if the link is not a podcast feed. */
    public static void add(String address, Done<Show> done) {
        String a = address == null ? "" : address.trim();
        if (a.startsWith("http://")) a = "https://" + a.substring(7);
        if (!a.isEmpty() && !a.startsWith("https://")) a = "https://" + a;
        final String url = a;
        Utilities.globalQueue.postRunnable(() -> {
            Show result = null;
            if (!url.isEmpty()) {
                final Show s = new Show();
                s.url = url;
                s.added = true;
                final Feed feed = loadSync(s, false);
                if (feed != null && !feed.episodes.isEmpty()) {
                    s.title = TextUtils.isEmpty(feed.title) ? url : feed.title;
                    s.image = feed.image;
                    result = s;
                } else {
                    cacheFile(url).delete();
                }
            }
            final Show show = result;
            AndroidUtilities.runOnUIThread(() -> {
                if (show != null) {
                    boolean exists = false;
                    for (Show other : shows()) if (other.url.equals(show.url)) exists = true;
                    if (!exists) {
                        final ArrayList<Show> added = parseShows(prefs().getString("added", "[]"), true);
                        added.add(0, show);
                        saveAdded(added);
                    }
                    setFollowed(show.url, true);
                }
                done.run(show);
            });
        });
    }
}
