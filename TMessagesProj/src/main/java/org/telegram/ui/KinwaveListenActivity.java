package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Adapters.FiltersView;
import org.telegram.ui.Components.LayoutHelper;

/** Kinwave: the Listen tab. Voice messages and recordings from every chat, in Telegram's own list. */
public class KinwaveListenActivity extends BaseFragment implements MainTabsActivity.TabFragmentDelegate, FilteredSearchView.UiCallback {

    private static final int PAGE_VOICE = 0, PAGE_RECORDINGS = 1, PAGE_SAVED = 2;

    private FrameLayout contentView;
    private LinearLayout header;
    private FilteredSearchView listView;
    private final TextView[] chips = new TextView[3];
    private int page = PAGE_VOICE;
    private int insetTop, insetBottom;
    private boolean loaded;

    @Override
    public View createView(Context context) {
        setHasOwnBackground(true);
        contentView = new FrameLayout(context);
        contentView.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));

        listView = new FilteredSearchView(this);
        listView.setUiCallback(this);
        contentView.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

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

        LinearLayout row = new LinearLayout(context);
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
            row.addView(chip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 34, 0, 0, 8, 0));
        }
        header.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 34, 16, 2, 16, 10));
        contentView.addView(header, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP));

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
        listView.setPagesPaddings(insetTop + dp(52 + 2 + 34 + 10), insetBottom + dp(DialogsActivity.MAIN_TABS_HEIGHT_WITH_MARGINS));
    }

    private void updateChips() {
        final int accent = getThemedColor(Theme.key_featuredStickers_addButton);
        for (int i = 0; i < chips.length; i++) {
            final boolean on = i == page;
            chips[i].setTextColor(on ? accent : getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
            chips[i].setBackground(Theme.createRoundRectDrawable(dp(17), on ? Theme.multAlpha(accent, 0.13f) : getThemedColor(Theme.key_windowBackgroundGray)));
        }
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
        if (!loaded) load();
    }

    @Override
    public void onParentTabAppear() {
        load();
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
