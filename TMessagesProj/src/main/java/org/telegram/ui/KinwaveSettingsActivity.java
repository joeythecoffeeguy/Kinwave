package org.telegram.ui;

import static org.telegram.messenger.LocaleController.formatString;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Kinwave;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.voip.VoIPHelper;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;

/** Kinwave Settings: the choices Kinwave adds on top of Telegram's own settings. */
public class KinwaveSettingsActivity extends UniversalFragment {
    private static final int ID_HIDE_STORIES = 1;
    private static final int ID_HIDE_PREMIUM = 2;
    private static final int ID_SAY_HELP = 77;
    private static final int ID_SAFE = 10;
    private static final int ID_ADULT = 11;
    private static final int ID_STRANGERS = 12;
    private static final int ID_DISCOVERY = 13;
    private static final int ID_MONEY = 14;
    private static final int ID_SCREEN = 15;
    private static final int ID_LINKS = 16;
    private static final int ID_PREVIEW = 17;
    private static final int ID_PRIVATE = 30;
    private static final int ID_SPONSOR = 40;
    private static final int ID_SPONSOR_REMOVE = 41;
    private static final int ID_CIRCLE = 42;
    private static final int ID_FOLDERS = 43;
    private static final int ID_TABLE = 44;
    private static final int ID_QUICK_ON = 50;
    private static final int ID_QUICK_EDIT = 51;
    private static final int ID_HIDE_NUMBER = 52;
    private static final int ID_LOCK_NOW = 53;
    private static final int ID_BACKUP = 54;
    private static final int ID_PIN_SET = 20;
    private static final int ID_PIN_REMOVE = 21;

