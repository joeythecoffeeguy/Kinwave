package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.KinwavePodcasts;
import org.telegram.messenger.KinwaveTalks;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Adapters.FiltersView;
import org.telegram.ui.Cells.KinwaveTalkCell;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.KinwaveMiniPlayer;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Kinwave: the Listen tab. Recovery talks the Anchorwave way, plus the voice messages and recordings from my chats. */
public class KinwaveListenActivity extends BaseFragment implements MainTabsActivity.TabFragmentDelegate, FilteredSearchView.UiCallback {

    private static final int PAGE_VOICE = 0, PAGE_RECORDINGS = 1, PAGE_SAVED = 2;

    private FrameLayout contentView;
    private LinearLayout header;
    private FilteredSearchView listView;
    private final TextView[] chips = new TextView[3];
    private final TextView[] topChips = new TextView[3];
    private ScrollView podsScroll;
    private LinearLayout podsBox;
    private LinearLayout latestBox;
    private int podsBuild;
    private LinearLayout chatsRow;
    private ScrollView talksScroll;
    private LinearLayout talksBox;
    private KinwaveMiniPlayer miniPlayer;
    private final ArrayList<KinwaveTalkCell> talkCells = new ArrayList<>();
    private static final int TOP_TALKS = 0, TOP_PODS = 1, TOP_CHATS = 2;
    private int top = TOP_TALKS;
    private boolean talksAsked;
    private int page = PAGE_VOICE;
    private int insetTop, insetBottom;
    private boolean loaded;

