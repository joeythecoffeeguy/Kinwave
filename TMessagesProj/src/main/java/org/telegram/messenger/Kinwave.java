package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.LaunchActivity;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.concurrent.ConcurrentHashMap;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Kinwave: the app's own choices, kept on this phone only. */
public class Kinwave {

    /** Safe Mode parts. Each one works only while Safe Mode itself is on. */
    public static final String ADULT = "safeAdult";
    public static final String STRANGERS = "safeStrangers";
    public static final String DISCOVERY = "safeDiscovery";
    public static final String MONEY = "safeMoney";
    public static final String SCREEN = "safeScreen";
    public static final String LINKS = "safeLinks";
    public static final String PREVIEW = "safePreview";

    private static SharedPreferences prefs;
    private static final ConcurrentHashMap<String, Boolean> cache = new ConcurrentHashMap<>();

    private static SharedPreferences prefs() {
        if (prefs == null) {
            prefs = ApplicationLoader.applicationContext.getSharedPreferences("kinwave", Context.MODE_PRIVATE);
        }
        return prefs;
    }

    private static boolean get(String key, boolean def) {
        Boolean v = cache.get(key);
        if (v == null) {
            v = prefs().getBoolean(key, def);
            cache.put(key, v);
        }
        return v;
    }

    private static void set(String key, boolean value) {
        cache.put(key, value);
        prefs().edit().putBoolean(key, value).apply();
    }

    /** No story circles above the chats. On unless turned off in Kinwave Settings. */
    public static boolean hideStories() {
        return get("hideStories", true);
    }

    public static void setHideStories(boolean value) {
        set("hideStories", value);
    }

    /** No Premium upgrade offers. On unless turned off in Kinwave Settings. */
    /** "Help me say this" in the chat menu: ready-made caring words, on the phone only. */
    public static boolean sayHelp() {
        return get("sayHelp", true);
    }

    public static void setSayHelp(boolean value) {
        set("sayHelp", value);
    }

    public static boolean hidePremium() {
        return get("hidePremium", true);
    }

    public static void setHidePremium(boolean value) {
        set("hidePremium", value);
    }

    // ---- Safe Mode ----

    public static boolean safeMode() {
        return get("safeMode", true);
    }

    public static void setSafeMode(boolean value) {
        set("safeMode", value);
    }

    /** The switch itself, whether or not Safe Mode is on. */
    public static boolean part(String key) {
        return get(key, !SCREEN.equals(key));
    }

    public static void setPart(String key, boolean value) {
        set(key, value);
    }

    /** True when this part of Safe Mode is in force right now. */
    public static boolean safe(String key) {
        return safeMode() && part(key);
    }

    public static boolean isAdultReason(String reason) {
        return "sensitive".equals(reason) || "porn".equals(reason);
    }

    public static String blockedText() {
        return LocaleController.getString(R.string.KinwaveBlocked);
    }

