package com.kayga.studio;

import android.content.Context;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import androidx.annotation.OptIn;
import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.ChannelMixingAudioProcessor;
import androidx.media3.common.audio.ChannelMixingMatrix;
import androidx.media3.common.audio.SonicAudioProcessor;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.*;
import androidx.media3.transformer.*;
import com.google.common.collect.ImmutableList;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Builds preview effects and the export composition from the saved project settings. */
@OptIn(markerClass = UnstableApi.class)
final class VideoExporter {
    static final String[] FILTERS = {"Original", "B&W", "Warm", "Cool", "Vivid", "Bright", "Contrast", "Invert"};
    static final String[] ASPECTS = {"9:16", "16:9", "1:1", "4:5"};

    static long duration(File f) throws IOException {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(f.getPath());
            String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (d == null) throw new IOException("Unsupported video");
            return Long.parseLong(d);
        } catch (RuntimeException e) {
            throw new IOException("Unsupported video file");
        } finally {
            r.release();
        }
    }

    static JSONObject newClip(File f) throws IOException, JSONException {
        long d = duration(f);
        return new JSONObject().put("file", f.getName()).put("duration", d).put("start", 0).put("end", d)
                .put("speed", 1.0).put("volume", 100).put("filter", 0).put("text", "");
    }

    /** Output size; "quality" is the length of the short side. */
    static int[] size(JSONObject project) {
        String[] a = project.optString("aspect", "9:16").split(":");
        double w = Double.parseDouble(a[0]), h = Double.parseDouble(a[1]);
        int q = project.optInt("quality", 720);
        int ow = w <= h ? q : (int) Math.round(q * w / h), oh = w <= h ? (int) Math.round(q * h / w) : q;
        return new int[]{ow / 2 * 2, oh / 2 * 2};
    }

    static List<Effect> effects(JSONObject project, JSONObject clip) {
        int[] s = size(project);
        List<Effect> fx = new ArrayList<>();
        fx.add(Presentation.createForWidthAndHeight(s[0], s[1], Presentation.LAYOUT_SCALE_TO_FIT));
        switch (clip.optInt("filter")) {
            case 1: fx.add(RgbFilter.createGrayscaleFilter()); break;
            case 2: fx.add(new RgbAdjustment.Builder().setRedScale(1.15f).setBlueScale(0.85f).build()); break;
            case 3: fx.add(new RgbAdjustment.Builder().setRedScale(0.85f).setBlueScale(1.18f).build()); break;
            case 4: fx.add(new HslAdjustment.Builder().adjustSaturation(35).build()); break;
            case 5: fx.add(new Brightness(0.12f)); break;
            case 6: fx.add(new Contrast(0.3f)); break;
            case 7: fx.add(RgbFilter.createInvertedFilter()); break;
            default: break;
        }
        String text = clip.optString("text");
        if (!text.isEmpty()) {
            SpannableString t = new SpannableString(" " + text + " ");
            int flags = Spanned.SPAN_INCLUSIVE_EXCLUSIVE, n = t.length();
            t.setSpan(new AbsoluteSizeSpan(Math.max(24, Math.min(s[0], s[1]) / 14)), 0, n, flags);
            t.setSpan(new ForegroundColorSpan(Color.WHITE), 0, n, flags);
            t.setSpan(new BackgroundColorSpan(0x99000000), 0, n, flags);
            OverlaySettings where = new OverlaySettings.Builder().setBackgroundFrameAnchor(0f, -0.7f).build();
            fx.add(new OverlayEffect(ImmutableList.of(TextOverlay.createStaticTextOverlay(t, where))));
        }
        return fx;
    }

    private static AudioProcessor volume(float v) {
        ChannelMixingAudioProcessor p = new ChannelMixingAudioProcessor();
        for (int ch = 1; ch <= 2; ch++) p.putChannelMixingMatrix(ChannelMixingMatrix.create(ch, ch).scaleBy(v));
        return p;
    }

    static Composition composition(File dir, JSONObject project, boolean audioOnly) throws JSONException {
        JSONArray clips = project.getJSONArray("clips");
        List<EditedMediaItem> items = new ArrayList<>();
        for (int i = 0; i < clips.length(); i++) {
            JSONObject c = clips.getJSONObject(i);
            MediaItem media = new MediaItem.Builder()
                    .setUri(Uri.fromFile(new File(dir, c.getString("file"))))
                    .setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(c.getLong("start")).setEndPositionMs(c.getLong("end")).build())
                    .build();
            float speed = (float) c.optDouble("speed", 1);
            List<AudioProcessor> audio = new ArrayList<>();
            List<Effect> video = new ArrayList<>(effects(project, c));
            if (speed != 1f) {
                SonicAudioProcessor sonic = new SonicAudioProcessor();
                sonic.setSpeed(speed);
                sonic.setPitch(1f);
                audio.add(sonic);
                video.add(0, new SpeedChangeEffect(speed));
            }
            int vol = c.optInt("volume", 100);
            if (vol != 100) audio.add(volume(vol / 100f));
            items.add(new EditedMediaItem.Builder(media).setRemoveVideo(audioOnly)
                    .setEffects(new Effects(audio, audioOnly ? new ArrayList<>() : video)).build());
        }
        EditedMediaItemSequence main = new EditedMediaItemSequence(items);
        String music = project.optString("music");
        Composition.Builder b;
        if (music.isEmpty()) {
            b = new Composition.Builder(main);
        } else {
            EditedMediaItem m = new EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(new File(dir, music))))
                    .setRemoveVideo(true)
                    .setEffects(new Effects(ImmutableList.of(volume(project.optInt("musicVolume", 60) / 100f)),
                            ImmutableList.of()))
                    .build();
            b = new Composition.Builder(main, new EditedMediaItemSequence(ImmutableList.of(m), true));
        }
        if (!audioOnly) b.experimentalSetForceAudioTrack(true);
        return b.build();
    }

    /** Must be called on the main thread. */
    static Transformer start(Context context, File dir, JSONObject project, boolean audioOnly, File out,
                             Transformer.Listener listener) throws JSONException {
        Transformer.Builder b = new Transformer.Builder(context)
                .setAudioMimeType(MimeTypes.AUDIO_AAC).addListener(listener);
        if (!audioOnly) b.setVideoMimeType(MimeTypes.VIDEO_H264);
        Transformer t = b.build();
        t.start(composition(dir, project, audioOnly), out.getPath());
        return t;
    }
}
