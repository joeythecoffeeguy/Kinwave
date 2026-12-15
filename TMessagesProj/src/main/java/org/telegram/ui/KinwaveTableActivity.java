package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.KinwaveTable;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;

/** Round Table: whose turn it is and the time left, while a meeting runs. */
public class KinwaveTableActivity extends BaseFragment implements org.telegram.messenger.NotificationCenter.NotificationCenterDelegate {
    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        rebuild();
    }

    private final String argCode;
    private final String argTitle;
    private final long argDialog;

    private LinearLayout box;
    private Ring ring;
    private boolean formShown;
    private boolean leadForm;
    private int chosenLimit = 120;
    private boolean starting;
    private boolean posted;

    private final Runnable onChange = this::rebuild;
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (ring != null) ring.invalidate();
            AndroidUtilities.runOnUIThread(this, 500);
        }
    };

    /** code: a table to join, or null. title and dialog: the group a new table is for, or null and 0. */
    public KinwaveTableActivity(String code, String title, long dialog) {
        argCode = code;
        argTitle = title;
        argDialog = dialog;
        leadForm = code == null && title != null;
    }

    private int color(int key) {
        return Theme.getColor(key, getResourceProvider());
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle("Round Table");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) finishFragment();
            }
        });
        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(color(Theme.key_windowBackgroundWhite));
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(12), dp(16), dp(32));
        scroll.addView(box, new ScrollView.LayoutParams(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        root.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        fragmentView = root;
        rebuild();
        return root;
    }

    @Override
    public void onResume() {
        super.onResume();
        KinwaveTable.addListener(onChange);
        getNotificationCenter().addObserver(this, org.telegram.messenger.NotificationCenter.groupCallUpdated);
        getNotificationCenter().addObserver(this, org.telegram.messenger.NotificationCenter.chatInfoDidLoad);
        KinwaveTable.resume();
        AndroidUtilities.cancelRunOnUIThread(tick);
        AndroidUtilities.runOnUIThread(tick, 500);
        rebuild();
    }

    @Override
    public void onPause() {
        super.onPause();
        KinwaveTable.removeListener(onChange);
        getNotificationCenter().removeObserver(this, org.telegram.messenger.NotificationCenter.groupCallUpdated);
        getNotificationCenter().removeObserver(this, org.telegram.messenger.NotificationCenter.chatInfoDidLoad);
        AndroidUtilities.cancelRunOnUIThread(tick);
    }

    // ---- small view helpers ----

    private TextView text(CharSequence s, int sp, int colorKey, boolean bold) {
        TextView v = new TextView(getContext());
        v.setText(s);
        v.setTextSize(TypedValue.COMPLEX_UNIT_DIP, sp);
        v.setTextColor(color(colorKey));
        if (bold) v.setTypeface(AndroidUtilities.bold());
        v.setLineSpacing(dp(2), 1f);
        return v;
    }

    private TextView caption(String s) {
        TextView v = text(s, 12, Theme.key_windowBackgroundWhiteGrayText, true);
        v.setLetterSpacing(0.08f);
        v.setPadding(dp(2), dp(18), 0, dp(6));
        return v;
    }

    private TextView button(String s, boolean filled, View.OnClickListener click) {
        TextView v = new TextView(getContext());
        v.setText(s);
        v.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        v.setTypeface(AndroidUtilities.bold());
        v.setGravity(Gravity.CENTER);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setPadding(dp(16), 0, dp(16), 0);
        int blue = color(Theme.key_featuredStickers_addButton);
        if (filled) {
            v.setTextColor(color(Theme.key_featuredStickers_buttonText));
            v.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(24), blue, Theme.multAlpha(blue, 0.8f)));
        } else {
            v.setTextColor(blue);
            v.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(24), Theme.multAlpha(blue, 0.12f), Theme.multAlpha(blue, 0.22f)));
        }
        v.setOnClickListener(click);
        return v;
    }

    private void addButton(String s, boolean filled, View.OnClickListener click) {
        box.addView(button(s, filled, click), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 0, 10, 0, 0));
    }

    private EditTextBoldCursor field(String hint, String value, int max, boolean digits) {
        EditTextBoldCursor e = new EditTextBoldCursor(getContext());
        e.setTextSize(TypedValue.COMPLEX_UNIT_DIP, digits ? 24 : 17);
        e.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText));
        e.setHintColor(color(Theme.key_windowBackgroundWhiteHintText));
        e.setCursorColor(color(Theme.key_windowBackgroundWhiteBlackText));
        e.setLineColors(color(Theme.key_windowBackgroundWhiteInputField), color(Theme.key_windowBackgroundWhiteInputFieldActivated), color(Theme.key_text_RedBold));
        e.setHintText(hint);
        e.setSingleLine(true);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});
        e.setInputType(digits ? InputType.TYPE_CLASS_NUMBER : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        if (digits) e.setLetterSpacing(0.3f);
        e.setPadding(0, dp(8), 0, dp(8));
        if (value != null) {
            e.setText(value);
            e.setSelection(e.length());
        }
        return e;
    }

    private void toast(String s) {
        BulletinFactory.of(this).createErrorBulletin(s).show();
    }

    private void confirm(String title, String message, String yes, Runnable run) {
        if (getContext() == null) return;
        showDialog(new AlertDialog.Builder(getContext(), getResourceProvider())
            .setTitle(title).setMessage(message)
            .setPositiveButton(yes, (d, w) -> run.run())
            .setNegativeButton(LocaleController.getString(R.string.Cancel), null).create());
    }

    private void askText(String title, String hint, String value, int max, org.telegram.messenger.Utilities.Callback<String> done) {
        if (getContext() == null) return;
        final EditTextBoldCursor e = field(hint, value, max, false);
        e.setTextColor(color(Theme.key_dialogTextBlack));
        FrameLayout frame = new FrameLayout(getContext());
        frame.addView(e, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 24, 8, 24, 0));
        AlertDialog dialog = new AlertDialog.Builder(getContext(), getResourceProvider())
            .setTitle(title).setView(frame)
            .setPositiveButton(LocaleController.getString(R.string.OK), (d, w) -> done.run(e.getText().toString().trim()))
            .setNegativeButton(LocaleController.getString(R.string.Cancel), null).create();
        dialog.setOnShowListener(d -> {
            e.requestFocus();
            AndroidUtilities.showKeyboard(e);
        });
        showDialog(dialog);
    }

    private void share() {
        KinwaveTable.State s = KinwaveTable.state();
        if (s == null || getParentActivity() == null) return;
        try {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("text/plain");
            intent.putExtra(Intent.EXTRA_TEXT, KinwaveTable.invitation(s.title, s.code));
            getParentActivity().startActivity(Intent.createChooser(intent, "Share invitation"));
        } catch (Exception ignore) {}
    }

    // ---- screens ----

    private void rebuild() {
        if (box == null || getContext() == null) return;
        int status = KinwaveTable.status();
        boolean wantForm = !KinwaveTable.inTable() && status == KinwaveTable.IDLE;
        if (wantForm && formShown) return; // keep what is being typed
        box.removeAllViews();
        ring = null;
        formShown = false;
        if (wantForm) {
            formShown = true;
            buildForm();
            return;
        }
        if (!KinwaveTable.inTable()) {
            buildNotice(status);
            return;
        }
        KinwaveTable.State s = KinwaveTable.state();
        if (s == null) {
            TextView t = text(status == KinwaveTable.OFFLINE ? "Reconnecting…" : "Connecting to the table…", 17, Theme.key_windowBackgroundWhiteBlackText, true);
            t.setGravity(Gravity.CENTER);
            box.addView(t, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 80, 0, 0));
            addButton("Leave", false, v -> KinwaveTable.leave());
            return;
        }
        postInvitation(s);
        buildTable(s, status == KinwaveTable.OFFLINE);
    }

    /** A table started from a group: the invitation is posted there once the table is live. */
    private void postInvitation(KinwaveTable.State s) {
        if (posted || !KinwaveTable.leading() || argDialog == 0 || argTitle == null || !starting) return;
        posted = true;
        starting = false;
        try {
            SendMessagesHelper.getInstance(currentAccount).sendMessage(SendMessagesHelper.SendMessageParams.of(KinwaveTable.invitation(s.title, s.code), argDialog, null, null, null, true, null, null, null, true, 0, 0, null, false));
        } catch (Exception e) {
            org.telegram.messenger.FileLog.e(e);
        }
    }

    private void buildNotice(int status) {
        String title, body;
        if (status == KinwaveTable.ENDED) {
            title = "The table has ended";
            body = "It is gone, and nothing from it was kept.";
        } else if (status == KinwaveTable.LOCKED) {
            title = "The table is locked";
            body = "The leader is not letting new people in right now.";
        } else if (status == KinwaveTable.FULL) {
            title = "The table is full";
            body = "There is no free seat right now.";
        } else {
            title = "No table with that code";
            body = "It may have ended. Check the four digits and try again.";
        }
        TextView t = text(title, 21, Theme.key_windowBackgroundWhiteBlackText, true);
        t.setGravity(Gravity.CENTER);
        box.addView(t, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 80, 0, 8));
        TextView b = text(body, 15, Theme.key_windowBackgroundWhiteGrayText, false);
        b.setGravity(Gravity.CENTER);
        box.addView(b);
        addButton(LocaleController.getString(R.string.OK), true, v -> KinwaveTable.clearNotice());
    }

    private void buildForm() {
        if (!leadForm) {
            box.addView(text("Take a seat", 21, Theme.key_windowBackgroundWhiteBlackText, true));
            box.addView(text("Enter the four-digit code, or tap the invitation in your group.", 14, Theme.key_windowBackgroundWhiteGrayText, false), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 10));
            final EditTextBoldCursor code = field("Code", argCode, 4, true);
            box.addView(code, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            final EditTextBoldCursor name = field("Your first name", KinwaveTable.savedName(), 24, false);
            box.addView(name, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 0));
            box.addView(text("Use any first name you like. It is the only thing the table knows about you.", 13, Theme.key_windowBackgroundWhiteGrayText, false), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 6));
            addButton("Take a seat", true, v -> {
                String c = code.getText().toString().trim();
                String n = name.getText().toString().trim();
                if (c.length() != 4) {
                    toast("The code has four digits.");
                    return;
                }
                if (n.isEmpty()) {
                    toast("Type a first name so the leader knows who is up.");
                    return;
                }
                AndroidUtilities.hideKeyboard(code);
                KinwaveTable.join(c, n, argDialog);
            });
            addButton("Lead a table instead", false, v -> {
                leadForm = true;
                formShown = false;
                rebuild();
            });
        } else {
            box.addView(text("Lead a table", 21, Theme.key_windowBackgroundWhiteBlackText, true));
            box.addView(text("Start a table, share the invitation, keep the order of turns.", 14, Theme.key_windowBackgroundWhiteGrayText, false), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 10));
            final EditTextBoldCursor title = field("Meeting name", argTitle, 40, false);
            box.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            box.addView(caption("TIME FOR EACH PERSON"));
            final LinearLayout chips = new LinearLayout(getContext());
            box.addView(chips);
            fillChips(chips, chosenLimit, secs -> {
                chosenLimit = secs;
                fillChips(chips, chosenLimit, null);
            });
            if (argDialog != 0) {
                box.addView(text("Kinwave will post the invitation in this group when the table opens.", 13, Theme.key_windowBackgroundWhiteGrayText, false), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 12, 0, 0));
            }
            addButton("Start", true, v -> {
                if (starting) return;
                String t = title.getText().toString().trim();
                if (t.isEmpty()) t = "Meeting";
                starting = true;
                AndroidUtilities.hideKeyboard(title);
                KinwaveTable.start(t, chosenLimit, argDialog, code -> {
                    if (code == null) {
                        starting = false;
                        if (getContext() != null) toast("The table could not be started. Check your connection and try again.");
                    }
                });
            });
            addButton("I have a code instead", false, v -> {
                leadForm = false;
                formShown = false;
                rebuild();
            });
        }
        box.addView(text("First names only, and only while the meeting runs. Nothing is recorded, no Telegram name or number is sent, and the table disappears when the leader ends it. Tables run on anchorwave.app, the same ones the Anchorwave apps use.", 13, Theme.key_windowBackgroundWhiteGrayText, false), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 22, 0, 0));
    }

    private interface Pick {
        void run(int secs);
    }

    private void fillChips(LinearLayout chips, int selected, Pick pick) {
        final Pick keep = pick != null ? pick : (Pick) chips.getTag();
        chips.setTag(keep);
        chips.removeAllViews();
        int blue = color(Theme.key_featuredStickers_addButton);
        for (int secs : KinwaveTable.LIMITS) {
            TextView c = new TextView(getContext());
            c.setText(KinwaveTable.clock(secs));
            c.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            c.setTypeface(AndroidUtilities.bold());
            c.setGravity(Gravity.CENTER);
            c.setPadding(dp(14), 0, dp(14), 0);
            boolean on = secs == selected;
            c.setTextColor(on ? color(Theme.key_featuredStickers_buttonText) : blue);
            c.setBackground(Theme.createRoundRectDrawable(dp(17), on ? blue : Theme.multAlpha(blue, 0.12f)));
            c.setOnClickListener(v -> {
                if (keep != null) keep.run(secs);
            });
            chips.addView(c, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 34, 0, 0, 8, 0));
        }
    }

    private void buildTable(KinwaveTable.State s, boolean offline) {
        final Context context = getContext();
        final boolean mod = KinwaveTable.leading();
        final boolean myTurn = KinwaveTable.myTurn();
        final int blue = color(Theme.key_featuredStickers_addButton);
        final int onBlue = color(Theme.key_featuredStickers_buttonText);

        TextView head = text(s.title, 19, Theme.key_windowBackgroundWhiteBlackText, true);
        box.addView(head);
        box.addView(text("Table " + s.code + (mod ? " · Leading" : "") + " · " + s.here + " here" + (s.locked ? " · Locked" : ""), 13, Theme.key_windowBackgroundWhiteGrayText, false), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 10));
        if (offline) {
            box.addView(text("Reconnecting… the buttons will work again when you are back online.", 13, Theme.key_text_RedBold, false), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));
        }

        if (s.question != null && !s.question.isEmpty()) {
            LinearLayout q = new LinearLayout(context);
            q.setOrientation(LinearLayout.VERTICAL);
            q.setPadding(dp(14), dp(10), dp(14), dp(12));
            q.setBackground(Theme.createRoundRectDrawable(dp(16), color(Theme.key_windowBackgroundGray)));
            TextView k = text(s.questionOf > 1 ? "QUESTION " + s.questionN + " OF " + s.questionOf : "QUESTION", 11, Theme.key_windowBackgroundWhiteGrayText, true);
            k.setLetterSpacing(0.1f);
            q.addView(k);
            q.addView(text(s.question, 16, Theme.key_windowBackgroundWhiteBlackText, false));
            box.addView(q, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));
        }

        // The clock card
        LinearLayout hero = new LinearLayout(context);
        hero.setOrientation(LinearLayout.HORIZONTAL);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        hero.setPadding(dp(16), dp(16), dp(16), dp(16));
        hero.setBackground(Theme.createRoundRectDrawable(dp(22), blue));
        ring = new Ring(context, onBlue);
        hero.addView(ring, LayoutHelper.createLinear(116, 116));
        LinearLayout side = new LinearLayout(context);
        side.setOrientation(LinearLayout.VERTICAL);
        hero.addView(side, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 16, 0, 0, 0));
        TextView k = new TextView(context);
        k.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
        k.setLetterSpacing(0.1f);
        k.setTextColor(Theme.multAlpha(onBlue, 0.85f));
        TextView who = new TextView(context);
        who.setTextColor(onBlue);
        who.setMaxLines(2);
        who.setEllipsize(TextUtils.TruncateAt.END);
        if (s.current != null) {
            k.setText(myTurn ? "YOU’RE UP" : "NOW SHARING");
            who.setText(myTurn ? "Your turn" : s.current.name);
            who.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 25);
        } else {
            k.setText(s.started ? "BETWEEN TURNS" : "NOT STARTED");
            who.setText(s.started ? "Waiting for the next person" : (mod ? "Start when everyone is seated" : "Waiting for the leader to start"));
            who.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        }
        side.addView(k);
        side.addView(who, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        TextView each = new TextView(context);
        each.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        each.setTextColor(Theme.multAlpha(onBlue, 0.85f));
        each.setText(KinwaveTable.clock(s.limit) + " each");
        side.addView(each, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));
        box.addView(hero, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        addSound();

        if (myTurn) {
            addButton("I’m finished", true, v -> KinwaveTable.done());
        }
        if (!mod && !myTurn) {
            final boolean passing = KinwaveTable.passing();
            final int place = KinwaveTable.place();
            LinearLayout card = new LinearLayout(context);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(16), dp(12), dp(12), dp(12));
            card.setBackground(Theme.createRoundRectDrawable(dp(20), Theme.multAlpha(blue, 0.12f)));
            LinearLayout col = new LinearLayout(context);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(text("Your place", 12, Theme.key_windowBackgroundWhiteGrayText, false));
            col.addView(text(passing ? "Passing for now" : place > 0 ? "You’re " + KinwaveTable.ordinal(place) + " in line" : "Not in line", 17, Theme.key_windowBackgroundWhiteBlackText, true));
            card.addView(col, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
            card.addView(button(passing ? "Back in line" : "Pass", true, v -> KinwaveTable.pass(!passing)), LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 40));
            box.addView(card, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 0));
        }
        if (mod) {
            final KinwaveTable.Person next = KinwaveTable.nextUp();
            LinearLayout row = new LinearLayout(context);
            String label = s.current != null ? (next != null ? "Next: " + next.name : "Finish this turn") : (next != null ? "Start with " + next.name : "No one waiting");
            TextView go = button(label, true, v -> KinwaveTable.next());
            go.setEnabled(s.current != null || next != null);
            go.setAlpha(go.isEnabled() ? 1f : 0.5f);
            row.addView(go, LayoutHelper.createLinear(0, 48, 1f));
            if (s.current != null) {
                row.addView(button("+30 s", false, v -> KinwaveTable.extend(30)), LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 48, 0, 8, 0, 0, 0));
            }
            box.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 0));
        }

        box.addView(caption(mod ? "ORDER" : "WAITING"));
        if (s.queue.isEmpty()) {
            box.addView(text(s.started ? "Everyone waiting has had a turn." : (mod ? "Nobody has taken a seat yet. Share the invitation below, or add people by name." : "Nobody else is waiting yet."), 14, Theme.key_windowBackgroundWhiteGrayText, false));
        }
        boolean nextMarked = false;
        for (int i = 0; i < s.queue.size(); i++) {
            final KinwaveTable.Person p = s.queue.get(i);
            final int index = i;
            final boolean mine = s.you != null && s.you.equals(p.pid);
            LinearLayout row = new LinearLayout(context);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(8), dp(7), dp(8), dp(7));
            if (mine) row.setBackground(Theme.createRoundRectDrawable(dp(14), Theme.multAlpha(blue, 0.12f)));
            TextView av = new TextView(context);
            av.setText(p.name.isEmpty() ? "?" : p.name.substring(0, 1).toUpperCase());
            av.setGravity(Gravity.CENTER);
            av.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            av.setTypeface(AndroidUtilities.bold());
            av.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText));
            av.setBackground(Theme.createCircleDrawable(dp(36), color(Theme.key_windowBackgroundGray)));
            row.addView(av, LayoutHelper.createLinear(36, 36));
            LinearLayout col = new LinearLayout(context);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(text(p.name + (mine ? " (you)" : ""), 16, Theme.key_windowBackgroundWhiteBlackText, mine));
            StringBuilder sub = new StringBuilder();
            if (!p.passing && !nextMarked) {
                nextMarked = true;
                sub.append("Next");
            }
            if (p.passing) sub.append(sub.length() > 0 ? " · " : "").append("Passing");
            if (p.late) sub.append(sub.length() > 0 ? " · " : "").append("Joined late");
            if (sub.length() > 0) col.addView(text(sub, 12, Theme.key_windowBackgroundWhiteGrayText, false));
            row.addView(col, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 12, 0, 0, 0));
            if (mod) {
                TextView dots = text("⋮", 20, Theme.key_windowBackgroundWhiteGrayText, false);
                dots.setPadding(dp(8), 0, dp(4), 0);
                row.addView(dots);
                row.setOnClickListener(v -> personMenu(p, index, s.queue.size()));
            }
            box.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 2));
        }

        if (mod) {
            box.addView(caption("TIME FOR EACH PERSON"));
            LinearLayout chips = new LinearLayout(context);
            box.addView(chips);
            fillChips(chips, s.limit, KinwaveTable::limit);
            box.addView(caption("TABLE"));
            addButton(s.locked ? "Unlock the table" : "Lock the table (no one new can join)", false, v -> KinwaveTable.lock(!s.locked));
            addButton(s.question != null && !s.question.isEmpty() ? "Change the question shown to everyone" : "Show a question to everyone", false, v ->
                askText("Question shown to everyone", "Leave empty to remove it", s.question, 300, KinwaveTable::question));
            addButton("Add someone by name", false, v -> askText("Add someone by name", "First name", null, 24, n -> {
                if (!n.isEmpty()) KinwaveTable.add(n);
            }));
            addButton("Share the invitation", false, v -> share());
            TextView end = button("End the table", false, v -> confirm("End the table?", "It is deleted for everyone.", "End", KinwaveTable::end));
            end.setTextColor(color(Theme.key_text_RedBold));
            end.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(24), Theme.multAlpha(color(Theme.key_text_RedBold), 0.1f), Theme.multAlpha(color(Theme.key_text_RedBold), 0.2f)));
            box.addView(end, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 0, 18, 0, 0));
        } else {
            box.addView(text("First names only. Nothing is recorded. The table disappears when the leader ends it.", 13, Theme.key_windowBackgroundWhiteGrayText, false), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 16, 0, 0));
            addButton("Share the invitation", false, v -> share());
            addButton("Leave the table", false, v -> confirm("Leave the table?", "You can take a seat again with the code.", "Leave", KinwaveTable::leave));
        }
    }

    /** Sound: the table carries none. In a group it comes from Telegram's own voice chat. */
    private void addSound() {
        final long did = KinwaveTable.dialogId();
        final org.telegram.tgnet.TLRPC.Chat chat = did < 0 ? getMessagesController().getChat(-did) : null;
        if (chat == null) {
            box.addView(text("The table carries no sound. Talk on your meeting’s phone line, Zoom, or a group voice chat.", 13, Theme.key_windowBackgroundWhiteGrayText, false), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 0));
            return;
        }
        final org.telegram.messenger.ChatObject.Call call = getMessagesController().getGroupCall(chat.id, true);
        final boolean running = call != null || chat.call_active && chat.call_not_empty;
        final org.telegram.messenger.voip.VoIPService service = org.telegram.messenger.voip.VoIPService.getSharedInstance();
        final boolean inIt = service != null && service.getChat() != null && service.getChat().id == chat.id;
        if (inIt) {
            box.addView(text("🔊 You are in this group’s voice chat.", 13, Theme.key_windowBackgroundWhiteGrayText, false), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 0));
        } else if (running) {
            addButton("🔊 Join voice chat", true, v -> {
                if (getParentActivity() == null) return;
                org.telegram.ui.Components.voip.VoIPHelper.startCall(chat, null, null, false, getParentActivity(), this, getAccountInstance());
            });
        } else if (org.telegram.messenger.ChatObject.canManageCalls(chat)) {
            addButton("🔊 Start voice chat", true, v -> {
                if (getParentActivity() == null) return;
                org.telegram.ui.Components.voip.VoIPHelper.showGroupCallAlert(this, chat, null, false, getAccountInstance());
            });
        } else {
            box.addView(text("The table carries no sound. Ask a group admin to start the voice chat, then the Join button appears here.", 13, Theme.key_windowBackgroundWhiteGrayText, false), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 0));
        }
    }

    private void personMenu(KinwaveTable.Person p, int index, int count) {
        if (getContext() == null) return;
        final java.util.ArrayList<CharSequence> items = new java.util.ArrayList<>();
        final java.util.ArrayList<Runnable> runs = new java.util.ArrayList<>();
        if (index > 0) {
            items.add("Move to top");
            runs.add(() -> KinwaveTable.move(p.pid, 0));
        }
        if (index < count - 1) {
            items.add("Move down");
            runs.add(() -> KinwaveTable.move(p.pid, index + 1));
            items.add("Send to the end");
            runs.add(() -> KinwaveTable.skip(p.pid));
        }
        items.add("Remove from the table");
        runs.add(() -> KinwaveTable.remove(p.pid));
        showDialog(new AlertDialog.Builder(getContext(), getResourceProvider())
            .setTitle(p.name)
            .setItems(items.toArray(new CharSequence[0]), (d, which) -> runs.get(which).run())
            .setNegativeButton(LocaleController.getString(R.string.Cancel), null).create());
    }

    /** The ring clock. Redrawn twice a second. */
    private static class Ring extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();

        Ring(Context context, int color) {
            super(context);
            track.setStyle(Paint.Style.STROKE);
            track.setStrokeWidth(dp(7));
            track.setColor(Theme.multAlpha(color, 0.25f));
            arc.setStyle(Paint.Style.STROKE);
            arc.setStrokeWidth(dp(7));
            arc.setStrokeCap(Paint.Cap.ROUND);
            arc.setColor(color);
            label.setColor(color);
            label.setTextSize(dp(27));
            label.setTextAlign(Paint.Align.CENTER);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float pad = dp(6);
            oval.set(pad, pad, getWidth() - pad, getHeight() - pad);
            canvas.drawOval(oval, track);
            KinwaveTable.State s = KinwaveTable.state();
            String text;
            if (s != null && s.current != null) {
                canvas.drawArc(oval, -90, 360f * (1f - KinwaveTable.turnProgress()), false, arc);
                text = KinwaveTable.clock(KinwaveTable.secondsLeft());
            } else {
                text = KinwaveTable.clock(s != null ? s.limit : 0);
            }
            canvas.drawText(text, getWidth() / 2f, getHeight() / 2f - (label.descent() + label.ascent()) / 2f, label);
        }
    }
}
