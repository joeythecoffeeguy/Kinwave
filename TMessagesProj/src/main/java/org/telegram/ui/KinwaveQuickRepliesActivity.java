package org.telegram.ui;

import android.content.Context;
import android.text.InputFilter;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Kinwave;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;

/** The person's own short messages for the row above the keyboard. Kept on this phone. */
public class KinwaveQuickRepliesActivity extends UniversalFragment {
    private static final int MAX = 12;
    private static final int ID_ADD = 1000;

    @Override
    protected CharSequence getTitle() {
        return "Quick replies";
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        ArrayList<String> list = Kinwave.quickList();
        for (int i = 0; i < list.size(); i++) {
            items.add(UItem.asButton(i, list.get(i)));
        }
        if (list.size() < MAX) {
            items.add(UItem.asButton(ID_ADD, R.drawable.msg_add, "Add a quick reply"));
        }
        items.add(UItem.asShadow("Tap one to change or remove it. In a chat, tapping a quick reply puts it in the message box; you still press send. Up to " + MAX + "."));
    }

    private void refresh() {
        if (listView != null && listView.adapter != null) listView.adapter.update(true);
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        edit(item.id == ID_ADD ? -1 : item.id);
    }

    private void edit(int index) {
        final Context context = getContext();
        if (context == null) return;
        final ArrayList<String> list = new ArrayList<>(Kinwave.quickList());
        if (index >= list.size()) return;
        final EditTextBoldCursor edit = new EditTextBoldCursor(context);
        edit.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        edit.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        edit.setHintColor(getThemedColor(Theme.key_dialogTextHint));
        edit.setCursorColor(getThemedColor(Theme.key_dialogTextBlack));
        edit.setLineColors(getThemedColor(Theme.key_dialogInputField), getThemedColor(Theme.key_dialogInputFieldActivated), getThemedColor(Theme.key_text_RedBold));
        edit.setHintText("Short message");
        edit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(120)});
        edit.setMaxLines(3);
        edit.setBackground(null);
        if (index >= 0) {
            edit.setText(list.get(index));
            edit.setSelection(edit.length());
        }
        final FrameLayout frame = new FrameLayout(context);
        frame.addView(edit, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 24, 8, 24, 0));
        AlertDialog.Builder builder = new AlertDialog.Builder(context, getResourceProvider())
            .setTitle(index >= 0 ? "Change quick reply" : "Add a quick reply")
            .setView(frame)
            .setPositiveButton(LocaleController.getString(R.string.Save), (di, which) -> {
                String text = edit.getText().toString().trim();
                if (text.isEmpty()) {
                    BulletinFactory.of(this).createErrorBulletin("Nothing was typed.").show();
                    return;
                }
                if (index >= 0) list.set(index, text);
                else list.add(text);
                Kinwave.saveQuickList(list);
                refresh();
            })
            .setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        if (index >= 0) {
            builder.setNeutralButton(LocaleController.getString(R.string.Delete), (di, which) -> {
                list.remove(index);
                Kinwave.saveQuickList(list);
                refresh();
            });
        }
        final AlertDialog dialog = builder.create();
        dialog.setOnShowListener(di -> {
            edit.requestFocus();
            AndroidUtilities.showKeyboard(edit);
        });
        showDialog(dialog);
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }
}
