package org.telegram.ui;

import static org.telegram.messenger.LocaleController.getString;
import android.content.Context;
import android.view.View;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.SimpleActionBarDoneButton;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;
import org.telegram.utils.settings.SharedSettings;
import java.util.ArrayList;
import org.telegram.messenger.Kinwave;
import org.telegram.messenger.NotificationCenter;

/** Kinwave Settings: the choices Kinwave adds on top of Telegram's own settings. */
public class KinwaveSettingsActivity extends UniversalFragment {
    private static final int ID_HIDE_STORIES = 1;
    private static final int ID_HIDE_PREMIUM = 2;

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.KinwaveSettings);
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        items.add(UItem.asHeader(getString(R.string.KinwaveQuieter)));
        items.add(UItem.asCheck(ID_HIDE_STORIES, getString(R.string.KinwaveHideStories)).setChecked(Kinwave.hideStories()));
        items.add(UItem.asCheck(ID_HIDE_PREMIUM, getString(R.string.KinwaveHidePremium)).setChecked(Kinwave.hidePremium()));
        items.add(UItem.asShadow(getString(R.string.KinwaveQuieterInfo)));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        switch (item.id) {
            case ID_HIDE_STORIES:
                Kinwave.setHideStories(!Kinwave.hideStories());
                getNotificationCenter().postNotificationName(NotificationCenter.storiesUpdated);
                break;
            case ID_HIDE_PREMIUM:
                Kinwave.setHidePremium(!Kinwave.hidePremium());
                break;
            default:
                return;
        }
        listView.adapter.update(true);
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }
}
