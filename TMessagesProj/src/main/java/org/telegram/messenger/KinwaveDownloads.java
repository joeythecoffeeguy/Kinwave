package org.telegram.messenger;

import android.app.Activity;
import android.content.SharedPreferences;
import android.text.TextUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kinwave: talks and podcast episodes kept on the phone, to listen with no internet. The audio is saved in the app's
 * own private folder (other apps cannot see it) and comes straight from where the talk is hosted, not through Telegram.
 */
public class KinwaveDownloads {

    private static final DispatchQueue queue = new DispatchQueue("kwDownloads");
    /** Talk id to how far the download is, 0 to 1. Only while it is waiting or downloading. */
    private static final ConcurrentHashMap<String, Float> active = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Boolean> cancelled = new ConcurrentHashMap<>();
    private static final ArrayList<Runnable> listeners = new ArrayList<>();

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("kinwave_talks", Activity.MODE_PRIVATE);
    }

    private static File dir() {
        final File d = new File(ApplicationLoader.getFilesDirFixed(), "kwdl");
        d.mkdirs();
        return d;
    }

    public static File file(KinwaveTalks.Talk t) {
        return new File(dir(), t.docId() + ".mp3");
    }

    public static boolean has(KinwaveTalks.Talk t) {
        return t != null && file(t).exists();
    }

    /** 0 to 1 while downloading, or -1 when this talk is not being downloaded. */
    public static float progress(KinwaveTalks.Talk t) {
        final Float p = t == null ? null : active.get(t.id);
        return p == null ? -1f : p;
    }

    public static void addListener(Runnable r) {
        if (!listeners.contains(r)) listeners.add(r);
    }

    public static void removeListener(Runnable r) {
        listeners.remove(r);
    }

    private static void changed() {
        AndroidUtilities.runOnUIThread(() -> {
            for (Runnable r : new ArrayList<>(listeners)) r.run();
        });
    }

    private static ArrayList<String> ids() {
        final String s = prefs().getString("downloads", "");
        return s.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(s.split(",")));
    }

    private static void saveIds(ArrayList<String> list) {
        prefs().edit().putString("downloads", TextUtils.join(",", list)).apply();
    }

    /** What is on the phone, the latest first. */
    public static ArrayList<KinwaveTalks.Talk> list() {
        final ArrayList<KinwaveTalks.Talk> out = new ArrayList<>();
        for (String id : ids()) {
            final KinwaveTalks.Talk t = KinwaveTalks.byAnyId(id);
            if (t != null && has(t)) out.add(t);
        }
        return out;
    }

    public static long totalBytes() {
        long total = 0;
        final File[] files = dir().listFiles();
        if (files != null) for (File f : files) total += f.length();
        return total;
    }

    public static void remove(KinwaveTalks.Talk t) {
        if (t == null) return;
        cancelled.put(t.id, true);
        active.remove(t.id);
        file(t).delete();
        new File(file(t).getPath() + ".part").delete();
        final ArrayList<String> list = ids();
        list.remove(t.id);
        saveIds(list);
        changed();
    }

    public static void start(KinwaveTalks.Talk t) {
        if (t == null || has(t) || active.containsKey(t.id)) return;
        KinwaveTalks.remember(t);
        KinwaveTalks.keep(t.id);
        active.put(t.id, 0f);
        cancelled.remove(t.id);
        changed();
        final String address = KinwaveTalks.streamUrl(t);
        queue.postRunnable(() -> {
            final File target = file(t);
            final File part = new File(target.getPath() + ".part");
            boolean ok = false;
            try {
                String url = address;
                for (int hop = 0; hop < 6 && !ok; hop++) {
                    final HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(30000);
                    c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) Kinwave");
                    try {
                        final int code = c.getResponseCode();
                        if (code >= 300 && code < 400) {
                            final String next = c.getHeaderField("Location");
                            if (next == null) break;
                            url = new URL(new URL(url), next).toString();
                            continue;
                        }
                        if (code != 200) break;
                        final long length = c.getContentLength();
                        long done = 0, lastTold = 0;
                        try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(part)) {
                            final byte[] buf = new byte[65536];
                            int n;
                            while ((n = in.read(buf)) > 0) {
                                if (cancelled.containsKey(t.id)) throw new Exception("cancelled");
                                out.write(buf, 0, n);
                                done += n;
                                final long now = System.currentTimeMillis();
                                if (now - lastTold > 400) {
                                    lastTold = now;
                                    active.put(t.id, length > 0 ? Math.min(0.99f, done / (float) length) : 0f);
                                    changed();
                                }
                            }
                        }
                        // A real audio file is never this small: an error page would be.
                        ok = done > 50 * 1024 && (length <= 0 || done >= length) && part.renameTo(target);
                        break;
                    } finally {
                        c.disconnect();
                    }
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
            final boolean success = ok;
            if (!success) part.delete();
            AndroidUtilities.runOnUIThread(() -> {
                active.remove(t.id);
                if (success && !cancelled.containsKey(t.id)) {
                    final ArrayList<String> list = ids();
                    list.remove(t.id);
                    list.add(0, t.id);
                    saveIds(list);
                } else {
                    target.delete();
                    if (!cancelled.containsKey(t.id)) lastFailed = t.title;
                }
                cancelled.remove(t.id);
                changed();
            });
        });
    }

    private static String lastFailed;

    /** The title of a download that just failed, once, so a page can say so. */
    public static String takeFailed() {
        final String f = lastFailed;
        lastFailed = null;
        return f;
    }
}