    /** The PIN was typed correctly while this page is open. */
    private boolean unlocked;

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.KinwaveSettings);
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        final long sponsorId = Kinwave.sponsor(currentAccount);
        final TLRPC.User sponsor = sponsorId != 0 ? getMessagesController().getUser(sponsorId) : null;
        items.add(UItem.asHeader(getString(R.string.KinwaveCircle)));
        items.add(UItem.asButton(ID_SPONSOR, getString(R.string.KinwaveSponsor), sponsorId == 0 ? getString(R.string.KinwaveSponsorNone) : (sponsor != null ? UserObject.getUserName(sponsor) : "")));
        if (sponsorId != 0) {
            items.add(UItem.asButton(ID_SPONSOR_REMOVE, getString(R.string.KinwaveSponsorRemove)));
        }
        items.add(UItem.asButton(ID_CIRCLE, getString(R.string.KinwaveCircleCreate)));
        items.add(UItem.asButton(ID_FOLDERS, "Create starter folders"));
        items.add(UItem.asButton(ID_TABLE, "Round Table", org.telegram.messenger.KinwaveTable.inTable() ? "Table " + org.telegram.messenger.KinwaveTable.code() : "Join or lead"));
        items.add(UItem.asShadow(getString(R.string.KinwaveCircleInfo)));

        items.add(UItem.asHeader(getString(R.string.KinwaveSafeMode)));
        items.add(UItem.asCheck(ID_SAFE, getString(R.string.KinwaveSafeMode)).setChecked(Kinwave.safeMode()));
        items.add(UItem.asShadow(getString(R.string.KinwaveSafeModeInfo)));

        if (Kinwave.safeMode()) {
            items.add(UItem.asHeader(getString(R.string.KinwaveSafeParts)));
            items.add(UItem.asCheck(ID_ADULT, getString(R.string.KinwaveSafeAdult)).setChecked(Kinwave.part(Kinwave.ADULT)));
            items.add(UItem.asCheck(ID_STRANGERS, getString(R.string.KinwaveSafeStrangers)).setChecked(Kinwave.part(Kinwave.STRANGERS)));
            items.add(UItem.asCheck(ID_DISCOVERY, getString(R.string.KinwaveSafeDiscovery)).setChecked(Kinwave.part(Kinwave.DISCOVERY)));
            items.add(UItem.asCheck(ID_LINKS, getString(R.string.KinwaveSafeLinks)).setChecked(Kinwave.part(Kinwave.LINKS)));
            items.add(UItem.asCheck(ID_PREVIEW, getString(R.string.KinwaveSafePreview)).setChecked(Kinwave.part(Kinwave.PREVIEW)));
            items.add(UItem.asCheck(ID_MONEY, getString(R.string.KinwaveSafeMoney)).setChecked(Kinwave.part(Kinwave.MONEY)));
            items.add(UItem.asCheck(ID_SCREEN, getString(R.string.KinwaveSafeScreen)).setChecked(Kinwave.part(Kinwave.SCREEN)));
            items.add(UItem.asShadow(getString(R.string.KinwaveSafePartsInfo)));
        }

        items.add(UItem.asHeader(getString(R.string.KinwavePin)));
        items.add(UItem.asButton(ID_PIN_SET, getString(Kinwave.hasPin() ? R.string.KinwavePinChange : R.string.KinwavePinSet)));
        if (Kinwave.hasPin()) {
            items.add(UItem.asButton(ID_PIN_REMOVE, getString(R.string.KinwavePinRemove)));
        }
        items.add(UItem.asShadow(getString(R.string.KinwavePinInfo)));

        items.add(UItem.asHeader(getString(R.string.KinwavePrivate)));
        items.add(UItem.asButton(ID_PRIVATE, getString(R.string.KinwavePrivateApply)));
        items.add(UItem.asShadow(getString(R.string.KinwavePrivateInfo)));

        items.add(UItem.asHeader("Smart help"));
        items.add(UItem.asCheck(ID_SAY_HELP, "Help me say this").setChecked(Kinwave.sayHelp()));
        items.add(UItem.asShadow("Adds \"Help me say this\" to the menu at the top of a chat: caring words for hard moments, and a calmer version of what you wrote. It works on your phone only. Nothing you type is sent anywhere."));
        items.add(UItem.asHeader("Quick replies"));
        items.add(UItem.asCheck(ID_QUICK_ON, "Show quick replies above the keyboard").setChecked(Kinwave.quickReplies()));
        items.add(UItem.asButton(ID_QUICK_EDIT, "Edit my quick replies", Kinwave.quickList().size() + " saved"));
        items.add(UItem.asShadow("Short messages you send often. One tap puts it in the message box; you still press send. Saved on this phone only."));

        items.add(UItem.asHeader("Extra privacy"));
        items.add(UItem.asCheck(ID_HIDE_NUMBER, "Hide my phone number in the app").setChecked(Kinwave.hideNumber()));
        items.add(UItem.asCheck(ID_LOCK_NOW, "Lock the moment I leave the app").setChecked(Kinwave.lockAtOnce()));
        items.add(UItem.asShadow("Hiding shows dots where your own number would appear in Settings and your profile, for when someone sees your screen. Other people see what your Telegram privacy settings allow. The instant lock uses Telegram's own passcode."));

        items.add(UItem.asHeader("Backup"));
        items.add(UItem.asButton(ID_BACKUP, "Back up my Kinwave settings", org.telegram.messenger.KinwaveBackup.lastBackup() == 0 ? "Never" : org.telegram.messenger.LocaleController.formatDateAudio(org.telegram.messenger.KinwaveBackup.lastBackup() / 1000, true)));
        items.add(UItem.asShadow("One small file in your own Saved Messages, so a reinstall does not lose your setup."));

        items.add(UItem.asHeader(getString(R.string.KinwaveQuieter)));
        items.add(UItem.asCheck(ID_HIDE_STORIES, getString(R.string.KinwaveHideStories)).setChecked(Kinwave.hideStories()));
        items.add(UItem.asCheck(ID_HIDE_PREMIUM, getString(R.string.KinwaveHidePremium)).setChecked(Kinwave.hidePremium()));
        items.add(UItem.asShadow(getString(R.string.KinwaveQuieterInfo)));
    }

    private void refresh() {
        if (listView != null && listView.adapter != null) {
            listView.adapter.update(true);
        }
    }

    private void toast(int stringRes) {
        BulletinFactory.of(this).createErrorBulletin(getString(stringRes)).show();
    }

    private void togglePart(String key) {
        guard(() -> {
            Kinwave.setPart(key, !Kinwave.part(key));
            refresh();
            if (Kinwave.SCREEN.equals(key) || Kinwave.DISCOVERY.equals(key)) {
                toast(R.string.KinwaveRestartNote);
            }
        });
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        switch (item.id) {
            case ID_HIDE_STORIES:
                Kinwave.setHideStories(!Kinwave.hideStories());
                getNotificationCenter().postNotificationName(NotificationCenter.storiesUpdated);
                refresh();
                break;
            case ID_SAY_HELP:
                guard(() -> {
                    Kinwave.setSayHelp(!Kinwave.sayHelp());
                    refresh();
                });
                break;
            case ID_TABLE:
                presentFragment(new KinwaveTableActivity(null, null, 0));
                break;
            case ID_FOLDERS:
                createStarterFolders(0, 0);
                break;
            case ID_QUICK_ON:
                Kinwave.setQuickReplies(!Kinwave.quickReplies());
                refresh();
                break;
            case ID_QUICK_EDIT:
                presentFragment(new KinwaveQuickRepliesActivity());
                break;
            case ID_HIDE_NUMBER:
                guard(() -> {
                    Kinwave.setHideNumber(!Kinwave.hideNumber());
                    refresh();
                });
                break;
            case ID_LOCK_NOW:
                guard(() -> {
                    if (!Kinwave.lockAtOnce() && org.telegram.messenger.SharedConfig.passcodeHash.length() == 0) {
                        BulletinFactory.of(this).createErrorBulletin("Set a Telegram passcode first: Settings, Privacy and Security, Passcode Lock.").show();
                        return;
                    }
                    Kinwave.setLockAtOnce(!Kinwave.lockAtOnce());
                    refresh();
                });
                break;
            case ID_BACKUP:
                guard(() -> presentFragment(new KinwaveBackupActivity()));
                break;
            case ID_HIDE_PREMIUM:
                Kinwave.setHidePremium(!Kinwave.hidePremium());
                refresh();
                break;
            case ID_SAFE:
                guard(() -> {
                    Kinwave.setSafeMode(!Kinwave.safeMode());
                    refresh();
                });
                break;
            case ID_ADULT:
                togglePart(Kinwave.ADULT);
                break;
            case ID_STRANGERS:
                togglePart(Kinwave.STRANGERS);
                break;
            case ID_DISCOVERY:
                togglePart(Kinwave.DISCOVERY);
                break;
            case ID_MONEY:
                togglePart(Kinwave.MONEY);
                break;
            case ID_SPONSOR: {
                Bundle args = new Bundle();
                args.putBoolean("onlyUsers", true);
                args.putBoolean("destroyAfterSelect", true);
                args.putBoolean("returnAsResult", true);
                args.putBoolean("allowBots", false);
                args.putBoolean("allowSelf", false);
                ContactsActivity picker = new ContactsActivity(args);
                picker.setDelegate((user, param, activity) -> {
                    if (user != null) {
                        Kinwave.setSponsor(currentAccount, user.id);
                        refresh();
                    }
                });
                presentFragment(picker);
                break;
            }
            case ID_SPONSOR_REMOVE:
                Kinwave.setSponsor(currentAccount, 0);
                refresh();
                break;
            case ID_CIRCLE: {
                ArrayList<Long> always = new ArrayList<>();
                if (Kinwave.sponsor(currentAccount) != 0) {
                    always.add(Kinwave.sponsor(currentAccount));
                }
                FilterCreateActivity.kwPresetName = getString(R.string.KinwaveCircleName);
                presentFragment(new FilterCreateActivity(null, always));
                break;
            }
            case ID_LINKS:
                togglePart(Kinwave.LINKS);
                break;
            case ID_PREVIEW:
                togglePart(Kinwave.PREVIEW);
                break;
            case ID_PRIVATE:
                showDialog(new AlertDialog.Builder(getContext(), getResourceProvider())
                    .setTitle(getString(R.string.KinwavePrivateApply))
                    .setMessage(getString(R.string.KinwavePrivateConfirm))
                    .setPositiveButton(getString(R.string.OK), (di, which) -> Kinwave.applyPrivateSettings(currentAccount, failed -> {
                        if (getContext() == null) return;
                        if (failed == 0) {
                            BulletinFactory.of(this).createSimpleBulletin(R.raw.contact_check, getString(R.string.KinwavePrivateDone)).show();
                        } else {
                            toast(R.string.KinwavePrivateFailed);
                        }
                    }))
                    .setNegativeButton(getString(R.string.Cancel), null)
                    .create());
                break;
            case ID_SCREEN:
                togglePart(Kinwave.SCREEN);
                break;
            case ID_PIN_SET:
                guard(this::chooseNewPin);
                break;
            case ID_PIN_REMOVE:
                guard(() -> {
                    Kinwave.clearPin();
                    unlocked = false;
                    refresh();
                });
                break;
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        refresh();
    }

    private static final String[] STARTER_NAMES = {"Personal", "Groups", "Unread"};

    /** Makes the ready-made folders one after another, skipping names that already exist. */
    private void createStarterFolders(int index, int made) {
        if (getContext() == null) return;
        if (index >= STARTER_NAMES.length) {
            getNotificationCenter().postNotificationName(NotificationCenter.dialogFiltersUpdated);
            if (made == 0) {
                BulletinFactory.of(this).createErrorBulletin("You already have these folders.").show();
            } else {
                BulletinFactory.of(this).createSimpleBulletin(R.raw.contact_check, made + (made == 1 ? " folder added to your chats." : " folders added to your chats.")).show();
            }
            return;
        }
        final String name = STARTER_NAMES[index];
        final ArrayList<org.telegram.messenger.MessagesController.DialogFilter> have = getMessagesController().getDialogFilters();
        for (int i = 0; i < have.size(); i++) {
            if (name.equalsIgnoreCase(have.get(i).name)) {
                createStarterFolders(index + 1, made);
                return;
            }
        }
        if (have.size() >= 10) {
            BulletinFactory.of(this).createErrorBulletin("Telegram allows no more folders on this account.").show();
            return;
        }
        final org.telegram.messenger.MessagesController.DialogFilter filter = new org.telegram.messenger.MessagesController.DialogFilter();
        filter.name = name;
        filter.id = 2;
        while (getMessagesController().dialogFiltersById.get(filter.id) != null) {
            filter.id++;
        }
        filter.order = have.size();
        filter.pendingUnreadCount = filter.unreadCount = -1;
        if (index == 0) {
            filter.flags = org.telegram.messenger.MessagesController.DIALOG_FILTER_FLAG_CONTACTS | org.telegram.messenger.MessagesController.DIALOG_FILTER_FLAG_NON_CONTACTS;
        } else if (index == 1) {
            filter.flags = org.telegram.messenger.MessagesController.DIALOG_FILTER_FLAG_GROUPS;
        } else {
            filter.flags = org.telegram.messenger.MessagesController.DIALOG_FILTER_FLAG_ALL_CHATS | org.telegram.messenger.MessagesController.DIALOG_FILTER_FLAG_EXCLUDE_READ;
        }
        FilterCreateActivity.saveFilterToServer(filter, filter.flags, filter.name, filter.entities, filter.title_noanimate, filter.color, filter.alwaysShow, filter.neverShow, filter.pinnedDialogs, true, false, true, true, true, this, () -> createStarterFolders(index + 1, made + 1));
    }

    /** Runs the change straight away when there is no PIN, otherwise asks for the PIN first. */
    private void guard(Runnable change) {
        if (!Kinwave.hasPin() || unlocked) {
            change.run();
            return;
        }
        int wait = Kinwave.pinWaitSeconds();
        if (wait > 0) {
            BulletinFactory.of(this).createErrorBulletin(formatString(R.string.KinwavePinWait, wait)).show();
            return;
        }
        askPin(getString(R.string.KinwavePinEnter), pin -> {
            if (Kinwave.checkPin(pin)) {
                unlocked = true;
                change.run();
            } else {
                int w = Kinwave.pinWaitSeconds();
                if (w > 0) {
                    BulletinFactory.of(this).createErrorBulletin(formatString(R.string.KinwavePinWait, w)).show();
                } else {
                    toast(R.string.KinwavePinWrong);
                }
            }
        });
    }

    private void chooseNewPin() {
        askPin(getString(R.string.KinwavePinChoose), first -> {
            if (first.length() < 4) {
                toast(R.string.KinwavePinShort);
                return;
            }
            askPin(getString(R.string.KinwavePinAgain), second -> {
                if (!first.equals(second)) {
                    toast(R.string.KinwavePinNoMatch);
                    return;
                }
                if (Kinwave.setPin(first)) {
                    unlocked = false;
                    refresh();
                }
            });
        });
    }

    /** The "I need to talk" button: message or call the sponsor. */
    public static void talkToSponsor(BaseFragment fragment) {
        final int account = fragment.getCurrentAccount();
        final long sponsorId = Kinwave.sponsor(account);
        if (sponsorId == 0 || fragment.getContext() == null) return;
        final TLRPC.User user = fragment.getMessagesController().getUser(sponsorId);
        final String name = user != null ? UserObject.getFirstName(user) : "";
        AlertDialog.Builder builder = new AlertDialog.Builder(fragment.getContext(), fragment.getResourceProvider());
        builder.setTitle(getString(R.string.KinwaveNeedToTalk));
        builder.setItems(new CharSequence[]{
            formatString(R.string.KinwaveTalkMessage, name),
            formatString(R.string.KinwaveTalkCall, name)
        }, new int[]{R.drawable.msg_message, R.drawable.msg_calls}, (di, which) -> {
            if (which == 0) {
                Bundle args = new Bundle();
                args.putLong("user_id", sponsorId);
                fragment.presentFragment(new ChatActivity(args));
            } else if (user != null && fragment.getParentActivity() != null) {
                TLRPC.UserFull full = fragment.getMessagesController().getUserFull(sponsorId);
                VoIPHelper.startCall(user, false, full != null && full.video_calls_available, fragment.getParentActivity(), full, fragment.getAccountInstance());
            }
        });
        builder.setNegativeButton(getString(R.string.Cancel), null);
        fragment.showDialog(builder.create());
    }

    private void askPin(String title, Utilities.Callback<String> onEntered) {
        final Context context = getContext();
        if (context == null) return;
        final EditTextBoldCursor edit = new EditTextBoldCursor(context);
        edit.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22);
        edit.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        edit.setHintColor(getThemedColor(Theme.key_dialogTextHint));
        edit.setCursorColor(getThemedColor(Theme.key_dialogTextBlack));
        edit.setLineColors(getThemedColor(Theme.key_dialogInputField), getThemedColor(Theme.key_dialogInputFieldActivated), getThemedColor(Theme.key_text_RedBold));
        edit.setHintText(getString(R.string.KinwavePinHint));
        edit.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        edit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(8)});
        edit.setGravity(Gravity.CENTER);
        edit.setSingleLine(true);
        edit.setBackground(null);
        final FrameLayout frame = new FrameLayout(context);
        frame.addView(edit, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 48, Gravity.TOP, 24, 8, 24, 0));
        final AlertDialog dialog = new AlertDialog.Builder(context, getResourceProvider())
            .setTitle(title)
            .setView(frame)
            .setPositiveButton(getString(R.string.OK), (di, which) -> onEntered.run(edit.getText().toString()))
            .setNegativeButton(getString(R.string.Cancel), null)
            .create();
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
