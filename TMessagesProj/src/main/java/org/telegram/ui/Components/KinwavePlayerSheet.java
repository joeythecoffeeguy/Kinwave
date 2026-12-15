package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.KinwaveTalks;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;

import java.util.ArrayList;

/**
 * Kinwave: the full player for talks and podcasts. It opens over the screen from the small bar and folds back down
 * with a swipe or the arrow. Playback itself stays with Telegram's own player.
 */
public class KinwavePlayerSheet extends BottomSheet {

    private static final float[] SPEEDS = {1f, 1.25f, 1.5f, 2f, 0.75f};

    private final BackupImageView art;
    private final TextView from, title, subtitle, elapsed, remaining, speedPill, sleepPill, morePill;
    private final ImageView heart, playIcon;
    private final PlayPauseDrawable playDrawable;
    private final SeekBarView seek;
    private boolean dragging;
    private String shownId, shownKey;
    private final int accent, black, gray;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            update();
            AndroidUtilities.runOnUIThread(this, 500);
        }
    };

    public KinwavePlayerSheet(Context context) {
        super(context, false, null);
        accent = Theme.getColor(Theme.key_featuredStickers_addButton);
        black = Theme.getColor(Theme.key_dialogTextBlack);
        gray = Theme.getColor(Theme.key_dialogTextGray2);
        final int soft = Theme.multAlpha(gray, 0.14f);

        final int screenH = AndroidUtilities.displaySize.y;
        final int screenW = Math.min(AndroidUtilities.displaySize.x, AndroidUtilities.displaySize.y);
        final int height = screenH - AndroidUtilities.statusBarHeight - dp(6);
        // On a short screen the cover shrinks so the buttons always fit.
        final int coverPx = Math.max(dp(120), Math.min(Math.min(screenW - dp(96), dp(300)), height - dp(430)));

        final LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);

        // Top: fold arrow and where it is playing from
        final FrameLayout top = new FrameLayout(context);
        final ImageView fold = new ImageView(context);
        fold.setScaleType(ImageView.ScaleType.CENTER);
        fold.setImageResource(R.drawable.ic_ab_back);
        fold.setRotation(-90);
        fold.setColorFilter(new PorterDuffColorFilter(black, PorterDuff.Mode.SRC_IN));
        fold.setBackground(Theme.createSelectorDrawable(Theme.multAlpha(gray, 0.2f), Theme.RIPPLE_MASK_CIRCLE_20DP));
        fold.setContentDescription("Fold the player");
        fold.setOnClickListener(v -> dismiss());
        top.addView(fold, LayoutHelper.createFrame(48, 48, Gravity.LEFT | Gravity.CENTER_VERTICAL, 8, 0, 0, 0));
        from = text(context, 14, true, black);
        from.setGravity(Gravity.CENTER);
        top.addView(from, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER, 64, 0, 64, 0));
        box.addView(top, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 52, 0, 2, 0, 0));

        // Cover
        art = new BackupImageView(context);
        art.setRoundRadius(dp(22));
        final LinearLayout.LayoutParams artLp = new LinearLayout.LayoutParams(coverPx, coverPx);
        artLp.gravity = Gravity.CENTER_HORIZONTAL;
        artLp.topMargin = dp(14);
        box.addView(art, artLp);

        // Title, who, heart
        final FrameLayout names = new FrameLayout(context);
        title = text(context, 20, true, black);
        title.setMaxLines(2);
        names.addView(title, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT, 26, 0, 74, 0));
        heart = new ImageView(context);
        heart.setScaleType(ImageView.ScaleType.CENTER);
        heart.setOnClickListener(v -> {
            if (shownId == null) return;
            KinwaveTalks.setFavourite(shownId, !KinwaveTalks.isFavourite(shownId));
            updateHeart();
        });
        names.addView(heart, LayoutHelper.createFrame(52, 52, Gravity.RIGHT | Gravity.TOP, 0, 0, 14, 0));
        box.addView(names, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 22, 0, 0));
        subtitle = text(context, 15, false, gray);
        box.addView(subtitle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 26, 3, 26, 0));

        // Progress
        seek = new SeekBarView(context, null);
        seek.setReportChanges(true);
        seek.setDelegate(new SeekBarView.SeekBarViewDelegate() {
            @Override
            public void onSeekBarDrag(boolean stop, float progress) {
                final MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
                if (stop && playing != null) MediaController.getInstance().seekToProgress(playing, progress);
                showTimes(progress);
            }

            @Override
            public void onSeekBarPressed(boolean pressed) {
                dragging = pressed;
            }
        });
        box.addView(seek, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 38, 8, 12, 8, 0));
        final FrameLayout times = new FrameLayout(context);
        elapsed = text(context, 13, false, gray);
        times.addView(elapsed, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT, 26, 0, 0, 0));
        remaining = text(context, 13, false, gray);
        times.addView(remaining, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.RIGHT, 0, 0, 26, 0));
        box.addView(times, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, -4, 0, 0));

        // Buttons: back 15, previous, play, next, forward 30
        final LinearLayout controls = new LinearLayout(context);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);
        controls.addView(jump(context, "−15", "Back 15 seconds", -15000, soft), LayoutHelper.createLinear(52, 52));
        controls.addView(skip(context, R.drawable.ic_action_previous, "Previous", () -> MediaController.getInstance().playPreviousMessage()), LayoutHelper.createLinear(52, 52, 10, 0, 10, 0));
        final FrameLayout play = new FrameLayout(context);
        play.setBackground(Theme.createSimpleSelectorCircleDrawable(dp(74), accent, Theme.blendOver(accent, 0x22000000)));
        playIcon = new ImageView(context);
        playIcon.setScaleType(ImageView.ScaleType.CENTER);
        playIcon.setImageDrawable(playDrawable = new PlayPauseDrawable(22));
        play.addView(playIcon, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        play.setContentDescription("Play or pause");
        play.setOnClickListener(v -> {
            final MediaController mc = MediaController.getInstance();
            final MessageObject playing = mc.getPlayingMessageObject();
            if (playing == null) return;
            if (mc.isMessagePaused()) mc.playMessage(playing); else mc.pauseMessage(playing);
            update();
        });
        controls.addView(play, LayoutHelper.createLinear(74, 74, 6, 0, 6, 0));
        controls.addView(skip(context, R.drawable.ic_action_next, "Next", () -> MediaController.getInstance().playNextMessage()), LayoutHelper.createLinear(52, 52, 10, 0, 10, 0));
        controls.addView(jump(context, "+30", "Forward 30 seconds", 30000, soft), LayoutHelper.createLinear(52, 52));
        box.addView(controls, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 78, 0, 16, 0, 0));

        // Speed, sleep timer, up next
        final LinearLayout pills = new LinearLayout(context);
        pills.setOrientation(LinearLayout.HORIZONTAL);
        pills.setGravity(Gravity.CENTER);
        speedPill = pill(context, soft);
        speedPill.setOnClickListener(v -> {
            final float now = MediaController.getInstance().getPlaybackSpeed(true);
            int index = 0;
            for (int i = 0; i < SPEEDS.length; i++) if (Math.abs(SPEEDS[i] - now) < 0.05f) index = i;
            MediaController.getInstance().setPlaybackSpeed(true, SPEEDS[(index + 1) % SPEEDS.length]);
            update();
        });
        pills.addView(speedPill, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 40, 4, 0, 4, 0));
        sleepPill = pill(context, soft);
        sleepPill.setOnClickListener(v -> chooseSleep());
        pills.addView(sleepPill, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 40, 4, 0, 4, 0));
        final TextView nextPill = pill(context, soft);
        nextPill.setText("Up next");
        nextPill.setOnClickListener(v -> showUpNext());
        pills.addView(nextPill, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 40, 4, 0, 4, 0));
        box.addView(pills, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 40, 0, 18, 0, 0));

        // A file from a Telegram chat can also be forwarded or added to a profile: that lives in Telegram's own player.
        morePill = pill(context, soft);
        morePill.setText("More: forward, add to profile");
        morePill.setOnClickListener(v -> {
            dismiss();
            new AudioPlayerAlert(context, null).show();
        });
        final LinearLayout.LayoutParams moreLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(40));
        moreLp.gravity = Gravity.CENTER_HORIZONTAL;
        moreLp.topMargin = dp(10);
        box.addView(morePill, moreLp);

        final FrameLayout frame = new FrameLayout(context);
        frame.addView(box, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP));
        frame.setLayoutParams(new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, height));
        frame.setMinimumHeight(height);
        setCustomView(frame);
        setApplyBottomPadding(false);
        update();
    }

    private static TextView text(Context context, int size, boolean bold, int color) {
        final TextView t = new TextView(context);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size);
        if (bold) t.setTypeface(AndroidUtilities.bold());
        t.setTextColor(color);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private TextView pill(Context context, int background) {
        final TextView t = text(context, 14, true, black);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(15), 0, dp(15), 0);
        t.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(14), background, Theme.multAlpha(gray, 0.3f)));
        return t;
    }

    private TextView jump(Context context, String label, String description, int byMs, int background) {
        final TextView t = text(context, 15, true, black);
        t.setText(label);
        t.setGravity(Gravity.CENTER);
        t.setContentDescription(description);
        t.setBackground(Theme.createSimpleSelectorCircleDrawable(dp(52), background, Theme.multAlpha(gray, 0.3f)));
        t.setOnClickListener(v -> {
            final MediaController mc = MediaController.getInstance();
            final MessageObject playing = mc.getPlayingMessageObject();
            final long total = totalMs(playing);
            if (playing == null || total <= 0) return;
            final long to = Math.max(0, Math.min(total - 1000, (long) (playing.audioProgress * total) + byMs));
            mc.seekToProgress(playing, to / (float) total);
            update();
        });
        return t;
    }

    private ImageView skip(Context context, int icon, String description, Runnable action) {
        final ImageView v = new ImageView(context);
        v.setScaleType(ImageView.ScaleType.CENTER);
        v.setImageResource(icon);
        v.setColorFilter(new PorterDuffColorFilter(black, PorterDuff.Mode.SRC_IN));
        v.setContentDescription(description);
        v.setBackground(Theme.createSelectorDrawable(Theme.multAlpha(gray, 0.2f), Theme.RIPPLE_MASK_CIRCLE_20DP));
        v.setOnClickListener(x -> {
            action.run();
            AndroidUtilities.runOnUIThread(this::update, 200);
        });
        return v;
    }

    private static long totalMs(MessageObject playing) {
        if (playing == null) return 0;
        final long fromPlayer = MediaController.getInstance().getDuration();
        if (fromPlayer > 0 && fromPlayer < 48L * 3600 * 1000) return fromPlayer;
        return (long) (playing.getDuration() * 1000);
    }

    private static String clock(long ms) {
        final long s = Math.max(0, ms / 1000);
        final long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        return h > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, sec) : String.format(java.util.Locale.US, "%d:%02d", m, sec);
    }

    private void showTimes(float progress) {
        final long total = totalMs(MediaController.getInstance().getPlayingMessageObject());
        if (total <= 0) {
            elapsed.setText("");
            remaining.setText("");
            return;
        }
        final long at = (long) (total * progress);
        elapsed.setText(clock(at));
        remaining.setText("−" + clock(total - at));
    }

    private void updateHeart() {
        final boolean on = shownId != null && KinwaveTalks.isFavourite(shownId);
        heart.setImageResource(on ? R.drawable.media_like_active : R.drawable.media_like);
        heart.setColorFilter(new PorterDuffColorFilter(on ? 0xFFE8506A : gray, PorterDuff.Mode.SRC_IN));
        heart.setContentDescription(on ? "Remove from favourites" : "Add to favourites");
    }

    private void update() {
        final MediaController mc = MediaController.getInstance();
        final MessageObject playing = mc.getPlayingMessageObject();
        if (playing == null || !playing.isMusic()) {
            if (isShowing()) dismiss();
            return;
        }
        final boolean ours = playing.kwTalkId != null;
        final String key = ours ? playing.kwTalkId : "tg" + playing.getDialogId() + "_" + playing.getId();
        if (!key.equals(shownKey)) {
            shownKey = key;
            shownId = playing.kwTalkId;
            heart.setVisibility(ours ? View.VISIBLE : View.INVISIBLE);
            morePill.setVisibility(ours ? View.GONE : View.VISIBLE);
            title.setText(playing.getMusicTitle());
            final String author = playing.getMusicAuthor();
            from.setText(TextUtils.isEmpty(author) ? "Kinwave" : author);
            final KinwaveTalks.Talk talk = KinwaveTalks.byAnyId(shownId);
            subtitle.setText(talk != null ? KinwaveTalks.subtitle(talk) : author);
            final android.graphics.drawable.Drawable holder = Theme.createRoundRectDrawable(dp(22), Theme.multAlpha(gray, 0.18f));
            final String artUrl = ours ? playing.kwArtUrl : playing.getArtworkUrl(false);
            if (artUrl != null) {
                art.setImage(artUrl, null, holder);
            } else {
                art.setImageDrawable(holder);
            }
            updateHeart();
        }
        playDrawable.setPause(!mc.isMessagePaused(), true);
        if (!dragging) {
            seek.setProgress(playing.audioProgress);
            showTimes(playing.audioProgress);
        }
        final float speed = mc.getPlaybackSpeed(true);
        speedPill.setText((Math.abs(speed - Math.round(speed)) < 0.01f ? String.valueOf(Math.round(speed)) : String.valueOf(speed)) + "×  Speed");
        final String sleep = KinwaveTalks.sleepLabel();
        sleepPill.setText(sleep == null ? "Sleep timer" : "Sleep · " + sleep);
        sleepPill.setTextColor(sleep == null ? black : accent);
    }

    private void chooseSleep() {
        final AlertDialog.Builder builder = new AlertDialog.Builder(getContext());
        builder.setTitle("Sleep timer");
        builder.setItems(new CharSequence[]{"Off", "15 minutes", "30 minutes", "60 minutes", "End of this talk"}, (d, which) -> {
            if (which == 0) KinwaveTalks.setSleep(0, false);
            else if (which == 4) KinwaveTalks.setSleep(0, true);
            else KinwaveTalks.setSleep(which == 1 ? 15 : which == 2 ? 30 : 60, false);
            update();
        });
        builder.show();
    }

    private void showUpNext() {
        final Context context = getContext();
        final MediaController mc = MediaController.getInstance();
        final ArrayList<MessageObject> list = mc.getPlaylist();
        final int now = mc.getPlayingMessageObjectNum();
        final BottomSheet.Builder builder = new BottomSheet.Builder(context, false, null);
        final Runnable close = builder.getDismissRunnable();
        final ScrollView scroll = new ScrollView(context);
        final LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(8), 0, dp(16));
        scroll.addView(box);
        final TextView head = text(context, 20, true, black);
        head.setText("Up next");
        box.addView(head, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 22, 10, 22, 8));
        int shown = 0;
        // Telegram plays a list from its end towards its start.
        for (int i = now - 1; list != null && i >= 0 && i < list.size() && shown < 40; i--, shown++) {
            final MessageObject item = list.get(i);
            final LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(22), dp(9), dp(22), dp(9));
            row.setBackground(Theme.getSelectorDrawable(false));
            final TextView t = text(context, 15, true, black);
            t.setText(item.getMusicTitle());
            row.addView(t);
            final KinwaveTalks.Talk talk = KinwaveTalks.byAnyId(item.kwTalkId);
            final TextView s = text(context, 13, false, gray);
            s.setText(talk != null ? KinwaveTalks.subtitle(talk) : item.getMusicAuthor());
            row.addView(s);
            row.setOnClickListener(v -> {
                MediaController.getInstance().findMessageInPlaylistAndPlay(item);
                close.run();
                AndroidUtilities.runOnUIThread(this::update, 200);
            });
            box.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
        if (shown == 0) {
            final TextView none = text(context, 15, false, gray);
            none.setSingleLine(false);
            none.setText("Nothing is lined up after this one.");
            box.addView(none, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 22, 6, 22, 10));
        }
        builder.setCustomView(scroll);
        builder.setApplyBottomPadding(false);
        builder.create().show();
    }

    @Override
    public void show() {
        super.show();
        AndroidUtilities.cancelRunOnUIThread(tick);
        AndroidUtilities.runOnUIThread(tick, 500);
    }

    @Override
    public void dismissInternal() {
        AndroidUtilities.cancelRunOnUIThread(tick);
        super.dismissInternal();
    }
}