    public static void toastBlocked() {
        AndroidUtilities.runOnUIThread(() -> {
            try {
                BaseFragment fragment = LaunchActivity.getSafeLastFragment();
                if (fragment != null) {
                    BulletinFactory.of(fragment).createErrorBulletin(blockedText()).show();
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
        });
    }

    /** Someone who is not in the contacts. Telegram's own service accounts are never strangers. */
    public static boolean isStrangerUser(TLRPC.User user, boolean ifUnknown) {
        if (user == null) return ifUnknown;
        return !(user.contact || user.mutual_contact || user.self || user.support || user.verified || user.id == 777000);
    }

    /** A stranger you have not talked with: not a contact, and no message of yours that they have read. */
    public static boolean isStranger(int account, TLRPC.User user, boolean ifUnknown) {
        if (user == null) return ifUnknown;
        if (!isStrangerUser(user, ifUnknown)) return false;
        if (user.id == sponsor(account)) return false;
        try {
            Integer read = MessagesController.getInstance(account).dialogs_read_outbox_max.get(user.id);
            if (read != null && read > 0) return false;
        } catch (Exception ignore) {}
        return true;
    }

    /** Safe Mode only opens groups, channels and bots the person already has. */
    public static boolean blockedToOpen(int account, TLRPC.User user, TLRPC.Chat chat) {
        if (!safe(LINKS)) return false;
        if (chat != null) {
            return ChatObject.isNotInChat(chat) && ChatObject.isPublic(chat);
        }
        if (user != null && user.bot && !user.verified && !user.support) {
            try {
                return MessagesController.getInstance(account).dialogs_dict.get(user.id) == null;
            } catch (Exception ignore) {}
        }
        return false;
    }

    /** Message text in notifications: hidden while Safe Mode says so. */
    public static boolean preview(SharedPreferences preferences, String key) {
        return !safe(PREVIEW) && preferences.getBoolean(key, true);
    }

    /** Sets Telegram's own privacy rules to the private choices. Calls back with how many did not go through. */
    public static void applyPrivateSettings(int account, Utilities.Callback<Integer> done) {
        final TLRPC.InputPrivacyKey[] keys = {
            new TLRPC.TL_inputPrivacyKeyPhoneNumber(), new TLRPC.TL_inputPrivacyKeyPhoneP2P(),
            new TLRPC.TL_inputPrivacyKeyAddedByPhone(), new TLRPC.TL_inputPrivacyKeyStatusTimestamp(),
            new TLRPC.TL_inputPrivacyKeyProfilePhoto(), new TLRPC.TL_inputPrivacyKeyAbout(),
            new TLRPC.TL_inputPrivacyKeyBirthday(), new TLRPC.TL_inputPrivacyKeyForwards(),
            new TLRPC.TL_inputPrivacyKeyPhoneCall(), new TLRPC.TL_inputPrivacyKeyChatInvite()
        };
        final int[] left = {keys.length};
        final int[] failed = {0};
        for (int i = 0; i < keys.length; i++) {
            TL_account.setPrivacy req = new TL_account.setPrivacy();
            req.key = keys[i];
            req.rules.add(i < 2 ? new TLRPC.TL_inputPrivacyValueDisallowAll() : new TLRPC.TL_inputPrivacyValueAllowContacts());
            ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
                if (error != null) failed[0]++;
                if (--left[0] == 0) {
                    ContactsController.getInstance(account).loadPrivacySettings(true);
                    if (done != null) done.run(failed[0]);
                }
            }), ConnectionsManager.RequestFlagFailOnServerErrors);
        }
        // New chats from people who are not contacts go to the Archive, muted, where Telegram allows it.
        ConnectionsManager.getInstance(account).sendRequest(new TL_account.getGlobalPrivacySettings(), (response, error) -> {
            if (response instanceof TLRPC.GlobalPrivacySettings) {
                TLRPC.GlobalPrivacySettings settings = (TLRPC.GlobalPrivacySettings) response;
                settings.archive_and_mute_new_noncontact_peers = true;
                TL_account.setGlobalPrivacySettings set = new TL_account.setGlobalPrivacySettings();
                set.settings = settings;
                ConnectionsManager.getInstance(account).sendRequest(set, (r, e) -> AndroidUtilities.runOnUIThread(() -> ContactsController.getInstance(account).loadGlobalPrivacySetting()));
            }
        });
    }

    /** An incoming message in a private chat from someone who is not a contact. */
    public static boolean strangerMessage(MessageObject message) {
        if (message == null || message.messageOwner == null || !safe(STRANGERS)) return false;
        if (message.isOutOwner()) return false;
        final long did = message.getDialogId();
        if (!DialogObject.isUserDialog(did)) return false;
        return isStranger(message.currentAccount, MessagesController.getInstance(message.currentAccount).getUser(did), false);
    }

    /** A photo or video from a stranger: shown blurred until tapped. */
    public static boolean strangerMedia(MessageObject message) {
        if (message == null || message.messageOwner == null || message.messageOwner.media == null) return false;
        if (!(message.isPhoto() || message.isVideo() || message.isGif())) return false;
        return strangerMessage(message);
    }

    // ---- Sponsor ----

    /** The one person the "I need to talk" button reaches. 0 when none is chosen. */
    public static long sponsor(int account) {
        return prefs().getLong("sponsor" + UserConfig.getInstance(account).getClientUserId(), 0);
    }

    public static void setSponsor(int account, long userId) {
        prefs().edit().putLong("sponsor" + UserConfig.getInstance(account).getClientUserId(), userId).apply();
    }

    /** The small button above the pencil: shown for the sponsor, or for stories when those are not hidden. */
    public static boolean subButtonShown(int account) {
        return sponsor(account) != 0 || !hideStories();
    }

    // ---- PIN ----

    public static boolean hasPin() {
        return prefs().getString("pinHash", null) != null;
    }

    private static String hash(String pin, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, 20000, 256);
        byte[] out = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).getEncoded();
        return Base64.encodeToString(out, Base64.NO_WRAP);
    }

    public static boolean setPin(String pin) {
        try {
            byte[] salt = new byte[16];
            new SecureRandom().nextBytes(salt);
            prefs().edit()
                .putString("pinSalt", Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString("pinHash", hash(pin, salt))
                .putInt("pinFails", 0).putLong("pinLockUntil", 0)
                .commit();
            return true;
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    public static void clearPin() {
        prefs().edit().remove("pinSalt").remove("pinHash").remove("pinFails").remove("pinLockUntil").commit();
    }

    /** Seconds still to wait after too many wrong tries, or 0. */
    public static int pinWaitSeconds() {
        long left = prefs().getLong("pinLockUntil", 0) - System.currentTimeMillis();
        if (left > 10 * 60 * 1000L) left = 10 * 60 * 1000L;
        return left > 0 ? (int) Math.ceil(left / 1000.0) : 0;
    }

    public static boolean checkPin(String pin) {
        if (pinWaitSeconds() > 0) return false;
        try {
            String saltStr = prefs().getString("pinSalt", null);
            String want = prefs().getString("pinHash", null);
            if (saltStr == null || want == null) return true;
            String got = hash(pin, Base64.decode(saltStr, Base64.NO_WRAP));
            if (MessageDigest.isEqual(got.getBytes(), want.getBytes())) {
                prefs().edit().putInt("pinFails", 0).putLong("pinLockUntil", 0).apply();
                return true;
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        int fails = prefs().getInt("pinFails", 0) + 1;
        SharedPreferences.Editor editor = prefs().edit().putInt("pinFails", fails);
        if (fails >= 5) {
            editor.putLong("pinLockUntil", System.currentTimeMillis() + (fails >= 10 ? 10 * 60 * 1000L : 60 * 1000L));
        }
        editor.apply();
        return false;
    }

    // ---- Quick replies ----

    public static boolean quickReplies() {
        return get("quickOn", true);
    }

    public static void setQuickReplies(boolean value) {
        set("quickOn", value);
    }

    private static java.util.ArrayList<String> quickCache;

    public static java.util.ArrayList<String> quickList() {
        if (quickCache == null) {
            java.util.ArrayList<String> list = new java.util.ArrayList<>();
            String raw = prefs().getString("quickList", null);
            if (raw == null) {
                list.add("On my way");
                list.add("Can I call you?");
                list.add("Thank you \uD83D\uDE4F");
                list.add("At a meeting, talk later");
                list.add("Thinking of you");
            } else {
                try {
                    org.json.JSONArray arr = new org.json.JSONArray(raw);
                    for (int i = 0; i < arr.length(); i++) list.add(arr.getString(i));
                } catch (Exception e) {
                    FileLog.e(e);
                }
            }
            quickCache = list;
        }
        return quickCache;
    }

    public static void saveQuickList(java.util.ArrayList<String> list) {
        quickCache = new java.util.ArrayList<>(list);
        prefs().edit().putString("quickList", new org.json.JSONArray(list).toString()).apply();
    }

    // ---- Extra privacy ----

    /** Own phone number shown as dots inside the app. */
    public static boolean hideNumber() {
        return get("hideNumber", false);
    }

    public static void setHideNumber(boolean value) {
        set("hideNumber", value);
    }

    public static String number(String formatted) {
        return hideNumber() ? "\u2022\u2022\u2022 \u2022\u2022\u2022 \u2022\u2022\u2022\u2022" : formatted;
    }

    /** Telegram's passcode lock comes on the moment the app is left. */
    public static boolean lockAtOnce() {
        return get("lockAtOnce", false);
    }

    public static void setLockAtOnce(boolean value) {
        set("lockAtOnce", value);
    }

    /** After a restore: forget what was read before. */
    public static void reload() {
        cache.clear();
        quickCache = null;
    }

    public static SharedPreferences rawPrefs() {
        return prefs();
    }

    /** Kinwave Door: adds a short-lived proof that this page was opened from Kinwave. */
    public static String doorUrl(int account, String url) {
        try {
            String host = BuildConfig.KW_DOOR_HOST, secret = BuildConfig.KW_DOOR_SECRET;
            if (url == null || host.isEmpty() || secret.isEmpty()) return url;
            android.net.Uri u = android.net.Uri.parse(url);
            if (!"https".equals(u.getScheme()) || !host.equalsIgnoreCase(u.getHost())) return url;
            if (u.getQueryParameter("kw") != null) return url;
            long ts = System.currentTimeMillis() / 1000;
            long me = UserConfig.getInstance(account).getClientUserId();
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(secret.getBytes("UTF-8"), "HmacSHA256"));
            StringBuilder hex = new StringBuilder();
            for (byte b : mac.doFinal((ts + ":" + me).getBytes("UTF-8"))) hex.append(String.format("%02x", b));
            String add = "kw=" + ts + "." + hex;
            int hash = url.indexOf('#');
            String head = hash < 0 ? url : url.substring(0, hash), tail = hash < 0 ? "" : url.substring(hash);
            return head + (head.contains("?") ? "&" : "?") + add + tail;
        } catch (Exception e) {
            return url;
        }
    }
}
