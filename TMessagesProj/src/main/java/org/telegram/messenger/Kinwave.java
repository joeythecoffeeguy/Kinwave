package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;

/** Kinwave: the app's own choices, kept on this phone only. */
public class Kinwave {

    private static SharedPreferences prefs;
    private static Boolean hideStories, hidePremium;

    private static SharedPreferences prefs() {
        if (prefs == null) {
            prefs = ApplicationLoader.applicationContext.getSharedPreferences("kinwave", Context.MODE_PRIVATE);
        }
        return prefs;
    }

    /** No story circles above the chats. On unless turned off in Kinwave Settings. */
    public static boolean hideStories() {
        if (hideStories == null) hideStories = prefs().getBoolean("hideStories", true);
        return hideStories;
    }

    public static void setHideStories(boolean value) {
        hideStories = value;
        prefs().edit().putBoolean("hideStories", value).apply();
    }

    /** No Premium upgrade offers. On unless turned off in Kinwave Settings. */
    public static boolean hidePremium() {
        if (hidePremium == null) hidePremium = prefs().getBoolean("hidePremium", true);
        return hidePremium;
    }

    public static void setHidePremium(boolean value) {
        hidePremium = value;
        prefs().edit().putBoolean("hidePremium", value).apply();
    }
}
