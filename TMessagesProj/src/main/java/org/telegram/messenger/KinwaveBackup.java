package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Map;

/** Kinwave's own choices saved as one small file in the person's Saved Messages. No Kinwave server. */
public class KinwaveBackup {
    public static final String FILE = "kinwave-backup.json";
    private static final String TAG = "#kinwavebackup";
    private static final String[] GROUPS = {"kinwave", "kinwave_talks", "kinwave_podcasts"};

    private static boolean skip(String group, String key) {
        if ("kinwave".equals(group)) return key.startsWith("pin") || key.equals("backupAt");
        if ("kinwave_talks".equals(group)) return key.equals("downloads") || key.startsWith("sleep");
        return false;
    }

    public static long lastBackup() {
        return Kinwave.rawPrefs().getLong("backupAt", 0);
    }

    private static JSONObject collect() throws Exception {
        JSONObject root = new JSONObject();
        root.put("v", 1);
        root.put("made", System.currentTimeMillis());
        for (String group : GROUPS) {
            SharedPreferences prefs = ApplicationLoader.applicationContext.getSharedPreferences(group, Context.MODE_PRIVATE);
            JSONObject out = new JSONObject();
            for (Map.Entry<String, ?> e : prefs.getAll().entrySet()) {
                if (skip(group, e.getKey())) continue;
                Object v = e.getValue();
                JSONObject one = new JSONObject();
                if (v instanceof Boolean) one.put("t", "b").put("v", (Boolean) v);
                else if (v instanceof Long) one.put("t", "l").put("v", (Long) v);
                else if (v instanceof Integer) one.put("t", "i").put("v", (Integer) v);
                else if (v instanceof Float) one.put("t", "f").put("v", (double) (Float) v);
                else if (v instanceof String) one.put("t", "s").put("v", (String) v);
                else continue;
                out.put(e.getKey(), one);
            }
            root.put(group, out);
        }
        return root;
    }

    /** Sends the file to Saved Messages. Returns false when it could not be made. */
    public static boolean backup(int account) {
        try {
            File dir = new File(ApplicationLoader.applicationContext.getCacheDir(), "kwbackup");
            dir.mkdirs();
            File file = new File(dir, FILE);
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(collect().toString().getBytes("UTF-8"));
            }
            long self = UserConfig.getInstance(account).getClientUserId();
            String caption = TAG + "\nKinwave settings backup. Keep this message to restore your setup after a reinstall.";
            SendMessagesHelper.prepareSendingDocument(AccountInstance.getInstance(account), file.getAbsolutePath(), file.getAbsolutePath(), null, caption, "application/json", self, null, null, null, null, null, false, 0, null, null, false);
            Kinwave.rawPrefs().edit().putLong("backupAt", System.currentTimeMillis()).apply();
            return true;
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    public interface Done {
        /** error is null when the restore worked. */
        void run(String error);
    }

    /** Finds the newest backup in Saved Messages and puts its choices back. */
    public static void restore(int account, Done done) {
        TLRPC.TL_messages_search req = new TLRPC.TL_messages_search();
        req.peer = new TLRPC.TL_inputPeerSelf();
        req.q = "kinwavebackup";
        req.filter = new TLRPC.TL_inputMessagesFilterDocument();
        req.limit = 10;
        ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (!(response instanceof TLRPC.messages_Messages)) {
                done.run("Could not reach Telegram. Try again.");
                return;
            }
            TLRPC.Message found = null;
            for (TLRPC.Message m : ((TLRPC.messages_Messages) response).messages) {
                if (m.media != null && m.media.document != null && FILE.equals(FileLoader.getDocumentFileName(m.media.document)) && m.media.document.size < 2 * 1024 * 1024) {
                    if (found == null || m.date > found.date) found = m;
                }
            }
            if (found == null) {
                done.run("No backup found in your Saved Messages.");
                return;
            }
            final TLRPC.Message message = found;
            final TLRPC.Document document = message.media.document;
            final File ready = FileLoader.getInstance(account).getPathToMessage(message);
            if (ready != null && ready.exists() && ready.length() == document.size) {
                apply(ready, done);
                return;
            }
            final String name = FileLoader.getAttachFileName(document);
            final boolean[] finished = {false};
            final NotificationCenter center = NotificationCenter.getInstance(account);
            final NotificationCenter.NotificationCenterDelegate[] observer = new NotificationCenter.NotificationCenterDelegate[1];
            final Runnable stop = () -> {
                center.removeObserver(observer[0], NotificationCenter.fileLoaded);
                center.removeObserver(observer[0], NotificationCenter.fileLoadFailed);
            };
            observer[0] = (id, acc, args) -> {
                if (finished[0] || args.length == 0 || !name.equals(args[0])) return;
                finished[0] = true;
                AndroidUtilities.runOnUIThread(() -> {
                    stop.run();
                    if (id == NotificationCenter.fileLoaded) {
                        apply(FileLoader.getInstance(account).getPathToMessage(message), done);
                    } else {
                        done.run("Could not download the backup. Try again.");
                    }
                });
            };
            center.addObserver(observer[0], NotificationCenter.fileLoaded);
            center.addObserver(observer[0], NotificationCenter.fileLoadFailed);
            FileLoader.getInstance(account).loadFile(document, new MessageObject(account, message, false, false), FileLoader.PRIORITY_HIGH, 0);
            AndroidUtilities.runOnUIThread(() -> {
                if (finished[0]) return;
                finished[0] = true;
                stop.run();
                done.run("The download took too long. Try again.");
            }, 40000);
        }));
    }

    private static void apply(File file, Done done) {
        try {
            if (file == null || !file.exists()) {
                done.run("Could not open the backup.");
                return;
            }
            byte[] data = new byte[(int) file.length()];
            try (java.io.FileInputStream in = new java.io.FileInputStream(file)) {
                int off = 0, n;
                while (off < data.length && (n = in.read(data, off, data.length - off)) > 0) off += n;
            }
            JSONObject root = new JSONObject(new String(data, "UTF-8"));
            for (String group : GROUPS) {
                JSONObject in = root.optJSONObject(group);
                if (in == null) continue;
                SharedPreferences.Editor editor = ApplicationLoader.applicationContext.getSharedPreferences(group, Context.MODE_PRIVATE).edit();
                java.util.Iterator<String> keys = in.keys();
                while (keys.hasNext()) {
                    String key = keys.next();
                    if (skip(group, key)) continue;
                    JSONObject one = in.optJSONObject(key);
                    if (one == null) continue;
                    String t = one.optString("t");
                    if ("b".equals(t)) editor.putBoolean(key, one.getBoolean("v"));
                    else if ("l".equals(t)) editor.putLong(key, one.getLong("v"));
                    else if ("i".equals(t)) editor.putInt(key, one.getInt("v"));
                    else if ("f".equals(t)) editor.putFloat(key, (float) one.getDouble("v"));
                    else if ("s".equals(t)) editor.putString(key, one.getString("v"));
                }
                editor.commit();
            }
            Kinwave.reload();
            done.run(null);
        } catch (Exception e) {
            FileLog.e(e);
            done.run("The backup file could not be read.");
        }
    }
}
