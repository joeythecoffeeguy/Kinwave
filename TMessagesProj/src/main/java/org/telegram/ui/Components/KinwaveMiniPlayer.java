package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;

/** Kinwave: a small "now playing" bar for the Listen pages. Tap it for Telegram's full player. */
public class KinwaveMiniPlayer extends FrameLayout implements NotificationCenter.NotificationCenterDelegate {

    private final BaseFragment fragment;
    private final BackupImageView art;
    private final TextView title, subtitle;
    private final ImageView playButton, closeButton;
    private Runnable onChange;
    private final int account = UserConfig.selectedAccount;

    public KinwaveMiniPlayer(Context context, BaseFragment fragment) {
        super(context);
        this.fragment = fragment;
        final int accent = Theme.getColor(Theme.key_featuredStickers_addButton);
        setBackground(Theme.createRoundRectDrawable(dp(14), Theme.blendOver(Theme.getColor(Theme.key_windowBackgroundWhite), Theme.multAlpha(accent, 0.16f))));
        setElevation(dp(3));

        art = new BackupImageView(context);
        art.setRoundRadius(dp(8));
        addView(art, LayoutHelper.createFrame(38, 38, Gravity.LEFT | Gravity.CENTER_VERTICAL, 8, 0, 0, 0));

        title = new TextView(context);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        addView(title, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP, 56, 8, 92, 0));

        subtitle = new TextView(context);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        subtitle.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        addView(subtitle, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP, 56, 28, 92, 0));

        playButton = new ImageView(context);
        playButton.setScaleType(ImageView.ScaleType.CENTER);
        playButton.setColorFilter(new PorterDuffColorFilter(accent, PorterDuff.Mode.SRC_IN));
        playButton.setOnClickListener(v -> {
            final MediaController mc = MediaController.getInstance();
            final MessageObject playing = mc.getPlayingMessageObject();
            if (playing == null) return;
            if (mc.isMessagePaused()) mc.playMessage(playing); else mc.pauseMessage(playing);
        });
        addView(playButton, LayoutHelper.createFrame(44, 44, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 44, 0));

        closeButton = new ImageView(context);
        closeButton.setScaleType(ImageView.ScaleType.CENTER);
        closeButton.setImageResource(R.drawable.msg_close);
        closeButton.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), PorterDuff.Mode.SRC_IN));
        closeButton.setOnClickListener(v -> MediaController.getInstance().cleanupPlayer(true, true));
        addView(closeButton, LayoutHelper.createFrame(44, 44, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 2, 0));

        setOnClickListener(v -> {
            if (MediaController.getInstance().getPlayingMessageObject() != null && this.fragment.getParentActivity() != null) {
                // Talks and podcasts open Kinwave's own player; Telegram's music keeps Telegram's player.
                if (MediaController.getInstance().getPlayingMessageObject().kwTalkId != null) {
                    this.fragment.showDialog(new KinwavePlayerSheet(this.fragment.getParentActivity()));
                } else {
                    this.fragment.showDialog(new AudioPlayerAlert(this.fragment.getParentActivity(), null));
                }
            }
        });
        update();
    }

    public void setOnChange(Runnable onChange) {
        this.onChange = onChange;
    }

    public boolean isShown2() {
        return getVisibility() == VISIBLE;
    }

    public void update() {
        final MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
        final boolean show = playing != null && playing.isMusic();
        setVisibility(show ? VISIBLE : GONE);
        if (show) {
            title.setText(playing.getMusicTitle());
            subtitle.setText(playing.getMusicAuthor());
            playButton.setImageResource(MediaController.getInstance().isMessagePaused() ? R.drawable.ic_play : R.drawable.ic_pause);
            final String artUrl = playing.getArtworkUrl(true);
            final CombinedDrawable placeholder = null;
            if (artUrl != null) {
                art.setImage(artUrl, "40_40", Theme.createRoundRectDrawable(dp(8), Theme.getColor(Theme.key_windowBackgroundGray)));
            } else {
                art.setImageDrawable(Theme.createRoundRectDrawable(dp(8), Theme.getColor(Theme.key_windowBackgroundGray)));
            }
        }
        if (onChange != null) onChange.run();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        final NotificationCenter nc = NotificationCenter.getInstance(account);
        nc.addObserver(this, NotificationCenter.messagePlayingDidStart);
        nc.addObserver(this, NotificationCenter.messagePlayingDidReset);
        nc.addObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
        update();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        final NotificationCenter nc = NotificationCenter.getInstance(account);
        nc.removeObserver(this, NotificationCenter.messagePlayingDidStart);
        nc.removeObserver(this, NotificationCenter.messagePlayingDidReset);
        nc.removeObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        update();
    }
}
