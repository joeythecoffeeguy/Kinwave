package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.KinwaveTalks;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.KinwaveTalkCell;
import org.telegram.ui.Components.KinwaveMiniPlayer;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.util.ArrayList;

/** Kinwave: a full list of talks (a topic, a speaker, favourites, everything) with search and Play all. */
public class KinwaveTalkListActivity extends BaseFragment {

    private final String title;
    private final ArrayList<KinwaveTalks.Talk> source;
    private ArrayList<KinwaveTalks.Talk> shown;
    private RecyclerListView listView;
    private Adapter adapter;
    private TextView countView, emptyView;
    private KinwaveMiniPlayer miniPlayer;

    private String one = "talk", many = "talks";

    public KinwaveTalkListActivity(String title, ArrayList<KinwaveTalks.Talk> talks, boolean episodes) {
        this(title, talks);
        if (episodes) {
            one = "episode";
            many = "episodes";
        }
    }

    public KinwaveTalkListActivity(String title, ArrayList<KinwaveTalks.Talk> talks) {
        this.title = title;
        this.source = talks;
        this.shown = new ArrayList<>(talks);
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(title);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) finishFragment();
            }
        });

        final FrameLayout frame = new FrameLayout(context);
        frame.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
        final int accent = getThemedColor(Theme.key_featuredStickers_addButton);

        final LinearLayout top = new LinearLayout(context);
        top.setOrientation(LinearLayout.VERTICAL);

        final EditText search = new EditText(context);
        search.setHint("Search");
        search.setSingleLine(true);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        search.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        search.setHintTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
        search.setBackground(Theme.createRoundRectDrawable(dp(12), getThemedColor(Theme.key_windowBackgroundGray)));
        search.setPadding(dp(14), 0, dp(14), 0);
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                shown = KinwaveTalks.search(source, s.toString());
                refresh();
            }
        });
        top.addView(search, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 42, 16, 10, 16, 0));

        final FrameLayout bar = new FrameLayout(context);
        countView = new TextView(context);
        countView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        countView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
        bar.addView(countView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.CENTER_VERTICAL, 18, 0, 0, 0));

        final TextView playAll = new TextView(context);
        playAll.setText("▶  Play all");
        playAll.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        playAll.setTypeface(AndroidUtilities.bold());
        playAll.setTextColor(0xFFFFFFFF);
        playAll.setGravity(Gravity.CENTER);
        playAll.setPadding(dp(16), 0, dp(16), 0);
        playAll.setBackground(Theme.createRoundRectDrawable(dp(17), accent));
        playAll.setOnClickListener(v -> {
            if (!shown.isEmpty()) KinwaveTalks.play(currentAccount, shown, shown.get(0));
        });
        bar.addView(playAll, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 34, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 16, 0));
        top.addView(bar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 54));
        frame.addView(top, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP));

        listView = new RecyclerListView(context);
        listView.setLayoutManager(new LinearLayoutManager(context));
        listView.setAdapter(adapter = new Adapter());
        listView.setClipToPadding(false);
        listView.setPadding(0, 0, 0, dp(72));
        listView.setOnItemClickListener((view, position) -> {
            if (position >= 0 && position < shown.size()) {
                AndroidUtilities.hideKeyboard(search);
                KinwaveTalks.play(currentAccount, shown, shown.get(position));
            }
        });
        frame.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.TOP, 0, 106, 0, 0));

        emptyView = new TextView(context);
        emptyView.setText("Nothing here yet");
        emptyView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        emptyView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
        emptyView.setGravity(Gravity.CENTER);
        frame.addView(emptyView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 120, Gravity.TOP, 24, 130, 24, 0));

        miniPlayer = new KinwaveMiniPlayer(context, this);
        miniPlayer.setOnChange(this::updateRows);
        frame.addView(miniPlayer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 54, Gravity.BOTTOM, 10, 0, 10, 10));

        refresh();
        fragmentView = frame;
        return fragmentView;
    }

    private void refresh() {
        if (adapter != null) adapter.notifyDataSetChanged();
        if (countView != null) countView.setText(shown.size() == 1 ? "1 " + one : shown.size() + " " + many);
        if (emptyView != null) emptyView.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void updateRows() {
        if (listView == null) return;
        for (int i = 0; i < listView.getChildCount(); i++) {
            final View child = listView.getChildAt(i);
            if (child instanceof KinwaveTalkCell) ((KinwaveTalkCell) child).updatePlaying();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        updateRows();
    }

    private class Adapter extends RecyclerListView.SelectionAdapter {
        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return true;
        }

        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            final KinwaveTalkCell cell = new KinwaveTalkCell(parent.getContext());
            cell.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(cell);
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
            ((KinwaveTalkCell) holder.itemView).set(shown.get(position), false);
        }

        @Override
        public int getItemCount() {
            return shown.size();
        }
    }
}
