package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;

/**
 * Kinwave: "Help me say this". Ready-made caring words for hard moments, and a calmer version of what I wrote.
 * Everything here happens on the phone. Nothing I type is sent anywhere until I press send myself.
 */
public class KinwaveSayAlert {

    public interface OnText {
        void run(CharSequence text);
    }

    private static final String[][] PHRASES = {
        {"I need to talk",
            "Hey, are you free to talk? I'm having a hard time right now.",
            "I'm struggling today and I don't want to be alone with it. Can I call you?",
            "I'm not in danger, but I'm shaky. Could you check in on me later?",
            "I had a strong urge today. I haven't acted on it. I just needed to tell someone."},
        {"Checking in on someone",
            "Thinking of you today. How are you really doing?",
            "No need to answer right away. I just wanted you to know I'm here.",
            "I noticed you've been quiet. No pressure, I'm glad to listen whenever you want.",
            "How did today go? I'm rooting for you."},
        {"Thank you",
            "Thank you for picking up yesterday. It helped more than you know.",
            "I'm grateful for you and for your honesty with me.",
            "Thank you for sharing that. It took courage and it helped me.",
            "Thanks for your patience with me. I don't take it for granted."},
        {"Saying sorry",
            "I'm sorry for how I spoke to you. You didn't deserve that.",
            "I was wrong, and I want to make it right. Can we talk when you're ready?",
            "I've been thinking about what I did. I'm sorry. I'm working on it."},
        {"Setting a boundary",
            "I care about you, and I can't talk about this right now. Can we pick it up tomorrow?",
            "I need to step away from this conversation to stay well. I'll come back to it.",
            "I'm not able to help with that, but I hope you find what you need.",
            "Please don't send me things like that. It's not good for my recovery."},
        {"Encouragement",
            "One day at a time. You're doing better than you think.",
            "Whatever happened today, you reached out. That counts.",
            "Progress, not perfection. I'm proud of you.",
            "You're not alone in this. Keep coming back."},
        {"Meetings and calls",
            "Are you going to the meeting tonight? I could use the company.",
            "Can we set a regular time to check in each week?",
            "I can't make it today. I'm okay, and I'll be there next time.",
            "Would you be willing to be my accountability partner for this week?"},
    };

    private static final String KEEP_CAPS = " SLAA ACA ACOA CODA HALT USA SAA CMA ";

    /** A calmer version of a message: no shouting, no walls of !!!, and a few blaming words softened. All on the phone. */
    public static String calmer(String text) {
        if (text == null) return "";
        String s = text.trim();
        s = s.replaceAll("!{2,}", "!").replaceAll("\\?{2,}", "?").replaceAll("(\\?!|!\\?)+", "?");
        s = s.replaceAll("\\.{4,}", "...");
        // Shouted words (3+ capital letters, fellowship names kept) go back to normal.
        final StringBuilder out = new StringBuilder();
        for (String word : s.split("(?<=\\s)|(?=\\s)")) {
            final String letters = word.replaceAll("[^\\p{L}]", "");
            if (letters.length() >= 3 && !KEEP_CAPS.contains(" " + letters + " ") && letters.equals(letters.toUpperCase()) && !letters.equals(letters.toLowerCase())) {
                out.append(word.toLowerCase());
            } else {
                out.append(word);
            }
        }
        s = out.toString();
        final String[][] swaps = {
            {"(?i)\\byou always\\b", "you often"},
            {"(?i)\\byou never\\b", "you rarely"},
            {"(?i)\\byou made me\\b", "I felt"},
            {"(?i)\\byou need to\\b", "I'd like you to"},
            {"(?i)\\byou have to\\b", "I'd like you to"},
            {"(?i)\\byou should\\b", "it would help me if you could"},
            {"(?i)\\bwhat is wrong with you\\b", "I don't understand what happened"},
            {"(?i)\\bwhat's wrong with you\\b", "I don't understand what happened"},
            {"(?i)\\bshut up\\b", "please stop"},
            {"(?i)\\bI hate\\b", "I really struggle with"},
        };
        for (String[] swap : swaps) s = s.replaceAll(swap[0], swap[1]);
        if (!s.isEmpty()) {
            s = Character.toUpperCase(s.charAt(0)) + s.substring(1);
            // Capital after a full stop that the lowercase pass may have flattened.
            final StringBuilder fixed = new StringBuilder(s);
            for (int i = 2; i < fixed.length(); i++) {
                final char before = fixed.charAt(i - 2);
                if ((before == '.' || before == '!' || before == '?') && fixed.charAt(i - 1) == ' ') {
                    fixed.setCharAt(i, Character.toUpperCase(fixed.charAt(i)));
                }
            }
            s = fixed.toString().replaceAll("(?<![\\p{L}'])i(?![\\p{L}])", "I");
        }
        return s;
    }

    public static void show(Context context, CharSequence draft, Theme.ResourcesProvider resourcesProvider, OnText onText) {
        final String current = draft == null ? "" : draft.toString().trim();
        final BottomSheet.Builder builder = new BottomSheet.Builder(context, false, resourcesProvider);
        final Runnable dismiss = builder.getDismissRunnable();
        final int accent = Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider);
        final int black = Theme.getColor(Theme.key_dialogTextBlack, resourcesProvider);
        final int gray = Theme.getColor(Theme.key_dialogTextGray2, resourcesProvider);

        final ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        final LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(6), 0, dp(16));
        scroll.addView(box, new ScrollView.LayoutParams(ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));

        final TextView title = new TextView(context);
        title.setText("Help me say this");
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(black);
        box.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 22, 12, 22, 0));

        final TextView info = new TextView(context);
        info.setText("Works on your phone only. Nothing is sent until you press send.");
        info.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        info.setTextColor(gray);
        box.addView(info, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 22, 4, 22, 6));

        if (!current.isEmpty()) {
            final String calm = calmer(current);
            if (!calm.equals(current)) {
                box.addView(header(context, "A calmer version of your message", accent), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 22, 14, 22, 4));
                box.addView(phrase(context, calm, black, accent, true, () -> {
                    onText.run(calm);
                    dismiss.run();
                }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 14, 4, 14, 0));
            }
        }

        for (String[] group : PHRASES) {
            box.addView(header(context, group[0], accent), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 22, 16, 22, 4));
            for (int i = 1; i < group.length; i++) {
                final String text = group[i];
                box.addView(phrase(context, text, black, accent, false, () -> {
                    onText.run(current.isEmpty() ? text : current + " " + text);
                    dismiss.run();
                }), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 14, 4, 14, 0));
            }
        }

        builder.setCustomView(scroll);
        builder.setApplyBottomPadding(false);
        builder.create().show();
    }

    private static TextView header(Context context, String text, int color) {
        final TextView t = new TextView(context);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        t.setTypeface(AndroidUtilities.bold());
        t.setTextColor(color);
        return t;
    }

    private static TextView phrase(Context context, String text, int textColor, int accent, boolean strong, Runnable onClick) {
        final TextView t = new TextView(context);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        t.setTextColor(textColor);
        t.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        t.setPadding(dp(14), dp(10), dp(14), dp(10));
        t.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(12), Theme.multAlpha(accent, strong ? 0.16f : 0.07f), Theme.multAlpha(accent, 0.25f)));
        t.setOnClickListener(v -> onClick.run());
        return t;
    }
}
