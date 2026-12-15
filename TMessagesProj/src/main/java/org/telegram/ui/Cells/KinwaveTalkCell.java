package org.telegram.ui.Cells;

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
import org.telegram.messenger.KinwaveTalks;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.LayoutHelper;

/** Kinwave: one talk in a list. Cover, title, who and how long, and a heart to keep it. */
public class KinwaveTalkCell extends FrameLayout {

    private final BackupImageView art;
    private final TextView title, subtitle;
    private final ImageView heart, download;
    private final TextView percent;
    private KinwaveTalks.Talk talk;
    private boolean showLeft;

    public KinwaveTalkCell(Context context) {
        super(context);
        setBackground(Theme.getSelectorDrawable(false));

        art = new BackupImageView(context);
        art.setRoundRadius(dp(8));
        addView(art, LayoutHelper.createFrame(46, 46, Gravity.LEFT | Gravity.CENTER_VERTICAL, 16, 0, 0, 0));

        title = new TextView(context);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        title.setTypeface(AndroidUtilities.bold());
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        addView(title, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP, 74, 11, 96, 0));

        subtitle = new TextView(context);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        subtitle.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        addView(subtitle, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP, 74, 33, 96, 0));

        heart = new ImageView(context);
        heart.setScaleType(ImageView.ScaleType.CENTER);
        heart.setOnClickListener(v -> {
            if (talk == null) return;
            KinwaveTalks.remember(talk);
            KinwaveTalks.setFavourite(talk.id, !KinwaveTalks.isFavourite(talk.id));
            updateHeart();
        });
        addView(heart, LayoutHelper.createFrame(48, 48, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 6, 0));

        // Keep on the phone: arrow = not downloaded, a number = downloading (tap to stop), tick = on the phone (tap to remove).
        download = new ImageView(context);
        download.setScaleType(ImageView.ScaleType.CENTER);
        addView(download, LayoutHelper.createFrame(42, 48, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 50, 0));
        percent = new TextView(context);
        percent.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        percent.setTypeface(AndroidUtilities.bold());
        percent.setGravity(Gravity.CENTER);
        percent.setTextColor(Theme.getColor(Theme.key_featuredStickers_addButton));
        addView(percent, LayoutHelper.createFrame(42, 48, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, 50, 0));
        final OnClickListener onDownload = v -> {
            if (talk == null) return;
            if (org.telegram.messenger.KinwaveDownloads.has(talk) || org.telegram.messenger.KinwaveDownloads.progress(talk) >= 0) {
                org.telegram.messenger.KinwaveDownloads.remove(talk);
            } else {
                org.telegram.messenger.KinwaveDownloads.start(talk);
            }
            updateDownload();
        };
        download.setOnClickListener(onDownload);
        percent.setOnClickListener(onDownload);
    }

    private final Runnable downloadsChanged = this::updateDownload;

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        org.telegram.messenger.KinwaveDownloads.addListener(downloadsChanged);
        updateDownload();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        org.telegram.messenger.KinwaveDownloads.removeListener(downloadsChanged);
    }

    public void updateDownload() {
        if (talk == null) return;
        final float p = org.telegram.messenger.KinwaveDownloads.progress(talk);
        final boolean has = org.telegram.messenger.KinwaveDownloads.has(talk);
        if (p >= 0 && !has) {
            download.setVisibility(INVISIBLE);
            percent.setVisibility(VISIBLE);
            percent.setText(Math.round(p * 100) + "%");
            percent.setContentDescription("Downloading, tap to stop");
        } else {
            percent.setVisibility(GONE);
            download.setVisibility(VISIBLE);
            download.setImageResource(has ? R.drawable.msg_played : R.drawable.msg_download);
            download.setColorFilter(new PorterDuffColorFilter(has ? Theme.getColor(Theme.key_featuredStickers_addButton) : Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), 0.7f), PorterDuff.Mode.SRC_IN));
            download.setContentDescription(has ? "On this phone, tap to remove" : "Download to this phone");
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(dp(64), MeasureSpec.EXACTLY));
    }

    public KinwaveTalks.Talk getTalk() {
        return talk;
    }

    /** showLeft: say "12 min left" instead of the full length, for talks I already started. */
    public void set(KinwaveTalks.Talk talk, boolean showLeft) {
        this.talk = talk;
        this.showLeft = showLeft;
        title.setText(talk.title);
        final int gray = Theme.getColor(Theme.key_windowBackgroundGray);
        if (talk.image != null) {
            art.setImage(talk.image, "46_46", Theme.createRoundRectDrawable(dp(8), gray));
        } else {
            art.setImageDrawable(Theme.createRoundRectDrawable(dp(8), gray));
        }
        updateHeart();
        updateDownload();
        updatePlaying();
    }

    private void updateHeart() {
        final boolean on = talk != null && KinwaveTalks.isFavourite(talk.id);
        heart.setImageResource(on ? R.drawable.media_like_active : R.drawable.media_like);
        heart.setColorFilter(new PorterDuffColorFilter(on ? 0xFFE8506A : Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText), 0.7f), PorterDuff.Mode.SRC_IN));
    }

    public void updatePlaying() {
        if (talk == null) return;
        final boolean playing = talk.id.equals(KinwaveTalks.playingId());
        title.setTextColor(Theme.getColor(playing ? Theme.key_featuredStickers_addButton : Theme.key_windowBackgroundWhiteBlackText));
        String sub = KinwaveTalks.subtitle(talk);
        final float p = KinwaveTalks.progress(talk);
        if (talk.length > 0 && p > 0.005f && p < 0.97f) {
            final int left = Math.max(1, Math.round(talk.length * (1f - p) / 60f));
            final String leftText = left + " min left";
            sub = showLeft ? (talk.speaker.isEmpty() ? leftText : talk.speaker + " · " + leftText) : sub + " · " + leftText;
        } else if (p >= 0.97f) {
            sub = sub + " · Played";
        }
        subtitle.setText(playing ? "Playing · " + sub : sub);
    }
}
