package org.telegram.ui;

import android.view.View;

import org.telegram.messenger.Kinwave;
import org.telegram.messenger.KinwaveBackup;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;

/** Backup: Kinwave's choices kept as one small file in the person's own Saved Messages. */
public class KinwaveBackupActivity extends UniversalFragment {
    private boolean busy;

    @Override
    protected CharSequence getTitle() {
        return "Backup";
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        items.add(UItem.asShadow("Kinwave saves one small file to your own Saved Messages. There is no Kinwave server, so nobody else holds it."));
        long at = KinwaveBackup.lastBackup();
        items.add(UItem.asButton(1, R.drawable.msg_saved, "Back up now", at == 0 ? "Never" : LocaleController.formatDateAudio(at / 1000, false)));
        items.add(UItem.asButton(2, R.drawable.msg_download, "Restore from backup"));
        items.add(UItem.asShadow("Saved: Safe Mode choices, your sponsor, quick replies, favourites, followed podcasts and the other Kinwave switches.\n\nNot saved: the PIN itself (you set a new one after restoring) and downloaded talks (download them again).\n\nAnyone who can open your Saved Messages can see the file. It holds no messages and no passwords."));
    }

    private void refresh() {
        if (listView != null && listView.adapter != null) listView.adapter.update(true);
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (busy || getContext() == null) return;
        if (item.id == 1) {
            if (KinwaveBackup.backup(currentAccount)) {
                BulletinFactory.of(this).createSimpleBulletin(R.raw.contact_check, "Backup sent to your Saved Messages.").show();
            } else {
                BulletinFactory.of(this).createErrorBulletin("The backup could not be made.").show();
            }
            refresh();
        } else if (item.id == 2) {
            showDialog(new AlertDialog.Builder(getContext(), getResourceProvider())
                .setTitle("Restore from backup")
                .setMessage("This replaces the Kinwave choices on this phone with the ones from your newest backup. Your PIN stays as it is.")
                .setPositiveButton("Restore", (di, which) -> {
                    busy = true;
                    final AlertDialog progress = new AlertDialog(getContext(), AlertDialog.ALERT_TYPE_SPINNER);
                    progress.showDelayed(200);
                    KinwaveBackup.restore(currentAccount, error -> {
                        busy = false;
                        try {
                            progress.dismiss();
                        } catch (Exception ignore) {}
                        if (getContext() == null) return;
                        if (error == null) {
                            showDialog(new AlertDialog.Builder(getContext(), getResourceProvider())
                                .setTitle("Restored")
                                .setMessage("Your Kinwave choices are back. Close Kinwave fully and open it again so every screen picks them up.")
                                .setPositiveButton(LocaleController.getString(R.string.OK), null)
                                .create());
                        } else {
                            BulletinFactory.of(this).createErrorBulletin(error).show();
                        }
                    });
                })
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .create());
        }
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }
}