    @Override
    public View createView(Context context) {
        setHasOwnBackground(true);
        if (actionBar != null) actionBar.setAddToContainer(false); // this page draws its own title and buttons
        contentView = new FrameLayout(context);
        contentView.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));

        listView = new FilteredSearchView(this);
        listView.setUiCallback(this);
        contentView.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        talksScroll = new ScrollView(context);
        talksScroll.setClipToPadding(false);
        talksScroll.setVerticalScrollBarEnabled(false);
        talksBox = new LinearLayout(context);
        talksBox.setOrientation(LinearLayout.VERTICAL);
        talksScroll.addView(talksBox, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        contentView.addView(talksScroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        podsScroll = new ScrollView(context);
        podsScroll.setClipToPadding(false);
        podsScroll.setVerticalScrollBarEnabled(false);
        podsBox = new LinearLayout(context);
        podsBox.setOrientation(LinearLayout.VERTICAL);
        podsScroll.addView(podsBox, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        contentView.addView(podsScroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        header = new LinearLayout(context);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));

        TextView title = new TextView(context);
        title.setText(getString(R.string.KinwaveListen));
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        title.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 52, 20, 0, 20, 0));

        LinearLayout topRow = new LinearLayout(context);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        final String[] topNames = {"Talks", "Podcasts", "My chats"};
        for (int i = 0; i < topChips.length; i++) {
            final int index = i;
            TextView chip = topChips[i] = new TextView(context);
            chip.setText(topNames[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            chip.setTypeface(AndroidUtilities.bold());
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(18), 0, dp(18), 0);
            chip.setOnClickListener(v -> selectTop(index));
            topRow.addView(chip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 34, 0, 0, 8, 0));
        }
        header.addView(topRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 34, 16, 2, 16, 10));

        LinearLayout row = chatsRow = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        final int[] names = {R.string.KinwaveListenVoice, R.string.KinwaveListenRecordings, R.string.KinwaveListenSaved};
        for (int i = 0; i < chips.length; i++) {
            final int index = i;
            TextView chip = chips[i] = new TextView(context);
            chip.setText(getString(names[i]));
            chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            chip.setTypeface(AndroidUtilities.bold());
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(16), 0, dp(16), 0);
            chip.setOnClickListener(v -> selectPage(index));
            row.addView(chip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 30, 0, 0, 8, 0));
        }
        header.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 30, 16, 0, 16, 10));
        contentView.addView(header, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP));

        miniPlayer = new KinwaveMiniPlayer(context, this);
        miniPlayer.setOnChange(() -> {
            for (KinwaveTalkCell cell : talkCells) cell.updatePlaying();
            applyInsets();
        });
        contentView.addView(miniPlayer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 54, Gravity.BOTTOM, 10, 0, 10, 0));

        insetTop = AndroidUtilities.statusBarHeight;
        ViewCompat.setOnApplyWindowInsetsListener(contentView, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            insetTop = bars.top;
            insetBottom = bars.bottom;
            applyInsets();
            return insets;
        });

        updateChips();
        applyInsets();
        fragmentView = contentView;
        return fragmentView;
    }

    private void applyInsets() {
        if (header == null || listView == null) return;
        header.setPadding(0, insetTop, 0, 0);
        final int tabs = insetBottom + dp(DialogsActivity.MAIN_TABS_HEIGHT_WITH_MARGINS);
        final int mini = miniPlayer != null && miniPlayer.getVisibility() == View.VISIBLE ? dp(62) : 0;
        listView.setPagesPaddings(insetTop + dp(52 + 2 + 34 + 10 + 30 + 10), tabs + mini);
        talksScroll.setPadding(0, insetTop + dp(52 + 2 + 34 + 10), 0, tabs + mini + dp(12));
        podsScroll.setPadding(0, insetTop + dp(52 + 2 + 34 + 10), 0, tabs + mini + dp(12));
        if (miniPlayer != null) {
            final FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) miniPlayer.getLayoutParams();
            if (lp.bottomMargin != tabs + dp(6)) {
                lp.bottomMargin = tabs + dp(6);
                miniPlayer.setLayoutParams(lp);
            }
        }
    }

    private void selectTop(int index) {
        top = index;
        updateChips();
        showTop(false);
    }

    private void showTop(boolean reload) {
        if (top == TOP_CHATS) {
            if (reload || !loaded) load();
        } else if (top == TOP_PODS) {
            buildPods();
        } else {
            showTalks();
        }
    }

    // ---- the Podcasts page ----

    private void openShow(KinwavePodcasts.Show show) {
        final Context context = getContext();
        if (context == null) return;
        final AlertDialog progress = new AlertDialog(context, AlertDialog.ALERT_TYPE_SPINNER);
        progress.showDelayed(250);
        KinwavePodcasts.episodes(show, list -> {
            try {
                progress.dismiss();
            } catch (Throwable ignore) {
            }
            if (getContext() == null) return;
            if (list == null || list.isEmpty()) {
                BulletinFactory.of(this).createErrorBulletin("Could not open this show. Check the internet and try again.").show();
                return;
            }
            presentFragment(new KinwaveTalkListActivity(show.title, list, true));
        });
    }

    private void addShow() {
        final Context context = getContext();
        if (context == null) return;
        final EditText input = new EditText(context);
        input.setHint("https://…");
        input.setSingleLine(true);
        input.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        input.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        input.setHintTextColor(getThemedColor(Theme.key_dialogTextHint));
        FrameLayout box = new FrameLayout(context);
        box.addView(input, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 22, 4, 22, 0));
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("Add a podcast");
        builder.setMessage("Paste the podcast's feed link (RSS).");
        builder.setView(box);
        builder.setNegativeButton("Cancel", null);
        builder.setPositiveButton("Add", (d, w) -> {
            final AlertDialog progress = new AlertDialog(context, AlertDialog.ALERT_TYPE_SPINNER);
            progress.showDelayed(250);
            KinwavePodcasts.add(input.getText().toString(), show -> {
                try {
                    progress.dismiss();
                } catch (Throwable ignore) {
                }
                if (getContext() == null) return;
                if (show == null) {
                    BulletinFactory.of(this).createErrorBulletin("That link is not a podcast feed, or it could not be reached.").show();
                } else {
                    buildPods();
                }
            });
        });
        showDialog(builder.create());
    }

    private void showRow(KinwavePodcasts.Show show) {
        final Context context = getContext();
        final int accent = getThemedColor(Theme.key_featuredStickers_addButton);
        final int gray = getThemedColor(Theme.key_windowBackgroundGray);
        FrameLayout row = new FrameLayout(context);
        row.setBackground(Theme.getSelectorDrawable(false));
        BackupImageView art = new BackupImageView(context);
        art.setRoundRadius(dp(10));
        if (show.image != null) {
            art.setImage(show.image, "50_50", Theme.createRoundRectDrawable(dp(10), gray));
        } else {
            art.setImageDrawable(Theme.createRoundRectDrawable(dp(10), gray));
        }
        row.addView(art, LayoutHelper.createFrame(50, 50, Gravity.LEFT | Gravity.CENTER_VERTICAL, 16, 0, 0, 0));
        TextView name = new TextView(context);
        name.setText(show.title);
        name.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        name.setTypeface(AndroidUtilities.bold());
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        row.addView(name, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.CENTER_VERTICAL, 78, 0, 118, 0));
        final TextView follow = new TextView(context);
        follow.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        follow.setTypeface(AndroidUtilities.bold());
        follow.setGravity(Gravity.CENTER);
        follow.setPadding(dp(12), 0, dp(12), 0);
        final Runnable paint = () -> {
            final boolean on = KinwavePodcasts.isFollowed(show.url);
            follow.setText(on ? "Following" : "Follow");
            follow.setTextColor(on ? getThemedColor(Theme.key_windowBackgroundWhiteGrayText) : 0xFFFFFFFF);
            follow.setBackground(Theme.createRoundRectDrawable(dp(15), on ? gray : accent));
        };
        paint.run();
        follow.setOnClickListener(v -> {
            KinwavePodcasts.setFollowed(show.url, !KinwavePodcasts.isFollowed(show.url));
            buildPods();
        });
        row.addView(follow, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 30, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 14, 0));
        row.setOnClickListener(v -> openShow(show));
        if (show.added) {
            row.setOnLongClickListener(v -> {
                AlertDialog.Builder builder = new AlertDialog.Builder(context);
                builder.setTitle(show.title);
                builder.setMessage("Remove this podcast from Kinwave?");
                builder.setNegativeButton("Cancel", null);
                builder.setPositiveButton("Remove", (d, w) -> {
                    KinwavePodcasts.remove(show);
                    buildPods();
                });
                showDialog(builder.create());
                return true;
            });
        }
        podsBox.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 66));
    }

    private void podsTitle(String text) {
        TextView t = new TextView(getContext());
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        t.setTypeface(AndroidUtilities.bold());
        t.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        podsBox.addView(t, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 18, 22, 18, 8));
    }

    private void buildPods() {
        final Context context = getContext();
        if (context == null || podsBox == null) return;
        final int build = ++podsBuild;
        final int scrollY = podsScroll.getScrollY();
        podsBox.removeAllViews();
        for (int i = talkCells.size() - 1; i >= 0; i--) {
            if (talkCells.get(i).getParent() == null || talkCells.get(i).getParent() == latestBox) talkCells.remove(i);
        }

        LinearLayout pills = new LinearLayout(context);
        pills.setOrientation(LinearLayout.HORIZONTAL);
        pills.addView(pill("+  Add a podcast by link", this::addShow), LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 40));
        podsBox.addView(pills, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 40, 16, 6, 16, 0));

        final ArrayList<KinwavePodcasts.Show> mine = KinwavePodcasts.followed();
        if (!mine.isEmpty()) {
            podsTitle("Latest from my shows");
            latestBox = new LinearLayout(context);
            latestBox.setOrientation(LinearLayout.VERTICAL);
            latestBox.addView(note("Loading…"), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 44));
            podsBox.addView(latestBox, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            final LinearLayout box = latestBox;
            KinwavePodcasts.latest(list -> {
                if (build != podsBuild || getContext() == null) return;
                box.removeAllViews();
                if (list == null || list.isEmpty()) {
                    box.addView(note("Nothing new could be loaded right now."), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 44));
                    return;
                }
                for (final KinwaveTalks.Talk episode : list) {
                    KinwaveTalkCell cell = new KinwaveTalkCell(getContext());
                    cell.set(episode, false);
                    cell.setOnClickListener(v -> KinwaveTalks.play(currentAccount, list, episode));
                    talkCells.add(cell);
                    box.addView(cell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 64));
                }
            });
            podsTitle("My shows");
            for (KinwavePodcasts.Show show : mine) showRow(show);
        }

        final ArrayList<KinwavePodcasts.Show> all = KinwavePodcasts.shows();
        podsTitle("All shows (" + all.size() + ")");
        for (KinwavePodcasts.Show show : all) showRow(show);
        podsScroll.post(() -> podsScroll.scrollTo(0, scrollY));
    }

    // ---- the Talks page ----

    private void showTalks() {
        if (talksBox == null) return;
        if (!KinwaveTalks.isLoaded()) {
            talksBox.removeAllViews();
            talkCells.clear();
            talksBox.addView(note(talksAsked ? "Could not load the talks. Check the internet and tap here to try again." : "Loading talks…"), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 24, 40, 24, 0));
            if (talksAsked) talksBox.getChildAt(0).setOnClickListener(v -> { talksAsked = false; showTalks(); });
            if (!talksAsked) {
                talksAsked = true;
                KinwaveTalks.load(() -> {
                    if (KinwaveTalks.isLoaded()) talksAsked = false;
                    showTalks();
                });
            }
            return;
        }
        buildTalks();
    }

    private TextView note(String text) {
        TextView t = new TextView(getContext());
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
        return t;
    }

    private void open(String title, ArrayList<KinwaveTalks.Talk> list) {
        presentFragment(new KinwaveTalkListActivity(title, list));
    }

    private void sectionTitle(String text, Runnable seeAll) {
        final Context context = getContext();
        FrameLayout line = new FrameLayout(context);
        TextView t = new TextView(context);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        t.setTypeface(AndroidUtilities.bold());
        t.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        line.addView(t, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.CENTER_VERTICAL, 18, 0, 90, 0));
        if (seeAll != null) {
            TextView all = new TextView(context);
            all.setText("See all");
            all.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            all.setTypeface(AndroidUtilities.bold());
            all.setGravity(Gravity.CENTER);
            all.setPadding(dp(12), 0, dp(12), 0);
            all.setTextColor(getThemedColor(Theme.key_featuredStickers_addButton));
            all.setOnClickListener(v -> seeAll.run());
            line.addView(all, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 36, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 8, 0));
        }
        talksBox.addView(line, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 40, 0, 18, 0, 4));
    }

    private void talkRows(List<KinwaveTalks.Talk> list, int max, boolean showLeft) {
        final ArrayList<KinwaveTalks.Talk> queue = new ArrayList<>(list);
        for (int i = 0; i < queue.size() && i < max; i++) {
            final KinwaveTalks.Talk talk = queue.get(i);
            KinwaveTalkCell cell = new KinwaveTalkCell(getContext());
            cell.set(talk, showLeft);
            cell.setOnClickListener(v -> KinwaveTalks.play(currentAccount, queue, talk));
            talkCells.add(cell);
            talksBox.addView(cell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 64));
        }
    }

    private TextView pill(String text, Runnable onClick) {
        final int accent = getThemedColor(Theme.key_featuredStickers_addButton);
        TextView t = new TextView(getContext());
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        t.setTypeface(AndroidUtilities.bold());
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), 0, dp(16), 0);
        t.setTextColor(accent);
        t.setBackground(Theme.createRoundRectDrawable(dp(12), Theme.multAlpha(accent, 0.13f)));
        t.setOnClickListener(v -> onClick.run());
        return t;
    }

    private void buildTalks() {
        final Context context = getContext();
        if (context == null) return;
        final int scrollY = talksScroll.getScrollY();
        talksBox.removeAllViews();
        talkCells.clear();
        final ArrayList<KinwaveTalks.Talk> all = KinwaveTalks.all();

        // Shortcuts: two rows of two, so nothing runs off the edge of the screen
        final String[] names = {"Play something for me", "All talks (" + all.size() + ")", "Favourites", "Downloads", "Replay", null};
        final Runnable[] actions = {
            () -> {
                if (all.isEmpty()) return;
                ArrayList<KinwaveTalks.Talk> mix = new ArrayList<>(all);
                Collections.shuffle(mix);
                KinwaveTalks.play(currentAccount, mix, mix.get(0));
            },
            () -> open("All talks", new ArrayList<>(all)),
            () -> open("Favourite talks", KinwaveTalks.favourites()),
            () -> open("Downloads", org.telegram.messenger.KinwaveDownloads.list()),
            () -> open("Recently played", KinwaveTalks.recent()),
            null
        };
        for (int r = 0; r < 3; r++) {
            LinearLayout shortcuts = new LinearLayout(context);
            shortcuts.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < 2; c++) {
                if (names[r * 2 + c] == null) {
                    shortcuts.addView(new View(context), LayoutHelper.createLinear(0, 40, 1f, 4, 0, 4, 0));
                    continue;
                }
                TextView p = pill(names[r * 2 + c], actions[r * 2 + c]);
                p.setPadding(dp(6), 0, dp(6), 0);
                p.setSingleLine(true);
                p.setEllipsize(TextUtils.TruncateAt.END);
                shortcuts.addView(p, LayoutHelper.createLinear(0, 40, 1f, 4, 0, 4, 0));
            }
            talksBox.addView(shortcuts, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 40, 12, r == 0 ? 6 : 8, 12, 0));
        }

        // Continue listening
        final ArrayList<KinwaveTalks.Talk> going = KinwaveTalks.continueListening();
        if (!going.isEmpty()) {
            sectionTitle("Continue listening", going.size() > 3 ? () -> open("Continue listening", going) : null);
            talkRows(going, 3, true);
        }

        // Topics
        sectionTitle("Topics", null);
        LinearLayout line = null;
        int inLine = 0;
        for (final KinwaveTalks.Topic topic : KinwaveTalks.TOPICS) {
            final ArrayList<KinwaveTalks.Talk> list = KinwaveTalks.inTopic(topic);
            if (list.isEmpty()) continue;
            if (line == null || inLine == 2) {
                line = new LinearLayout(context);
                line.setOrientation(LinearLayout.HORIZONTAL);
                talksBox.addView(line, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 76, 12, 0, 12, 8));
                inLine = 0;
            }
            FrameLayout tile = new FrameLayout(context);
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{topic.c1, topic.c2});
            bg.setCornerRadius(dp(14));
            tile.setBackground(bg);
            TextView name = new TextView(context);
            name.setText(topic.title);
            name.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            name.setTypeface(AndroidUtilities.bold());
            name.setTextColor(0xFFFFFFFF);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            tile.addView(name, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 12, 10, 12, 0));
            TextView count = new TextView(context);
            count.setText(list.size() + " talks");
            count.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            count.setTextColor(0xDDFFFFFF);
            tile.addView(count, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM | Gravity.LEFT, 12, 0, 12, 9));
            tile.setOnClickListener(v -> open(topic.title, list));
            line.addView(tile, LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f, 4, 0, 4, 0));
            inLine++;
        }
        if (line != null && inLine == 1) {
            line.addView(new View(context), LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f, 4, 0, 4, 0));
        }

        // New here
        final ArrayList<KinwaveTalks.Talk> start = KinwaveTalks.inTopic(KinwaveTalks.TOPICS[0]);
        if (!start.isEmpty()) {
            sectionTitle("New here? Start with these", start.size() > 4 ? () -> open(KinwaveTalks.TOPICS[0].title, start) : null);
            talkRows(start, 4, false);
        }

        // Speakers
        final List<Map.Entry<String, Integer>> speakers = KinwaveTalks.speakers();
        if (!speakers.isEmpty()) {
            sectionTitle("Speakers", null);
            HorizontalScrollView scroll = new HorizontalScrollView(context);
            scroll.setHorizontalScrollBarEnabled(false);
            scroll.setClipToPadding(false);
            scroll.setPadding(dp(10), 0, dp(10), 0);
            LinearLayout people = new LinearLayout(context);
            people.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < speakers.size() && i < 30; i++) {
                final String speaker = speakers.get(i).getKey();
                final int n = speakers.get(i).getValue();
                LinearLayout person = new LinearLayout(context);
                person.setOrientation(LinearLayout.VERTICAL);
                person.setGravity(Gravity.CENTER_HORIZONTAL);
                BackupImageView avatar = new BackupImageView(context);
                avatar.setRoundRadius(dp(32));
                AvatarDrawable drawable = new AvatarDrawable();
                final String[] parts = speaker.trim().split("\\s+", 2);
                drawable.setInfo(Math.abs((long) speaker.hashCode()), parts[0], parts.length > 1 ? parts[1] : "");
                avatar.setImageDrawable(drawable);
                person.addView(avatar, LayoutHelper.createLinear(64, 64));
                TextView name = new TextView(context);
                name.setText(speaker);
                name.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
                name.setTypeface(AndroidUtilities.bold());
                name.setSingleLine(true);
                name.setEllipsize(TextUtils.TruncateAt.END);
                name.setGravity(Gravity.CENTER);
                name.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
                person.addView(name, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));
                TextView count = new TextView(context);
                count.setText(n == 1 ? "1 talk" : n + " talks");
                count.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
                count.setGravity(Gravity.CENTER);
                count.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
                person.addView(count, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
                person.setOnClickListener(v -> open(speaker, KinwaveTalks.bySpeaker(speaker)));
                people.addView(person, LayoutHelper.createLinear(84, LayoutHelper.WRAP_CONTENT, 4, 0, 4, 0));
            }
            scroll.addView(people);
            talksBox.addView(scroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));
        }

        // By length
        final ArrayList<KinwaveTalks.Talk> shortTalks = KinwaveTalks.withLength(600, 2100);
        if (!shortTalks.isEmpty()) {
            sectionTitle("Short talks", () -> open("Short talks", shortTalks));
            talkRows(shortTalks, 4, false);
        }
        final ArrayList<KinwaveTalks.Talk> longTalks = KinwaveTalks.withLength(3000, Integer.MAX_VALUE);
        if (!longTalks.isEmpty()) {
            sectionTitle("Long talks", () -> open("Long talks", longTalks));
            talkRows(longTalks, 4, false);
        }
        talksScroll.post(() -> talksScroll.scrollTo(0, scrollY));
    }

    private void updateChips() {
        final int accent = getThemedColor(Theme.key_featuredStickers_addButton);
        for (int i = 0; i < chips.length; i++) {
            final boolean on = i == page;
            chips[i].setTextColor(on ? accent : getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
            chips[i].setBackground(Theme.createRoundRectDrawable(dp(15), on ? Theme.multAlpha(accent, 0.13f) : getThemedColor(Theme.key_windowBackgroundGray)));
        }
        for (int i = 0; i < topChips.length; i++) {
            final boolean on = i == top;
            topChips[i].setTextColor(on ? 0xFFFFFFFF : getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
            topChips[i].setBackground(Theme.createRoundRectDrawable(dp(17), on ? accent : getThemedColor(Theme.key_windowBackgroundGray)));
        }
        chatsRow.setVisibility(top == TOP_CHATS ? View.VISIBLE : View.GONE);
        listView.setVisibility(top == TOP_CHATS ? View.VISIBLE : View.GONE);
        talksScroll.setVisibility(top == TOP_TALKS ? View.VISIBLE : View.GONE);
        podsScroll.setVisibility(top == TOP_PODS ? View.VISIBLE : View.GONE);
    }

    private void selectPage(int index) {
        if (page == index && loaded) return;
        page = index;
        updateChips();
        load();
    }

    private void load() {
        if (listView == null) return;
        loaded = true;
        final long self = getUserConfig().getClientUserId();
        // Telegram's own filters: [3] is music and audio files, [4] is voice messages.
        final FiltersView.MediaFilterData filter = FiltersView.filters[page == PAGE_VOICE ? 4 : 3];
        listView.search(page == PAGE_SAVED ? self : 0, 0, 0, 0, filter, false, "", true);
    }

    @Override
    public void onResume() {
        super.onResume();
        showTop(false);
    }

    @Override
    public void onParentTabAppear() {
        showTop(true);
    }

    // ---- taps on a row ----

    @Override
    public void goToMessage(MessageObject messageObject) {
        if (messageObject == null) return;
        final long did = messageObject.getDialogId();
        Bundle args = new Bundle();
        if (DialogObject.isEncryptedDialog(did)) {
            args.putInt("enc_id", DialogObject.getEncryptedChatId(did));
        } else if (DialogObject.isUserDialog(did)) {
            args.putLong("user_id", did);
        } else {
            args.putLong("chat_id", -did);
        }
        args.putInt("message_id", messageObject.getId());
        presentFragment(new ChatActivity(args));
    }

    @Override
    public boolean actionModeShowing() {
        return false;
    }

    @Override
    public void toggleItemSelection(MessageObject item, View view, int a) {
    }

    @Override
    public boolean isSelected(FilteredSearchView.MessageHashId messageHashId) {
        return false;
    }

    @Override
    public void showActionMode() {
    }

    @Override
    public int getFolderId() {
        return 0;
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }
}
